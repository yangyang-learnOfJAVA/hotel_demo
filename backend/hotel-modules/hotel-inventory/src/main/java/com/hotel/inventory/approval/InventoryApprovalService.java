package com.hotel.inventory.approval;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotel.common.constant.HttpStatus;
import com.hotel.common.core.domain.LoginUser;
import com.hotel.common.exception.BizException;
import com.hotel.common.utils.SecurityUtils;
import com.hotel.inventory.approval.domain.InventoryApprovalBoard;
import com.hotel.inventory.approval.domain.InventoryApprovalCc;
import com.hotel.inventory.approval.domain.InventoryApprovalFlow;
import com.hotel.inventory.approval.domain.InventoryApprovalStep;
import com.hotel.inventory.support.BizNos;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 库存域的本地模拟飞书审批。
 *
 * 节点与采购域的紧急食材审批保持一致：管理员初审 → 采购复核 → 终审后抄送仓管。
 * 本服务只负责流程和节点；业务结果（扣库存、修改库存资料）由调用方在同一事务中完成。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InventoryApprovalService {

    public static final String BUSINESS_APPLY = "APPLY";
    public static final String BUSINESS_STOCK_EDIT = "STOCK_EDIT";
    public static final String STATUS_PENDING = "pending";
    public static final String STATUS_APPROVED = "approved";
    public static final String STATUS_REJECTED = "rejected";

    private static final List<Node> NODES = List.of(
            new Node(1, "管理员初审", "ADMIN"),
            new Node(2, "采购复核", "BUYER")
    );
    private static final TypeReference<List<String>> DETAIL_LINES = new TypeReference<>() {
    };

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    @Transactional(rollbackFor = Exception.class)
    public String start(String businessType, Long businessId, String bizNo, String title,
                        String reason, List<String> details) {
        LoginUser user = SecurityUtils.getLoginUser();
        String flowId = BizNos.next("WF");
        LocalDateTime now = LocalDateTime.now();
        jdbc.update("""
                        INSERT INTO inv_approval_flow
                            (id, business_type, business_id, biz_no, title, applicant_id, applicant_name,
                             reason, detail_json, status, current_step, total_steps, created_at, updated_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 1, ?, ?, ?)
                        """,
                flowId, businessType, businessId, bizNo, cut(title, 200), user.getUserId(),
                displayName(user), cut(reason, 500), writeDetails(details), STATUS_PENDING, NODES.size(), now, now);
        for (Node node : NODES) {
            jdbc.update("""
                            INSERT INTO inv_approval_step
                                (flow_id, step_no, node_name, approver_role, status)
                            VALUES (?, ?, ?, ?, 'pending')
                            """,
                    flowId, node.stepNo(), node.nodeName(), node.approverRole());
        }
        return flowId;
    }

    /**
     * 当前节点通过。最后一个节点通过后生成仓管抄送并结束流程。
     * 只修改审批数据；业务状态与库存结果由业务服务在同一事务中处理。
     */
    @Transactional(rollbackFor = Exception.class)
    public InventoryApprovalFlow approve(String flowId, String comment) {
        Actor actor = actor();
        InventoryApprovalFlow flow = requirePendingFlow(flowId, actor);
        InventoryApprovalStep current = currentStep(flow);
        String opinion = text(comment, 500, "审批意见");
        LocalDateTime now = LocalDateTime.now();
        markStep(current, "approved", actor, opinion, now);
        if (current.getStepNo() < flow.getTotalSteps()) {
            int changed = jdbc.update("""
                            UPDATE inv_approval_flow SET current_step = ?, updated_at = ?
                            WHERE id = ? AND status = 'pending' AND current_step = ?
                            """,
                    current.getStepNo() + 1, now, flow.getId(), current.getStepNo());
            if (changed != 1) {
                throw bad("审批状态已变化，请刷新后重试");
            }
        } else {
            int changed = jdbc.update("""
                            UPDATE inv_approval_flow SET status = 'approved', finished_at = ?, updated_at = ?
                            WHERE id = ? AND status = 'pending' AND current_step = ?
                            """,
                    now, now, flow.getId(), current.getStepNo());
            if (changed != 1) {
                throw bad("审批状态已变化，请刷新后重试");
            }
            createCc(flow.getId(), now);
        }
        return annotated(flow.getId());
    }

    /** 任一节点退回，流程结束；退回原因必填。 */
    @Transactional(rollbackFor = Exception.class)
    public InventoryApprovalFlow reject(String flowId, String comment) {
        Actor actor = actor();
        InventoryApprovalFlow flow = requirePendingFlow(flowId, actor);
        InventoryApprovalStep current = currentStep(flow);
        String reason = text(comment, 500, "退回原因");
        if (!StringUtils.hasText(reason)) {
            throw bad("退回必须填写原因");
        }
        LocalDateTime now = LocalDateTime.now();
        markStep(current, "rejected", actor, reason, now);
        int changed = jdbc.update("""
                        UPDATE inv_approval_flow SET status = 'rejected', finished_at = ?, updated_at = ?
                        WHERE id = ? AND status = 'pending' AND current_step = ?
                        """,
                now, now, flow.getId(), current.getStepNo());
        if (changed != 1) {
            throw bad("审批状态已变化，请刷新后重试");
        }
        return annotated(flow.getId());
    }

    public InventoryApprovalBoard board(String businessType) {
        Actor actor = actor();
        List<String> filters = new ArrayList<>();
        List<Object> args = new ArrayList<>();
        if (StringUtils.hasText(businessType)) {
            filters.add("f.business_type = ?");
            args.add(businessType.trim());
        }
        if (!"ADMIN".equals(actor.roleCode()) && !"BUYER".equals(actor.roleCode())) {
            filters.add("""
                    (f.applicant_id = ? OR EXISTS (SELECT 1 FROM inv_approval_cc c
                        WHERE c.flow_id = f.id AND c.recipient_id = ?))
                    """);
            args.add(actor.id());
            args.add(actor.id());
        }
        String filter = filters.isEmpty() ? null : "WHERE " + String.join(" AND ", filters);
        List<InventoryApprovalFlow> flows = loadFlows(false, filter, args.toArray());
        flows.forEach(flow -> annotate(flow, actor));
        InventoryApprovalBoard board = new InventoryApprovalBoard();
        board.setRole(actor.roleCode());
        board.setAccountId(actor.id());
        board.setAccountName(actor.name());
        board.setAccountRoleName(roleName(actor.roleCode()));
        board.setServerNow(LocalDateTime.now());
        board.setFlows(flows);
        return board;
    }

    public InventoryApprovalFlow findById(String flowId) {
        if (!StringUtils.hasText(flowId)) {
            return null;
        }
        List<InventoryApprovalFlow> flows = loadFlows(false, "WHERE f.id = ?", flowId.trim());
        InventoryApprovalFlow flow = flows.isEmpty() ? null : flows.get(0);
        if (flow != null) {
            annotate(flow, actor());
        }
        return flow;
    }

    public InventoryApprovalFlow findForBusiness(String businessType, Long businessId) {
        if (!StringUtils.hasText(businessType) || businessId == null) {
            return null;
        }
        List<InventoryApprovalFlow> flows = loadFlows(false,
                "WHERE f.business_type = ? AND f.business_id = ?", businessType, businessId);
        InventoryApprovalFlow flow = flows.isEmpty() ? null : flows.get(0);
        if (flow != null) {
            annotate(flow, actor());
        }
        return flow;
    }

    public Map<Long, InventoryApprovalFlow> mapForBusiness(String businessType, List<Long> businessIds) {
        if (!StringUtils.hasText(businessType) || businessIds == null || businessIds.isEmpty()) {
            return Map.of();
        }
        Actor actor = actor();
        String marks = String.join(",", java.util.Collections.nCopies(businessIds.size(), "?"));
        Object[] args = new Object[businessIds.size() + 1];
        args[0] = businessType;
        for (int i = 0; i < businessIds.size(); i++) {
            args[i + 1] = businessIds.get(i);
        }
        List<InventoryApprovalFlow> flows = loadFlows(false,
                "WHERE f.business_type = ? AND f.business_id IN (" + marks + ")", args);
        Map<Long, InventoryApprovalFlow> result = new LinkedHashMap<>();
        for (InventoryApprovalFlow flow : flows) {
            annotate(flow, actor);
            result.putIfAbsent(flow.getBusinessId(), flow);
        }
        return result;
    }

    @Transactional(rollbackFor = Exception.class)
    public InventoryApprovalBoard markCcRead(Long ccId) {
        Actor actor = actor();
        if (ccId == null) {
            throw bad("抄送记录不存在");
        }
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT recipient_id FROM inv_approval_cc WHERE id = ?", ccId);
        if (rows.isEmpty()) {
            throw bad("抄送记录不存在");
        }
        Number recipientId = (Number) rows.get(0).get("recipient_id");
        if (recipientId == null || !Objects.equals(recipientId.longValue(), actor.id())) {
            throw deny("只能处理抄送给自己的记录");
        }
        jdbc.update("UPDATE inv_approval_cc SET read_at = COALESCE(read_at, ?) WHERE id = ?",
                LocalDateTime.now(), ccId);
        return board(null);
    }

    private InventoryApprovalFlow annotated(String flowId) {
        List<InventoryApprovalFlow> flows = loadFlows(false, "WHERE f.id = ?", flowId);
        if (flows.isEmpty()) {
            return null;
        }
        annotate(flows.get(0), actor());
        return flows.get(0);
    }

    private InventoryApprovalFlow requirePendingFlow(String flowId, Actor actor) {
        if (!StringUtils.hasText(flowId)) {
            throw bad("缺少审批流程编号");
        }
        List<InventoryApprovalFlow> flows = loadFlows(true, "WHERE f.id = ?", flowId.trim());
        InventoryApprovalFlow flow = flows.isEmpty() ? null : flows.get(0);
        if (flow == null) {
            throw new BizException(HttpStatus.NOT_FOUND, "审批流程不存在");
        }
        if (!STATUS_PENDING.equals(flow.getStatus())) {
            throw bad("该审批已完成，请刷新后查看结果");
        }
        InventoryApprovalStep current = currentStep(flow);
        if (!actor.roleCode().equals(current.getApproverRole())) {
            throw deny("当前节点由" + roleName(current.getApproverRole()) + "处理");
        }
        return flow;
    }

    private void markStep(InventoryApprovalStep step, String status, Actor actor, String comment, LocalDateTime at) {
        int changed = jdbc.update("""
                        UPDATE inv_approval_step
                        SET status = ?, approver_id = ?, approver_name = ?, comment = ?, acted_at = ?
                        WHERE id = ? AND status = 'pending'
                        """,
                status, actor.id(), actor.name(), comment, at, step.getId());
        if (changed != 1) {
            throw bad("审批状态已变化，请刷新后重试");
        }
    }

    private InventoryApprovalStep currentStep(InventoryApprovalFlow flow) {
        return flow.getSteps().stream()
                .filter(step -> Objects.equals(step.getStepNo(), flow.getCurrentStep()))
                .findFirst()
                .orElseThrow(() -> bad("审批节点配置缺失"));
    }

    private void createCc(String flowId, LocalDateTime at) {
        List<Map<String, Object>> recipients = jdbc.queryForList("""
                SELECT DISTINCT u.id, u.real_name, u.username
                FROM sys_user u
                JOIN sys_user_role ur ON ur.user_id = u.id
                JOIN sys_role r ON r.id = ur.role_id
                WHERE r.role_code = 'WAREHOUSE' AND r.deleted = 0
                  AND u.deleted = 0 AND u.status = 1
                ORDER BY u.id
                """);
        for (Map<String, Object> recipient : recipients) {
            Number id = (Number) recipient.get("id");
            String name = nameOf(recipient.get("real_name"), recipient.get("username"));
            jdbc.update("""
                            INSERT IGNORE INTO inv_approval_cc (flow_id, recipient_id, recipient_name, created_at)
                            VALUES (?, ?, ?, ?)
                            """,
                    flowId, id.longValue(), cut(name, 64), at);
        }
    }

    private void annotate(InventoryApprovalFlow flow, Actor actor) {
        InventoryApprovalStep current = flow.getSteps().stream()
                .filter(step -> Objects.equals(step.getStepNo(), flow.getCurrentStep()))
                .findFirst().orElse(null);
        flow.setCurrentStepName(current == null ? "" : current.getNodeName());
        boolean actionable = STATUS_PENDING.equals(flow.getStatus())
                && current != null && actor.roleCode().equals(current.getApproverRole());
        flow.setActionable(actionable);
        for (InventoryApprovalStep step : flow.getSteps()) {
            step.setApproverRoleName(roleName(step.getApproverRole()));
            step.setActionable(actionable && Objects.equals(step.getStepNo(), flow.getCurrentStep()));
        }
    }

    private List<InventoryApprovalFlow> loadFlows(boolean lock, String filter, Object... params) {
        String sql = """
                SELECT f.id, f.business_type, f.business_id, f.biz_no, f.title, f.applicant_id,
                       f.applicant_name, f.reason, f.detail_json, f.status, f.current_step,
                       f.total_steps, f.created_at, f.finished_at
                FROM inv_approval_flow f
                """ + (filter == null ? "" : " " + filter)
                + " ORDER BY f.created_at DESC, f.id DESC" + (lock ? " FOR UPDATE" : "");
        List<InventoryApprovalFlow> flows = jdbc.query(sql, (rs, rowNum) -> mapFlow(rs), params);
        if (flows.isEmpty()) {
            return flows;
        }
        List<String> ids = flows.stream().map(InventoryApprovalFlow::getId).toList();
        String marks = String.join(",", java.util.Collections.nCopies(ids.size(), "?"));
        Map<String, InventoryApprovalFlow> byId = new LinkedHashMap<>();
        flows.forEach(flow -> byId.put(flow.getId(), flow));
        jdbc.query("SELECT id, flow_id, step_no, node_name, approver_role, status, approver_id, "
                        + "approver_name, comment, acted_at FROM inv_approval_step "
                        + "WHERE flow_id IN (" + marks + ") ORDER BY flow_id, step_no",
                (rs, rowNum) -> {
                    InventoryApprovalFlow flow = byId.get(rs.getString("flow_id"));
                    if (flow == null) {
                        return null;
                    }
                    InventoryApprovalStep step = new InventoryApprovalStep();
                    step.setId(rs.getLong("id"));
                    step.setStepNo(rs.getInt("step_no"));
                    step.setNodeName(rs.getString("node_name"));
                    step.setApproverRole(rs.getString("approver_role"));
                    step.setStatus(rs.getString("status"));
                    long approverId = rs.getLong("approver_id");
                    step.setApproverId(rs.wasNull() ? null : approverId);
                    step.setApproverName(rs.getString("approver_name"));
                    step.setComment(rs.getString("comment"));
                    step.setActedAt(local(rs, "acted_at"));
                    flow.getSteps().add(step);
                    return null;
                }, ids.toArray());
        jdbc.query("SELECT id, flow_id, recipient_id, recipient_name, created_at, read_at "
                        + "FROM inv_approval_cc WHERE flow_id IN (" + marks + ") ORDER BY id",
                (rs, rowNum) -> {
                    InventoryApprovalFlow flow = byId.get(rs.getString("flow_id"));
                    if (flow == null) {
                        return null;
                    }
                    InventoryApprovalCc cc = new InventoryApprovalCc();
                    cc.setId(rs.getLong("id"));
                    cc.setFlowId(rs.getString("flow_id"));
                    cc.setRecipientId(rs.getLong("recipient_id"));
                    cc.setRecipientName(rs.getString("recipient_name"));
                    cc.setCreatedAt(local(rs, "created_at"));
                    cc.setReadAt(local(rs, "read_at"));
                    flow.getCcs().add(cc);
                    return null;
                }, ids.toArray());
        return flows;
    }

    private InventoryApprovalFlow mapFlow(ResultSet rs) throws SQLException {
        InventoryApprovalFlow flow = new InventoryApprovalFlow();
        flow.setId(rs.getString("id"));
        flow.setBusinessType(rs.getString("business_type"));
        flow.setBusinessId(rs.getLong("business_id"));
        flow.setBizNo(rs.getString("biz_no"));
        flow.setTitle(rs.getString("title"));
        flow.setApplicantId(rs.getLong("applicant_id"));
        flow.setApplicantName(rs.getString("applicant_name"));
        flow.setReason(rs.getString("reason"));
        flow.setStatus(rs.getString("status"));
        flow.setCurrentStep(rs.getInt("current_step"));
        flow.setTotalSteps(rs.getInt("total_steps"));
        flow.setCreatedAt(local(rs, "created_at"));
        flow.setFinishedAt(local(rs, "finished_at"));
        flow.setDetails(readDetails(rs.getString("detail_json")));
        return flow;
    }

    private List<String> readDetails(String json) {
        if (!StringUtils.hasText(json)) {
            return new ArrayList<>();
        }
        try {
            List<String> rows = objectMapper.readValue(json, DETAIL_LINES);
            return rows == null ? new ArrayList<>() : new ArrayList<>(rows);
        } catch (Exception exception) {
            log.warn("库存审批内容无法读取");
            return new ArrayList<>();
        }
    }

    private String writeDetails(List<String> details) {
        try {
            return objectMapper.writeValueAsString(details == null ? List.of() : details);
        } catch (JsonProcessingException exception) {
            throw new BizException("审批内容无法保存");
        }
    }

    private Actor actor() {
        LoginUser user = SecurityUtils.getLoginUser();
        List<String> roles = user.getRoles();
        if (roles == null || roles.size() != 1 || !StringUtils.hasText(roles.get(0))) {
            throw new BizException(HttpStatus.FORBIDDEN, "当前账号角色异常");
        }
        return new Actor(user.getUserId(), roles.get(0), displayName(user), user.getUsername());
    }

    private static String displayName(LoginUser user) {
        if (StringUtils.hasText(user.getRealName())) {
            return user.getRealName().trim();
        }
        if (StringUtils.hasText(user.getUsername())) {
            return user.getUsername().trim();
        }
        return String.valueOf(user.getUserId());
    }

    private static String nameOf(Object realName, Object username) {
        if (realName != null && StringUtils.hasText(String.valueOf(realName))) {
            return String.valueOf(realName).trim();
        }
        return username == null ? "" : String.valueOf(username).trim();
    }

    private static String text(String raw, int max, String label) {
        if (!StringUtils.hasText(raw)) {
            return "";
        }
        String value = raw.trim();
        if (value.length() > max) {
            throw bad(label + "不能超过" + max + "个字");
        }
        return value;
    }

    private static String cut(String raw, int max) {
        if (raw == null) {
            return null;
        }
        String value = raw.trim();
        return value.length() <= max ? value : value.substring(0, max);
    }

    private static LocalDateTime local(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toLocalDateTime();
    }

    private static String roleName(String role) {
        return switch (role == null ? "" : role) {
            case "ADMIN" -> "管理员";
            case "BUYER" -> "采购";
            case "WAREHOUSE" -> "仓管";
            case "APPLICANT" -> "申领人";
            case "KITCHEN" -> "厨房员工";
            default -> role;
        };
    }

    private static BizException bad(String message) {
        return new BizException(HttpStatus.BAD_REQUEST, message);
    }

    private static BizException deny(String message) {
        return new BizException(HttpStatus.FORBIDDEN, message);
    }

    private record Actor(Long id, String roleCode, String name, String username) {
    }

    private record Node(int stepNo, String nodeName, String approverRole) {
    }
}
