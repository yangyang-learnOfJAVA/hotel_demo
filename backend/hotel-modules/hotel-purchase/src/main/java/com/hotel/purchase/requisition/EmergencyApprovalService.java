package com.hotel.purchase.requisition;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotel.common.constant.HttpStatus;
import com.hotel.common.core.domain.LoginUser;
import com.hotel.common.exception.BizException;
import com.hotel.common.utils.SecurityUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 截止后紧急食材审批的本地模拟。流程、节点、抄送都在本库落记录，不调用真实飞书。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EmergencyApprovalService {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");
    private static final TypeReference<List<HistoryAction>> HISTORY = new TypeReference<>() {
    };
    private static final TypeReference<List<EmergencyItem>> ITEMS = new TypeReference<>() {
    };
    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;
    private final ApplicationEventPublisher events;

    public EmergencyBoard board() {
        Actor actor = actor();
        EmergencyBoard board = new EmergencyBoard();
        board.setRole(actor.role());
        board.setServerNow(LocalDateTime.now(ZONE).format(STAMP));
        KitchenAccount account = new KitchenAccount();
        account.setId(String.valueOf(actor.id()));
        account.setUsername(actor.username());
        account.setName(actor.name());
        account.setRole(actor.role());
        account.setDepartment(actor.department());
        board.setCurrentAccount(account);

        List<EmergencyFlow> flows = switch (actor.roleCode()) {
            case "ADMIN" -> loadFlows("");
            case "BUYER" -> loadFlows("""
                    WHERE EXISTS (SELECT 1 FROM pur_emergency_step s
                        WHERE s.flow_id=f.id AND s.step_no=1 AND s.status='approved')
                    """);
            case "WAREHOUSE" -> loadFlows("""
                    WHERE EXISTS (SELECT 1 FROM pur_emergency_cc c
                        WHERE c.flow_id=f.id AND c.recipient_id=?)
                    """, actor.id());
            case "KITCHEN" -> loadFlows("WHERE f.applicant_account_id=?", actor.id());
            default -> List.of();
        };
        flows.forEach(flow -> annotate(flow, actor));
        board.setFlows(flows);
        return board;
    }

    @Transactional
    public EmergencyBoard approve(EmergencyActionRequest request) {
        Actor actor = actor();
        EmergencyFlow flow = requirePendingFlow(request, actor);
        EmergencyStep current = currentStep(flow);
        String comment = actionComment(request == null ? null : request.getComment(), false);
        String at = nowText();
        markStep(flow, current, "approved", actor, comment, at);
        appendHistory(flow.getId(), "紧急审批·" + current.getNodeName() + "通过", actor.name(), at, comment);

        if (current.getStepNo() < flow.getTotalSteps()) {
            int next = current.getStepNo() + 1;
            int changed = jdbc.update("""
                            UPDATE pur_emergency_flow SET current_step = ?
                            WHERE id = ? AND status = 'pending' AND current_step = ?
                            """, next, flow.getId(), current.getStepNo());
            if (changed != 1) {
                throw bad("审批状态已变化，请刷新后重试");
            }
        } else {
            int changed = jdbc.update("""
                            UPDATE pur_emergency_flow SET status = 'approved', finished_at = ?
                            WHERE id = ? AND status = 'pending' AND current_step = ?
                            """, Timestamp.valueOf(LocalDateTime.parse(at)), flow.getId(), current.getStepNo());
            if (changed != 1) {
                throw bad("审批状态已变化，请刷新后重试");
            }
            jdbc.update("""
                    UPDATE pur_req_entry SET status = 'approved'
                    WHERE emergency_flow_id = ? AND status = 'emergency_pending' AND deleted = 0
                    """, flow.getId());
            createCc(flow.getId(), at);
        }
        bump();
        return board();
    }

    @Transactional
    public EmergencyBoard reject(EmergencyActionRequest request) {
        Actor actor = actor();
        EmergencyFlow flow = requirePendingFlow(request, actor);
        EmergencyStep current = currentStep(flow);
        String comment = actionComment(request == null ? null : request.getComment(), true);
        String at = nowText();
        markStep(flow, current, "rejected", actor, comment, at);
        int changed = jdbc.update("""
                        UPDATE pur_emergency_flow SET status = 'rejected', finished_at = ?
                        WHERE id = ? AND status = 'pending' AND current_step = ?
                        """, Timestamp.valueOf(LocalDateTime.parse(at)), flow.getId(), current.getStepNo());
        if (changed != 1) {
            throw bad("审批状态已变化，请刷新后重试");
        }
        jdbc.update("""
                UPDATE pur_req_entry SET status = 'returned'
                WHERE emergency_flow_id = ? AND status = 'emergency_pending' AND deleted = 0
                """, flow.getId());
        appendHistory(flow.getId(), "紧急审批退回（" + current.getNodeName() + "）", actor.name(), at, comment);
        bump();
        return board();
    }

    @Transactional
    public EmergencyBoard markCcRead(Long ccId) {
        Actor actor = actor();
        if (ccId == null) {
            throw bad("抄送记录不存在");
        }
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT recipient_id FROM pur_emergency_cc WHERE id = ?
                """, ccId);
        if (rows.isEmpty()) {
            throw bad("抄送记录不存在");
        }
        Number recipientId = (Number) rows.get(0).get("recipient_id");
        if (recipientId == null || !Objects.equals(recipientId.longValue(), actor.id())) {
            throw deny("只能处理抄送给自己的记录");
        }
        jdbc.update("""
                UPDATE pur_emergency_cc SET read_at = COALESCE(read_at, ?) WHERE id = ?
                """, Timestamp.valueOf(LocalDateTime.now(ZONE)), ccId);
        bump();
        return board();
    }

    private EmergencyFlow requirePendingFlow(EmergencyActionRequest request, Actor actor) {
        String id = request == null ? "" : text(request.getFlowId());
        if (id.isEmpty()) {
            throw bad("缺少审批流程编号");
        }
        EmergencyFlow flow = loadFlows("WHERE f.id=?", id).stream().findFirst().orElse(null);
        if (flow == null) {
            throw bad("审批流程不存在");
        }
        if (!"pending".equals(flow.getStatus())) {
            throw bad("该审批已完成，请刷新后查看结果");
        }
        annotate(flow, actor);
        EmergencyStep current = currentStep(flow);
        if (!actor.roleCode().equals(current.getApproverRole())) {
            throw deny("当前节点由" + roleName(current.getApproverRole()) + "处理");
        }
        return flow;
    }

    private EmergencyStep currentStep(EmergencyFlow flow) {
        return flow.getSteps().stream()
                .filter(step -> Objects.equals(step.getStepNo(), flow.getCurrentStep()))
                .findFirst()
                .orElseThrow(() -> bad("审批节点配置缺失"));
    }

    private void markStep(EmergencyFlow flow, EmergencyStep step, String status, Actor actor, String comment, String at) {
        int changed = jdbc.update("""
                        UPDATE pur_emergency_step
                        SET status = ?, approver_name = ?, comment = ?, acted_at = ?
                        WHERE id = ? AND status = 'pending'
                        """,
                status, actor.name(), comment, Timestamp.valueOf(LocalDateTime.parse(at)), step.getId());
        if (changed != 1) {
            throw bad("审批状态已变化，请刷新后重试");
        }
    }

    private void appendHistory(String flowId, String actionName, String actorName, String at, String reason) {
        List<String[]> rows = jdbc.query("""
                        SELECT id, history_json FROM pur_req_entry
                        WHERE emergency_flow_id = ? AND deleted = 0
                        """,
                (rs, rowNum) -> new String[]{rs.getString(1), rs.getString(2)}, flowId);
        for (String[] row : rows) {
            List<HistoryAction> history = readHistory(row[1]);
            HistoryAction action = new HistoryAction();
            action.setAction(actionName);
            action.setActor(actorName);
            action.setAt(at);
            action.setReason(reason == null || reason.isEmpty() ? null : reason);
            history.add(action);
            try {
                jdbc.update("UPDATE pur_req_entry SET history_json = ? WHERE id = ?",
                        objectMapper.writeValueAsString(history), row[0]);
            } catch (Exception exception) {
                throw bad("申报记录没有保存成功");
            }
        }
    }

    private void createCc(String flowId, String at) {
        List<Map<String, Object>> recipients = jdbc.queryForList("""
                SELECT u.id, u.real_name, u.username
                FROM sys_user u
                JOIN sys_user_role ur ON ur.user_id = u.id
                JOIN sys_role r ON r.id = ur.role_id
                WHERE r.role_code = 'WAREHOUSE' AND r.deleted = 0
                  AND u.deleted = 0 AND u.status = 1
                ORDER BY u.id
                """);
        for (Map<String, Object> recipient : recipients) {
            Number id = (Number) recipient.get("id");
            String name = text(recipient.get("real_name") == null ? null : String.valueOf(recipient.get("real_name")));
            if (name.isEmpty()) {
                name = text(String.valueOf(recipient.get("username")));
            }
            jdbc.update("""
                    INSERT IGNORE INTO pur_emergency_cc
                    (flow_id, recipient_id, recipient_name, recipient_role, created_at)
                    VALUES (?, ?, ?, 'WAREHOUSE', ?)
                    """, flowId, id.longValue(), name, Timestamp.valueOf(LocalDateTime.parse(at)));
        }
    }

    private List<EmergencyFlow> loadFlows(String filter, Object... args) {
        Map<String, EmergencyFlow> flows = new LinkedHashMap<>();
        jdbc.query("""
                        SELECT id, biz_date, station_name, applicant_account_id, applicant_name, reason,
                               status, current_step, total_steps, created_at, finished_at, items_json
                        FROM pur_emergency_flow f
                        """ + filter + " ORDER BY created_at DESC, id DESC", rs -> {
            EmergencyFlow flow = new EmergencyFlow();
            flow.setId(rs.getString("id"));
            flow.setDate(rs.getDate("biz_date").toLocalDate().toString());
            flow.setDepartment(rs.getString("station_name"));
            long accountId = rs.getLong("applicant_account_id");
            flow.setApplicantAccountId(rs.wasNull() ? "" : Long.toString(accountId));
            flow.setApplicantName(rs.getString("applicant_name"));
            flow.setReason(rs.getString("reason"));
            flow.setStatus(rs.getString("status"));
            flow.setCurrentStep(rs.getInt("current_step"));
            flow.setTotalSteps(rs.getInt("total_steps"));
            flow.setCreatedAt(stamp(rs, "created_at"));
            flow.setFinishedAt(stamp(rs, "finished_at"));
            flow.setItems(readItems(rs.getString("items_json")));
            flows.put(flow.getId(), flow);
        }, args);
        if (flows.isEmpty()) {
            return new ArrayList<>();
        }
        String marks = String.join(",", java.util.Collections.nCopies(flows.size(), "?"));
        Object[] ids = flows.keySet().toArray();
        jdbc.query("""
                        SELECT id, flow_id, step_no, node_name, approver_role, status,
                               approver_name, comment, acted_at
                        FROM pur_emergency_step WHERE flow_id IN (
                        """ + marks + ") ORDER BY flow_id, step_no", rs -> {
            EmergencyFlow flow = flows.get(rs.getString("flow_id"));
            if (flow == null) {
                return;
            }
            EmergencyStep step = new EmergencyStep();
            step.setId(rs.getLong("id"));
            step.setStepNo(rs.getInt("step_no"));
            step.setNodeName(rs.getString("node_name"));
            step.setApproverRole(rs.getString("approver_role"));
            step.setApproverRoleName(roleName(step.getApproverRole()));
            step.setStatus(rs.getString("status"));
            step.setApproverName(rs.getString("approver_name"));
            step.setComment(rs.getString("comment"));
            step.setActedAt(stamp(rs, "acted_at"));
            flow.getSteps().add(step);
        }, ids);
        jdbc.query("""
                        SELECT id, flow_id, recipient_id, recipient_name, recipient_role, created_at, read_at
                        FROM pur_emergency_cc WHERE flow_id IN (
                        """ + marks + ") ORDER BY id", rs -> {
            EmergencyFlow flow = flows.get(rs.getString("flow_id"));
            if (flow == null) {
                return;
            }
            EmergencyCc cc = new EmergencyCc();
            cc.setId(rs.getLong("id"));
            cc.setFlowId(rs.getString("flow_id"));
            cc.setRecipientId(rs.getLong("recipient_id"));
            cc.setRecipientName(rs.getString("recipient_name"));
            cc.setRecipientRole(rs.getString("recipient_role"));
            cc.setCreatedAt(stamp(rs, "created_at"));
            cc.setReadAt(stamp(rs, "read_at"));
            flow.getCcs().add(cc);
        }, ids);
        return new ArrayList<>(flows.values());
    }

    private void annotate(EmergencyFlow flow, Actor actor) {
        EmergencyStep current = flow.getSteps().stream()
                .filter(step -> Objects.equals(step.getStepNo(), flow.getCurrentStep()))
                .findFirst().orElse(null);
        flow.setCurrentStepName(current == null ? "" : current.getNodeName());
        boolean actionable = "pending".equals(flow.getStatus())
                && current != null && actor.roleCode().equals(current.getApproverRole());
        flow.setActionable(actionable);
        for (EmergencyStep step : flow.getSteps()) {
            step.setActionable(actionable && Objects.equals(step.getStepNo(), flow.getCurrentStep()));
            step.setApproverRoleName(roleName(step.getApproverRole()));
        }
    }

    private List<HistoryAction> readHistory(String json) {
        if (json == null || json.isBlank()) {
            return new ArrayList<>();
        }
        try {
            List<HistoryAction> history = objectMapper.readValue(json, HISTORY);
            return history == null ? new ArrayList<>() : history;
        } catch (Exception exception) {
            log.warn("申报历史无法读取");
            return new ArrayList<>();
        }
    }

    private List<EmergencyItem> readItems(String json) {
        if (json == null || json.isBlank()) {
            return new ArrayList<>();
        }
        try {
            List<EmergencyItem> items = objectMapper.readValue(json, ITEMS);
            return items == null ? new ArrayList<>() : items;
        } catch (Exception exception) {
            log.warn("紧急审批食材快照无法读取");
            return new ArrayList<>();
        }
    }

    private Actor actor() {
        LoginUser user = SecurityUtils.getLoginUser();
        List<String> roles = user.getRoles() == null ? List.of() : user.getRoles();
        String name = user.getRealName() == null || user.getRealName().isBlank()
                ? user.getUsername() : user.getRealName();
        if (roles.contains("ADMIN")) {
            return new Actor(user.getUserId(), user.getUsername(), name, "admin", "ADMIN", null);
        }
        if (roles.contains("BUYER")) {
            return new Actor(user.getUserId(), user.getUsername(), name, "buyer", "BUYER", null);
        }
        if (roles.contains("WAREHOUSE")) {
            return new Actor(user.getUserId(), user.getUsername(), name, "warehouse", "WAREHOUSE", null);
        }
        if (roles.contains("KITCHEN")) {
            String station = null;
            if (user.getStationId() != null) {
                List<String> names = jdbc.query(
                        "SELECT station_name FROM sys_station WHERE id = ? AND deleted = 0 AND status = 1",
                        (rs, rowNum) -> rs.getString(1), user.getStationId());
                station = names.isEmpty() ? null : names.get(0);
            }
            if (station == null || station.isBlank()) {
                throw new BizException(HttpStatus.FORBIDDEN, "未分配厨房岗位");
            }
            return new Actor(user.getUserId(), user.getUsername(), name, "employee", "KITCHEN", station);
        }
        throw new BizException(HttpStatus.FORBIDDEN, "当前账号不能查看紧急审批");
    }

    private void bump() {
        events.publishEvent(new KitchenEvents.Changed());
        jdbc.update("""
                INSERT INTO pur_kitchen_clock (id, updated_at) VALUES (1, NOW(3))
                ON DUPLICATE KEY UPDATE updated_at = NOW(3)
                """);
    }

    private String stamp(ResultSet rs, String column) throws SQLException {
        Timestamp timestamp = rs.getTimestamp(column);
        return timestamp == null ? null : timestamp.toInstant().atZone(ZONE).format(STAMP);
    }

    private static String roleName(String role) {
        return switch (role == null ? "" : role) {
            case "ADMIN" -> "管理员";
            case "BUYER" -> "采购";
            case "WAREHOUSE" -> "仓管";
            case "KITCHEN" -> "厨房员工";
            default -> role;
        };
    }

    private static String actionComment(String value, boolean required) {
        String comment = text(value);
        if (required && comment.isEmpty()) {
            throw bad("退回必须填写原因");
        }
        if (comment.length() > 500) {
            throw bad("审批意见请控制在 500 字以内");
        }
        return comment;
    }

    private static String text(String value) {
        return value == null ? "" : value.trim();
    }

    private static String nowText() {
        return LocalDateTime.now(ZONE).format(STAMP);
    }

    private static BigDecimal plain(BigDecimal value) {
        if (value == null) {
            return null;
        }
        BigDecimal stripped = value.stripTrailingZeros();
        return stripped.scale() < 0 ? stripped.setScale(0) : stripped;
    }

    private static BizException bad(String message) {
        return new BizException(HttpStatus.BAD_REQUEST, message);
    }

    private static BizException deny(String message) {
        return new BizException(HttpStatus.FORBIDDEN, message);
    }

    private record Actor(Long id, String username, String name, String role, String roleCode, String department) {
    }
}
