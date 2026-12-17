package com.hotel.purchase.requisition;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotel.common.constant.HttpStatus;
import com.hotel.common.core.domain.LoginUser;
import com.hotel.common.exception.BizException;
import com.hotel.common.utils.SecurityUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Time;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class KitchenRequisitionService {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS");
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");
    private static final DateTimeFormatter HHMM = DateTimeFormatter.ofPattern("HH:mm");
    private static final String DEFAULT_CUTOFF = "16:00";
    private static final TypeReference<List<HistoryAction>> HISTORY = new TypeReference<>() {
    };

    private final org.springframework.context.ApplicationEventPublisher events;
    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    public void requireKitchenEmployee() {
        if (!"employee".equals(actor().role())) {
            throw deny("仅部门申报账号可使用语音录入");
        }
    }

    public KitchenBoard board() {
        return board(actor());
    }

    public CatalogPage catalog(String department, String category, String keyword, Integer offset, Integer limit) {
        Actor actor = actor();
        String station = catalogDepartment(actor, department);
        String categoryName = category == null ? "" : category.trim();
        String term = keyword == null ? "" : keyword.trim();
        int from = offset == null || offset < 0 ? 0 : offset;
        int size = limit == null ? 100 : Math.min(2000, Math.max(1, limit));

        StringBuilder where = new StringBuilder(" WHERE station_name = ?");
        List<Object> args = new ArrayList<>();
        args.add(station);
        if (!categoryName.isEmpty()) {
            where.append(" AND category_name = ?");
            args.add(categoryName);
        }
        if (!term.isEmpty()) {
            where.append(" AND (item_name LIKE ? OR CAST(IFNULL(item_number, '') AS CHAR) LIKE ?)");
            String like = "%" + term + "%";
            args.add(like);
            args.add(like);
        }
        Integer total = jdbc.queryForObject("SELECT COUNT(*) FROM pur_catalog_item" + where, Integer.class, args.toArray());
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(size);
        pageArgs.add(from);
        List<CatalogItem> items = jdbc.query(
                "SELECT item_number, category_name, item_name, unit, source_row FROM pur_catalog_item"
                        + where + " ORDER BY source_row LIMIT ? OFFSET ?",
                (rs, rowNum) -> mapCatalog(rs),
                pageArgs.toArray());
        CatalogPage page = new CatalogPage();
        page.setItems(items);
        page.setTotal(total == null ? 0 : total);
        page.setCategories(jdbc.query(
                "SELECT DISTINCT category_name FROM pur_catalog_item WHERE station_name = ? AND category_name <> '' ORDER BY category_name",
                (rs, rowNum) -> rs.getString(1),
                station));
        return page;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public KitchenBoard submit(SubmitRequest request) {
        Actor actor = actor();
        if (!"employee".equals(actor.role()) || actor.department() == null || request == null || request.getItems() == null) {
            throw deny("当前账号不能提交申报");
        }
        LocalDate date = parseDate(request.getDate());
        if (request.getItems().isEmpty()) {
            throw bad("至少添加一项申报食材");
        }
        LocalDateTime now = LocalDateTime.now(ZONE);
        boolean emergency = afterCutoff(date, now);
        String emergencyReason = text(request.getEmergencyReason());
        if (emergency && emergencyReason.isEmpty()) {
            throw bad("当前业务日已过 " + cutoffTimeText() + " 常规收集截止时间，请填写紧急原因");
        }
        if (emergencyReason.length() > 500) {
            throw bad("紧急原因请控制在 500 字以内");
        }
        String at = now.format(STAMP);
        lockStation(actor.department());
        List<String> entryIds = new ArrayList<>();
        for (LineRequest raw : request.getItems()) {
            if (raw == null) {
                throw bad("类别、品名、单位或数量无效：");
            }
            String itemName = text(raw.getItemName());
            if (!validItem(raw, itemName)) {
                throw bad("类别、品名、单位或数量无效：" + itemName);
            }
            String note = text(raw.getNote());
            if (note.length() > 500) {
                throw bad("备注请控制在 500 字以内");
            }
            checkReduction(date, actor.department(), itemName, text(raw.getUnit()), raw.getQuantity());
            String id = UUID.randomUUID().toString();
            HistoryAction history = action(emergency ? "提交紧急申报" : "提交申报", actor.name(), at,
                    emergency ? "紧急原因：" + emergencyReason : null);
            jdbc.update("""
                            INSERT INTO pur_req_entry
                            (id, biz_date, station_name, item_number, source_row, category_name, supplier_name, item_name,
                             quantity, unit, note, person_name, account_id, status, submitted_at, history_json, deleted)
                            VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,'pending',?,?,0)
                            """,
                    id, date, actor.department(), null, null,
                    text(raw.getCategory()), "", itemName, raw.getQuantity(), text(raw.getUnit()),
                    note, actor.name(), actor.id(), Timestamp.valueOf(LocalDateTime.parse(at)), writeHistory(List.of(history)));
            entryIds.add(id);
        }
        if (emergency) {
            startEmergencyFlow(entryIds, date, actor, emergencyReason, at);
        }
        bump();
        return board(actor);
    }

    @Transactional
    public KitchenBoard approve(ApproveRequest request) {
        Actor actor = actor();
        if (!"admin".equals(actor.role()) || request == null || request.getIds() == null) {
            throw deny("只有管理端可以审核");
        }
        String at = nowText();
        for (String id : request.getIds()) {
            KitchenRequisition item = findEntry(id);
            if (item == null || !"pending".equals(item.getStatus())) {
                continue;
            }
            item.getHistory().add(action("批量通过", actor.name(), at, null));
            jdbc.update("UPDATE pur_req_entry SET status = 'approved', history_json = ? WHERE id = ? AND status = 'pending' AND deleted = 0",
                    writeHistory(item.getHistory()), id);
        }
        bump();
        return board(actor);
    }

    @Transactional
    public KitchenBoard sendBack(ReturnRequest request) {
        Actor actor = actor();
        if (!"admin".equals(actor.role())) {
            throw deny("只有管理端可以退回");
        }
        String reason = request == null ? "" : text(request.getReason());
        KitchenRequisition item = request == null ? null : findEntry(request.getId());
        if (item == null || !"pending".equals(item.getStatus()) || reason.isEmpty()) {
            throw bad("需要待审核申报和退回原因");
        }
        if (reason.length() > 500) {
            throw bad("退回原因请控制在 500 字以内");
        }
        String at = nowText();
        item.getHistory().add(action("退回修改", actor.name(), at, reason));
        jdbc.update("UPDATE pur_req_entry SET status = 'returned', history_json = ? WHERE id = ? AND status = 'pending' AND deleted = 0",
                writeHistory(item.getHistory()), item.getId());
        bump();
        return board(actor);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public KitchenBoard resubmit(ResubmitRequest request) {
        Actor actor = actor();
        KitchenRequisition item = request == null ? null : findEntry(request.getId());
        if (!"employee".equals(actor.role()) || item == null || !java.util.Objects.equals(actor.department(), item.getDepartment())
                || !actor.id().toString().equals(item.getAccountId()) || !"returned".equals(item.getStatus())) {
            throw deny("只能修改本人被退回的申报");
        }
        String itemName = text(request.getItemName());
        if (!validItem(request, itemName)) {
            throw bad("请选择有效食材并填写数量");
        }
        String note = text(request.getNote());
        if (note.length() > 500) {
            throw bad("备注请控制在 500 字以内");
        }
        LocalDate date = parseDate(item.getDate());
        lockStation(actor.department());
        checkReduction(date, actor.department(), itemName, text(request.getUnit()), request.getQuantity());
        LocalDateTime now = LocalDateTime.now(ZONE);
        boolean emergency = afterCutoff(date, now);
        String emergencyReason = text(request.getEmergencyReason());
        if (emergency && emergencyReason.isEmpty()) {
            throw bad("当前业务日已过 " + cutoffTimeText() + " 常规收集截止时间，请填写紧急原因");
        }
        if (emergencyReason.length() > 500) {
            throw bad("紧急原因请控制在 500 字以内");
        }
        String at = now.format(STAMP);
        item.getHistory().add(action(emergency ? "修改后重新提交（紧急审批）" : "修改后重新提交",
                actor.name(), at, emergency ? "紧急原因：" + emergencyReason : null));
        int updated = jdbc.update("""
                        UPDATE pur_req_entry
                        SET item_number = ?, source_row = ?, category_name = ?, item_name = ?, unit = ?, quantity = ?,
                            note = ?, status = 'pending', submitted_at = ?, history_json = ?,
                            emergency = 0, emergency_flow_id = NULL
                        WHERE id = ? AND status = 'returned' AND deleted = 0 AND account_id = ?
                        """,
                null, null, text(request.getCategory()), itemName, text(request.getUnit()),
                request.getQuantity(), note, Timestamp.valueOf(LocalDateTime.parse(at)),
                writeHistory(item.getHistory()), item.getId(), actor.id());
        if (updated != 1) throw bad("申报状态已变化，请刷新后重试");
        if (emergency) {
            startEmergencyFlow(List.of(item.getId()), date, actor, emergencyReason, at);
        }
        bump();
        return board(actor);
    }

    @Transactional
    public KitchenBoard loss(LossRequest request) {
        Actor actor = actor();
        if (!"employee".equals(actor.role()) || actor.department() == null) {
            throw deny("当前账号不能登记贵重食材");
        }
        String itemName = request == null ? "" : text(request.getItemName());
        BigDecimal quantity = request == null ? null : request.getQuantity();
        String unit = request == null ? "" : text(request.getUnit());
        String reason = request == null ? "" : text(request.getReason());
        String recordType = request == null || request.getRecordType() == null ? "LOSS" : request.getRecordType();
        if (!List.of("LOSS", "USAGE").contains(recordType)) throw bad("请选择正常使用或报损");
        Integer precious = jdbc.queryForObject("SELECT COUNT(*) FROM pur_precious_name WHERE item_name = ?", Integer.class, itemName);
        boolean allowed = precious != null && precious > 0
                && quantity != null && quantity.signum() > 0 && quantity.compareTo(new BigDecimal("1000000")) <= 0
                && quantity.stripTrailingZeros().scale() <= 3
                && !unit.isEmpty() && unit.length() <= 24
                && !reason.isEmpty() && reason.length() <= 500;
        if (!allowed) {
            throw bad("贵重食材、有效数量、单位和 500 字以内的原因均为必填");
        }
        String at = nowText();
        jdbc.update("""
                        INSERT INTO pur_food_loss
                        (id, item_name, station_name, person_name, account_id, quantity, unit, reason, created_at, record_type)
                        VALUES (?,?,?,?,?,?,?,?,?,?)
                        """,
                UUID.randomUUID().toString(), itemName, actor.department(), actor.name(), actor.id(), quantity, unit, reason,
                Timestamp.valueOf(LocalDateTime.parse(at)), recordType);
        bump();
        return board(actor);
    }

    @Transactional
    public KitchenBoard precious(PreciousRequest request) {
        Actor actor = actor();
        if (!"admin".equals(actor.role())) {
            throw deny("只有管理端可以修改贵重标记");
        }
        String itemName = request == null ? "" : text(request.getItemName());
        Integer exists = jdbc.queryForObject("SELECT COUNT(*) FROM pur_catalog_item WHERE item_name = ?", Integer.class, itemName);
        if (itemName.isEmpty() || exists == null || exists == 0) {
            throw bad("食材不存在");
        }
        if (Boolean.TRUE.equals(request.getEnabled())) {
            Integer max = jdbc.queryForObject("SELECT COALESCE(MAX(sort_no), 0) FROM pur_precious_name", Integer.class);
            jdbc.update("INSERT IGNORE INTO pur_precious_name (item_name, sort_no) VALUES (?, ?)", itemName, (max == null ? 0 : max) + 1);
        } else {
            jdbc.update("DELETE FROM pur_precious_name WHERE item_name = ?", itemName);
        }
        bump();
        return board(actor);
    }

    @Transactional
    public KitchenBoard updateCutoff(CutoffRequest request) {
        Actor actor = actor();
        if (!"admin".equals(actor.role())) {
            throw deny("只有管理端可以修改收集截止时间");
        }
        String cutoff = request == null ? "" : text(request.getCutoffTime());
        if (!cutoff.matches("([01]\\d|2[0-3]):[0-5]\\d")) {
            throw bad("截止时间格式应为 HH:mm");
        }
        LocalTime time = LocalTime.parse(cutoff, HHMM);
        String at = nowText();
        jdbc.update("""
                        INSERT INTO pur_collection_config (id, cutoff_time, updated_by, updated_at)
                        VALUES (1, ?, ?, ?)
                        ON DUPLICATE KEY UPDATE cutoff_time = VALUES(cutoff_time),
                          updated_by = VALUES(updated_by), updated_at = VALUES(updated_at)
                        """,
                Time.valueOf(time), actor.name(), Timestamp.valueOf(LocalDateTime.parse(at)));
        bump();
        return board(actor);
    }

    private KitchenBoard board(Actor actor) {
        KitchenBoard board = new KitchenBoard();
        board.setRole(actor.role());
        board.setDepartment(actor.department());
        KitchenAccount account = new KitchenAccount();
        account.setId(String.valueOf(actor.id()));
        account.setUsername(actor.username());
        account.setName(actor.name());
        account.setRole(actor.role());
        account.setDepartment(actor.department());
        board.setCurrentAccount(account);
        board.setDepartments(departments());
        board.setCategories(jdbc.query(
                "SELECT DISTINCT category_name FROM pur_catalog_item WHERE category_name <> '' ORDER BY category_name",
                (rs, rowNum) -> rs.getString(1)));
        board.setPreciousItems(jdbc.query("SELECT item_name FROM pur_precious_name ORDER BY sort_no, item_name",
                (rs, rowNum) -> rs.getString(1)));
        List<KitchenRequisition> entries = loadRequisitions(actor);
        attachEmergencyInfo(entries);
        board.setRequisitions(entries);
        board.setLosses(loadLosses(actor));
        board.setUrgentPendingByDate(urgentPending(actor));
        board.setUpdatedAt(updatedAt());
        board.setCollection(collectionWindow());
        return board;
    }

    private java.util.Map<String, Integer> urgentPending(Actor actor) {
        String scope = switch (actor.role()) {
            case "employee" -> " AND e.station_name = ?";
            case "buyer" -> " AND s.approver_role = 'BUYER' AND s.status = 'pending'";
            default -> "";
        };
        var counts = new java.util.LinkedHashMap<String, Integer>();
        jdbc.query("""
                SELECT e.biz_date, COUNT(*) AS pending_count FROM pur_req_entry e
                JOIN pur_emergency_flow f ON f.id=e.emergency_flow_id AND f.status='pending'
                JOIN pur_emergency_step s ON s.flow_id=f.id AND s.step_no=f.current_step
                WHERE e.deleted=0 AND e.status='emergency_pending'
                """ + scope + " GROUP BY e.biz_date", (org.springframework.jdbc.core.RowCallbackHandler) rs ->
                counts.put(rs.getString("biz_date"), rs.getInt("pending_count")),
                "employee".equals(actor.role()) ? new Object[]{actor.department()} : new Object[0]);
        return counts;
    }

    private List<KitchenRequisition> loadRequisitions(Actor actor) {
        if ("employee".equals(actor.role())) {
            return jdbc.query("""
                            SELECT * FROM pur_req_entry
                            WHERE deleted = 0 AND station_name = ?
                            ORDER BY submitted_at DESC, id DESC
                            """,
                    (rs, rowNum) -> mapEntry(rs), actor.department());
        }
        if ("buyer".equals(actor.role())) {
            return jdbc.query("""
                            SELECT * FROM pur_req_entry
                            WHERE deleted = 0 AND status = 'approved'
                            ORDER BY submitted_at DESC, id DESC
                            """,
                    (rs, rowNum) -> mapEntry(rs));
        }
        return jdbc.query("""
                        SELECT * FROM pur_req_entry
                        WHERE deleted = 0
                        ORDER BY submitted_at DESC, id DESC
                        """,
                (rs, rowNum) -> mapEntry(rs));
    }

    private List<KitchenLoss> loadLosses(Actor actor) {
        if ("buyer".equals(actor.role())) {
            return List.of();
        }
        if ("employee".equals(actor.role())) {
            return jdbc.query("""
                            SELECT * FROM pur_food_loss WHERE station_name = ? ORDER BY created_at DESC, id DESC
                            """,
                    (rs, rowNum) -> mapLoss(rs), actor.department());
        }
        return jdbc.query("SELECT * FROM pur_food_loss ORDER BY created_at DESC, id DESC",
                (rs, rowNum) -> mapLoss(rs));
    }

    private void attachEmergencyInfo(List<KitchenRequisition> entries) {
        for (KitchenRequisition entry : entries) {
            if (entry.getEmergencyFlowId() == null || entry.getEmergencyFlowId().isBlank()) {
                continue;
            }
            List<Object[]> rows = jdbc.query("""
                            SELECT f.status, f.current_step, f.total_steps, s.node_name
                            FROM pur_emergency_flow f
                            LEFT JOIN pur_emergency_step s ON s.flow_id = f.id AND s.step_no = f.current_step
                            WHERE f.id = ?
                            """,
                    (rs, rowNum) -> new Object[]{rs.getString(1), rs.getInt(2), rs.getInt(3), rs.getString(4)},
                    entry.getEmergencyFlowId());
            if (rows.isEmpty()) {
                continue;
            }
            Object[] row = rows.get(0);
            entry.setEmergencyFlowStatus((String) row[0]);
            entry.setEmergencyCurrentStep((Integer) row[1]);
            entry.setEmergencyTotalSteps((Integer) row[2]);
            entry.setEmergencyCurrentStepName((String) row[3]);
        }
    }

    private CollectionWindow collectionWindow() {
        CollectionWindow window = new CollectionWindow();
        window.setCutoffTime(cutoffTimeText());
        window.setServerNow(LocalDateTime.now(ZONE).format(STAMP));
        window.setTimezone("Asia/Shanghai");
        List<Object[]> changes = jdbc.query("""
                        SELECT updated_by, updated_at FROM pur_collection_config WHERE id = 1
                        """,
                (rs, rowNum) -> new Object[]{rs.getString(1), rs.getTimestamp(2)});
        if (!changes.isEmpty()) {
            window.setUpdatedBy((String) changes.get(0)[0]);
            Timestamp updated = (Timestamp) changes.get(0)[1];
            window.setUpdatedAt(updated == null ? null : updated.toInstant().atZone(ZONE).format(STAMP));
        }
        return window;
    }

    private String cutoffTimeText() {
        List<String> rows = jdbc.query("""
                        SELECT DATE_FORMAT(cutoff_time, '%H:%i') FROM pur_collection_config WHERE id = 1
                        """,
                (rs, rowNum) -> rs.getString(1));
        return rows.isEmpty() || rows.get(0) == null ? DEFAULT_CUTOFF : rows.get(0);
    }

    private boolean afterCutoff(LocalDate date, LocalDateTime now) {
        LocalTime cutoff = LocalTime.parse(cutoffTimeText(), HHMM);
        return !now.isBefore(date.atTime(cutoff));
    }

    private void startEmergencyFlow(List<String> entryIds, LocalDate date, Actor actor, String reason, String at) {
        List<EmergencyFlowSpec.Node> nodes = EmergencyFlowSpec.NODES;
        String flowId = "em-" + UUID.randomUUID().toString().replace("-", "");
        Timestamp createdAt = Timestamp.valueOf(LocalDateTime.parse(at));
        jdbc.update("""
                        INSERT INTO pur_emergency_flow
                        (id, biz_date, station_name, applicant_account_id, applicant_name, reason,
                         status, current_step, total_steps, created_at)
                        VALUES (?,?,?,?,?,?,'pending',1,?,?)
                        """,
                flowId, date, actor.department(), actor.id(), actor.name(), reason, nodes.size(), createdAt);
        for (EmergencyFlowSpec.Node node : nodes) {
            jdbc.update("""
                            INSERT INTO pur_emergency_step
                            (flow_id, step_no, node_name, approver_role)
                            VALUES (?,?,?,?)
                            """,
                    flowId, node.stepNo(), node.nodeName(), node.approverRole());
        }
        for (String id : entryIds) {
            int changed = jdbc.update("""
                            UPDATE pur_req_entry SET emergency = 1, emergency_flow_id = ?, status = 'emergency_pending'
                            WHERE id = ? AND status = 'pending' AND deleted = 0
                            """,
                    flowId, id);
            if (changed != 1) {
                throw bad("申报状态已变化，请刷新后重试");
            }
        }
        List<EmergencyItem> snapshot = jdbc.query("""
                        SELECT id, category_name, item_name, quantity, unit, note
                        FROM pur_req_entry
                        WHERE emergency_flow_id = ? AND deleted = 0
                        ORDER BY submitted_at, id
                        """,
                (rs, rowNum) -> {
                    EmergencyItem item = new EmergencyItem();
                    item.setId(rs.getString("id"));
                    item.setCategory(rs.getString("category_name"));
                    item.setItemName(rs.getString("item_name"));
                    item.setQuantity(plain(rs.getBigDecimal("quantity")));
                    item.setUnit(rs.getString("unit"));
                    item.setNote(rs.getString("note"));
                    return item;
                }, flowId);
        try {
            jdbc.update("UPDATE pur_emergency_flow SET items_json = ? WHERE id = ?",
                    objectMapper.writeValueAsString(snapshot), flowId);
        } catch (Exception exception) {
            throw bad("紧急审批流程没有保存成功");
        }
    }

    private KitchenRequisition findEntry(String id) {
        if (id == null || id.isBlank()) {
            return null;
        }
        List<KitchenRequisition> rows = jdbc.query("SELECT * FROM pur_req_entry WHERE id = ? AND deleted = 0",
                (rs, rowNum) -> mapEntry(rs), id);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private void lockStation(String station) {
        jdbc.query("SELECT id FROM sys_station WHERE station_name=? AND deleted=0 AND status=1 FOR UPDATE",
                (rs, row) -> rs.getLong(1), station);
    }

    private void checkReduction(LocalDate date, String station, String item, String unit, BigDecimal quantity) {
        if (quantity.signum() > 0) return;
        BigDecimal available = jdbc.queryForObject("""
                SELECT COALESCE(SUM(CASE
                    WHEN quantity>0 THEN GREATEST(quantity-COALESCE(recv_qty,0),0)
                    ELSE quantity END),0)
                FROM pur_req_entry
                WHERE deleted=0 AND biz_date=? AND station_name=? AND item_name=? AND unit=?
                  AND (status='approved' OR (quantity<0 AND status IN ('pending','emergency_pending')))
                """, BigDecimal.class, date, station, item, unit);
        if (available == null || quantity.negate().compareTo(available) > 0) {
            throw bad("减量不能超过本部门同日同品名、同单位的已通过未实收数量，当前可减 "
                    + (available == null ? "0" : available.max(BigDecimal.ZERO).stripTrailingZeros().toPlainString()) + " " + unit);
        }
    }

    private boolean validItem(LineRequest line, String name) {
        String category = text(line.getCategory());
        String unit = text(line.getUnit());
        BigDecimal quantity = line.getQuantity();
        return !name.isBlank() && name.length() <= 128
                && !category.isBlank() && category.length() <= 64
                && !unit.isBlank() && unit.length() <= 32
                && quantity != null && quantity.signum() != 0
                && quantity.stripTrailingZeros().scale() <= 3 && (long) quantity.precision() - quantity.scale() <= 15;
    }

    private String catalogDepartment(Actor actor, String requested) {
        if ("buyer".equals(actor.role())) {
            throw deny("当前账号无权查看该岗位的物料目录");
        }
        String department = "employee".equals(actor.role()) ? actor.department() : requested;
        if (department == null || department.isBlank() || !departments().contains(department)) {
            throw deny("当前账号无权查看该岗位的物料目录");
        }
        return department;
    }

    private List<String> departments() {
        return jdbc.query("SELECT station_name FROM pur_catalog_item GROUP BY station_name ORDER BY MIN(id)",
                (rs, rowNum) -> rs.getString(1));
    }

    private Actor actor() {
        LoginUser user = SecurityUtils.getLoginUser();
        List<String> roles = user.getRoles() == null ? List.of() : user.getRoles();
        String station = null;
        if (user.getStationId() != null) {
            List<String> names = jdbc.query(
                    "SELECT station_name FROM sys_station WHERE id = ? AND deleted = 0 AND status = 1",
                    (rs, rowNum) -> rs.getString(1), user.getStationId());
            station = names.isEmpty() ? null : names.get(0);
        }
        String role;
        String department = null;
        if (roles.contains("ADMIN")) {
            role = "admin";
        } else if (station != null && !station.isBlank() && roles.contains("KITCHEN")) {
            role = "employee";
            department = station;
        } else if (roles.contains("BUYER")) {
            role = "buyer";
        } else {
            throw new com.hotel.common.exception.BizException(403, "未分配厨房岗位");
        }
        String name = user.getRealName() == null || user.getRealName().isBlank() ? user.getUsername() : user.getRealName();
        return new Actor(user.getUserId(), user.getUsername(), name, role, department);
    }

    private void bump() {
        events.publishEvent(new KitchenEvents.Changed());
        jdbc.update("""
                INSERT INTO pur_kitchen_clock (id, updated_at) VALUES (1, NOW(3))
                ON DUPLICATE KEY UPDATE updated_at = NOW(3)
                """);
    }

    private String updatedAt() {
        List<Timestamp> rows = jdbc.query("SELECT updated_at FROM pur_kitchen_clock WHERE id = 1",
                (rs, rowNum) -> rs.getTimestamp(1));
        if (rows.isEmpty() || rows.get(0) == null) {
            return LocalDateTime.now(ZONE).format(CLOCK);
        }
        return rows.get(0).toInstant().atZone(ZONE).format(CLOCK);
    }

    private KitchenRequisition mapEntry(ResultSet rs) throws SQLException {
        KitchenRequisition item = new KitchenRequisition();
        item.setId(rs.getString("id"));
        item.setDate(rs.getDate("biz_date").toLocalDate().toString());
        item.setDepartment(rs.getString("station_name"));
        int number = rs.getInt("item_number");
        item.setItemNumber(rs.wasNull() ? null : number);
        int sourceRow = rs.getInt("source_row");
        item.setSourceRow(rs.wasNull() ? null : sourceRow);
        item.setCategory(rs.getString("category_name"));
        item.setItemName(rs.getString("item_name"));
        item.setQuantity(plain(rs.getBigDecimal("quantity")));
        item.setUnit(rs.getString("unit"));
        item.setNote(rs.getString("note"));
        item.setPerson(rs.getString("person_name"));
        long accountId = rs.getLong("account_id");
        item.setAccountId(rs.wasNull() ? "" : Long.toString(accountId));
        item.setStatus(rs.getString("status"));
        Timestamp submitted = rs.getTimestamp("submitted_at");
        item.setSubmittedAt(submitted == null ? null : submitted.toInstant().atZone(ZONE).format(STAMP));
        item.setHistory(readHistory(rs.getString("history_json")));
        item.setSource(rs.getString("source_name"));
        item.setRecvUnit(rs.getString("recv_unit"));
        item.setRecvQty(plain(rs.getBigDecimal("recv_qty")));
        item.setUnitPrice(plain(rs.getBigDecimal("unit_price")));
        item.setAmount(plain(rs.getBigDecimal("amount")));
        Timestamp received = rs.getTimestamp("received_at");
        item.setReceivedAt(received == null ? null : received.toInstant().atZone(ZONE).format(STAMP));
        item.setEmergency(rs.getInt("emergency") == 1);
        item.setEmergencyFlowId(rs.getString("emergency_flow_id"));
        return item;
    }

    private KitchenLoss mapLoss(ResultSet rs) throws SQLException {
        KitchenLoss loss = new KitchenLoss();
        loss.setId(rs.getString("id"));
        loss.setRecordType(rs.getString("record_type"));
        loss.setDemo(rs.getBoolean("demo"));
        loss.setItemName(rs.getString("item_name"));
        loss.setDepartment(rs.getString("station_name"));
        loss.setPerson(rs.getString("person_name"));
        long accountId = rs.getLong("account_id");
        loss.setAccountId(rs.wasNull() ? "" : Long.toString(accountId));
        loss.setQuantity(plain(rs.getBigDecimal("quantity")));
        loss.setUnit(rs.getString("unit"));
        loss.setReason(rs.getString("reason"));
        Timestamp created = rs.getTimestamp("created_at");
        loss.setCreatedAt(created == null ? null : created.toInstant().atZone(ZONE).format(STAMP));
        return loss;
    }

    private CatalogItem mapCatalog(ResultSet rs) throws SQLException {
        CatalogItem item = new CatalogItem();
        int number = rs.getInt("item_number");
        item.setItemNumber(rs.wasNull() ? null : number);
        item.setCategory(rs.getString("category_name"));
        item.setItemName(rs.getString("item_name"));
        item.setUnit(rs.getString("unit"));
        item.setSourceRow(rs.getInt("source_row"));
        return item;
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

    private String writeHistory(List<HistoryAction> history) {
        try {
            return objectMapper.writeValueAsString(history);
        } catch (Exception exception) {
            throw bad("申报记录没有保存成功");
        }
    }

    private HistoryAction action(String name, String actor, String at, String reason) {
        HistoryAction action = new HistoryAction();
        action.setAction(name);
        action.setActor(actor);
        action.setAt(at);
        action.setReason(reason);
        return action;
    }

    private LocalDate parseDate(String date) {
        if (date == null || !date.matches("\\d{4}-\\d{2}-\\d{2}")) {
            throw bad("申报日期无效");
        }
        try {
            return LocalDate.parse(date);
        } catch (DateTimeParseException exception) {
            throw bad("申报日期无效");
        }
    }

    private static BigDecimal plain(BigDecimal value) {
        if (value == null) {
            return null;
        }
        BigDecimal stripped = value.stripTrailingZeros();
        return stripped.scale() < 0 ? stripped.setScale(0) : stripped;
    }

    private static String text(String value) {
        return value == null ? "" : value.trim();
    }

    private static String nowText() {
        return LocalDateTime.now(ZONE).format(STAMP);
    }

    private static BizException bad(String message) {
        return new BizException(HttpStatus.BAD_REQUEST, message);
    }

    private static BizException deny(String message) {
        return new BizException(HttpStatus.FORBIDDEN, message);
    }

    private record Actor(Long id, String username, String name, String role, String department) {
    }
}
