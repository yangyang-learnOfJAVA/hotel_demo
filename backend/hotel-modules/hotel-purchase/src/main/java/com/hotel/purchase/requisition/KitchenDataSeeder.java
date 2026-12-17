package com.hotel.purchase.requisition;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import org.springframework.core.io.ClassPathResource;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 把出品部申购目录、历史申报和当日样例写入现有库。已有数据不覆盖。
 */
@Slf4j
@Component
@Order(20)
@RequiredArgsConstructor
public class KitchenDataSeeder implements ApplicationRunner {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final String PASSWORD = "$2b$10$RNI0LiUxm8.aMvQKERAKueWf.7CnxzRASlSCyJS82Dxn0/npSk5sm";
    private static final List<StaffSeed> STAFF = List.of(
            new StaffSeed("staff1", "HOT", "13800001001"),
            new StaffSeed("staff2", "STAFF", "13800001002"),
            new StaffSeed("staff3", "COLD", "13800001003"),
            new StaffSeed("staff4", "STEAM", "13800001004"),
            new StaffSeed("staff5", "TASTE", "13800001005"),
            new StaffSeed("staff6", "PASTRY", "13800001006"),
            new StaffSeed("staff7", "TAKEOUT", "13800001007"),
            new StaffSeed("staff8", "WEST", "13800001008")
    );
    private static final List<Sample> SAMPLES = List.of(
            new Sample("热厨", "大鲈鱼", "水产", new BigDecimal("5"), "斤", "挑新鲜的", "pending", null),
            new Sample("热厨", "10头鲍鱼", "水产", new BigDecimal("12"), "个", "个头均匀", "pending", null),
            new Sample("西厨房", "三文鱼", "水产", new BigDecimal("2"), "斤", "刺身级", "pending", null),
            new Sample("员工餐", "小青菜", "蔬菜", new BigDecimal("8"), "斤", "", "pending", null),
            new Sample("点心", "白芦笋", "蔬菜", new BigDecimal("3"), "斤", "不要粗老", "approved", null),
            new Sample("冷菜", "牡丹大虾球", "冷冻", new BigDecimal("4"), "袋", "中号", "approved", null),
            new Sample("西厨房", "三文鱼", "水产", new BigDecimal("1"), "斤", "", "returned", "请补充具体品名或等级后重新提交。"),
            new Sample("蒸箱", "鲈鱼", "水产", new BigDecimal("6"), "条", "中号", "approved", null),
            new Sample("试菜", "浆牛柳", "肉类", new BigDecimal("2"), "斤", "试菜用", "pending", null),
            new Sample("外卖（度假小厨）", "西兰花", "蔬菜", new BigDecimal("5"), "斤", "", "approved", null),
            new Sample("冷菜", "大白菜", "蔬菜", new BigDecimal("6"), "斤", "冷菜拼盘", "pending", null),
            new Sample("员工餐", "鸡蛋", "禽类", new BigDecimal("3"), "框", "", "approved", null)
    );

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate transactionTemplate;

    @Override
    public void run(ApplicationArguments args) {
        ensureSchema();
        jdbc.update("UPDATE sys_station SET station_name = '外卖（度假小厨）' WHERE station_code = 'TAKEOUT' AND deleted = 0");
        ensureRole();
        ensureBuyer();
        STAFF.forEach(this::ensureStaff);
        jdbc.update("UPDATE sys_user SET real_name='王采购' WHERE username='buyer' AND real_name='王采购（演示）'");
        jdbc.update("""
                UPDATE sys_user u JOIN sys_station s ON u.station_id=s.id
                JOIN sys_user_role ur ON ur.user_id=u.id JOIN sys_role r ON r.id=ur.role_id
                SET u.real_name=CONCAT(s.station_name,'部门主管')
                WHERE r.role_code='KITCHEN' AND u.deleted=0 AND s.deleted=0 AND r.deleted=0
                  AND u.real_name<>CONCAT(s.station_name,'部门主管')
                """);
        for (String table : List.of("pur_req_entry", "pur_food_loss")) {
            jdbc.update("UPDATE " + table + " SET person_name=CONCAT(station_name,'部门主管') WHERE person_name LIKE '%员工（演示）'");
        }
        try {
            importCatalogIfEmpty();
            importPreciousIfEmpty();
            importHistoryIfEmpty();
            importSamplesIfEmpty();
            importLossesIfEmpty();
            jdbc.update("""
                    INSERT INTO pur_kitchen_clock (id, updated_at) VALUES (1, NOW(3))
                    ON DUPLICATE KEY UPDATE id = id
                    """);
        } catch (Exception exception) {
            log.error("厨房申报基础数据导入失败", exception);
        }
    }

    private void ensureSchema() {
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS pur_kitchen_clock (
                  id TINYINT NOT NULL,
                  updated_at DATETIME(3) NOT NULL,
                  PRIMARY KEY (id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS pur_catalog_item (
                  id BIGINT NOT NULL AUTO_INCREMENT,
                  station_name VARCHAR(64) NOT NULL,
                  sheet_name VARCHAR(64) NOT NULL,
                  item_number INT NULL,
                  category_name VARCHAR(64) NOT NULL DEFAULT '',
                  item_name VARCHAR(128) NOT NULL,
                  unit VARCHAR(32) NOT NULL DEFAULT '',
                  source_row INT NOT NULL,
                  PRIMARY KEY (id),
                  UNIQUE KEY uk_pur_catalog (station_name, source_row),
                  KEY idx_pur_catalog_name (station_name, item_name)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS pur_req_entry (
                  id VARCHAR(128) NOT NULL,
                  biz_date DATE NOT NULL,
                  station_name VARCHAR(64) NOT NULL,
                  item_number INT NULL,
                  source_row INT NULL,
                  category_name VARCHAR(64) NOT NULL DEFAULT '',
                  supplier_name VARCHAR(128) NOT NULL DEFAULT '',
                  item_name VARCHAR(128) NOT NULL,
                  quantity DECIMAL(18,3) NOT NULL,
                  unit VARCHAR(32) NOT NULL,
                  note VARCHAR(500) NOT NULL DEFAULT '',
                  person_name VARCHAR(64) NOT NULL,
                  account_id BIGINT NULL,
                  status VARCHAR(24) NOT NULL,
                  submitted_at DATETIME NOT NULL,
                  history_json LONGTEXT NOT NULL,
                  source_name VARCHAR(128) NULL,
                  emergency TINYINT NOT NULL DEFAULT 0,
                  emergency_flow_id VARCHAR(64) NULL,
                  deleted TINYINT NOT NULL DEFAULT 0,
                  PRIMARY KEY (id),
                  KEY idx_pur_entry_date (biz_date, station_name, status),
                  KEY idx_pur_entry_account (account_id),
                  KEY idx_pur_entry_flow (emergency_flow_id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("ALTER TABLE pur_req_entry MODIFY COLUMN status VARCHAR(24) NOT NULL");
        ensureColumn("pur_req_entry", "emergency",
                "TINYINT NOT NULL DEFAULT 0 COMMENT '是否截止后紧急加采'");
        ensureColumn("pur_req_entry", "emergency_flow_id",
                "VARCHAR(64) DEFAULT NULL COMMENT '当前紧急审批流程'");
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS pur_collection_config (
                  id TINYINT NOT NULL,
                  cutoff_time TIME NOT NULL DEFAULT '16:00:00',
                  updated_by VARCHAR(64) NULL,
                  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                  PRIMARY KEY (id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.update("""
                INSERT IGNORE INTO pur_collection_config (id, cutoff_time, updated_by)
                VALUES (1, '16:00:00', '系统初始化')
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS pur_emergency_flow (
                  id VARCHAR(64) NOT NULL,
                  biz_date DATE NOT NULL,
                  station_name VARCHAR(64) NOT NULL,
                  applicant_account_id BIGINT NULL,
                  applicant_name VARCHAR(64) NOT NULL,
                  reason VARCHAR(500) NOT NULL,
                  status VARCHAR(16) NOT NULL DEFAULT 'pending',
                  current_step INT NOT NULL DEFAULT 1,
                  total_steps INT NOT NULL,
                  created_at DATETIME NOT NULL,
                  finished_at DATETIME NULL,
                  items_json LONGTEXT NULL,
                  PRIMARY KEY (id),
                  KEY idx_pur_emg_status (status, current_step),
                  KEY idx_pur_emg_account (applicant_account_id),
                  KEY idx_pur_emg_date (biz_date, station_name)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        ensureColumn("pur_emergency_flow", "items_json", "LONGTEXT NULL COMMENT '提交时的食材行快照'");
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS pur_emergency_step (
                  id BIGINT NOT NULL AUTO_INCREMENT,
                  flow_id VARCHAR(64) NOT NULL,
                  step_no INT NOT NULL,
                  node_name VARCHAR(64) NOT NULL,
                  approver_role VARCHAR(16) NOT NULL,
                  status VARCHAR(16) NOT NULL DEFAULT 'pending',
                  approver_name VARCHAR(64) NULL,
                  comment VARCHAR(500) NULL,
                  acted_at DATETIME NULL,
                  PRIMARY KEY (id),
                  UNIQUE KEY uk_pur_emg_step (flow_id, step_no),
                  KEY idx_pur_emg_step_role (approver_role, status)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS pur_emergency_cc (
                  id BIGINT NOT NULL AUTO_INCREMENT,
                  flow_id VARCHAR(64) NOT NULL,
                  recipient_id BIGINT NOT NULL,
                  recipient_name VARCHAR(64) NOT NULL,
                  recipient_role VARCHAR(16) NOT NULL DEFAULT 'WAREHOUSE',
                  created_at DATETIME NOT NULL,
                  read_at DATETIME NULL,
                  PRIMARY KEY (id),
                  UNIQUE KEY uk_pur_emg_cc (flow_id, recipient_id),
                  KEY idx_pur_emg_cc_recipient (recipient_id, read_at)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS pur_precious_name (
                  item_name VARCHAR(128) NOT NULL,
                  sort_no INT NOT NULL DEFAULT 0,
                  PRIMARY KEY (item_name)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS pur_food_loss (
                  id VARCHAR(64) NOT NULL,
                  item_name VARCHAR(128) NOT NULL,
                  station_name VARCHAR(64) NOT NULL,
                  person_name VARCHAR(64) NOT NULL,
                  account_id BIGINT NULL,
                  quantity DECIMAL(18,3) NOT NULL,
                  unit VARCHAR(32) NOT NULL,
                  reason VARCHAR(500) NOT NULL,
                  created_at DATETIME NOT NULL,
                  PRIMARY KEY (id),
                  KEY idx_pur_loss_station (station_name)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
    }

    private void ensureColumn(String table, String column, String definition) {
        Integer count = jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.COLUMNS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? AND COLUMN_NAME = ?
                """, Integer.class, table, column);
        if (count == null || count == 0) {
            jdbc.execute("ALTER TABLE " + table + " ADD COLUMN " + column + " " + definition);
        }
    }

    private void ensureRole() {
        jdbc.update("""
                INSERT INTO sys_role (role_code, role_name, sort_no, remark, status, deleted)
                SELECT 'KITCHEN', '厨房员工', 5, '本岗位食材申报、退回修改与报损', 1, 0
                WHERE NOT EXISTS (SELECT 1 FROM sys_role WHERE role_code = 'KITCHEN')
                """);
        jdbc.update("""
                INSERT INTO sys_role (role_code, role_name, sort_no, remark, status, deleted)
                SELECT 'BUYER', '采购', 4, '已通过的厨房申报、导出与追溯', 1, 0
                WHERE NOT EXISTS (SELECT 1 FROM sys_role WHERE role_code = 'BUYER' AND deleted = 0)
                """);
    }

    private void ensureBuyer() {
        Long id = userId("buyer");
        if (id == null) {
            jdbc.update("""
                            INSERT INTO sys_user (username, password, real_name, mobile, status, remark, deleted)
                            VALUES ('buyer', ?, '王采购', '13800001009', 1, '厨房申报采购端', 0)
                            """,
                    PASSWORD);
            id = userId("buyer");
            ensureRole(id, "BUYER");
        }
    }

    private void ensureStaff(StaffSeed seed) {
        List<Map<String, Object>> stations = jdbc.queryForList(
                "SELECT id, station_name FROM sys_station WHERE station_code = ? AND deleted = 0", seed.stationCode());
        if (stations.isEmpty()) {
            log.warn("出品岗位 {} 不存在，跳过 {}", seed.stationCode(), seed.username());
            return;
        }
        long stationId = ((Number) stations.get(0).get("id")).longValue();
        String stationName = String.valueOf(stations.get(0).get("station_name"));
        Long id = userId(seed.username());
        if (id == null) {
            jdbc.update("""
                            INSERT INTO sys_user (username, password, real_name, mobile, station_id, status, remark, deleted)
                            VALUES (?, ?, ?, ?, ?, 1, '厨房申报', 0)
                            """,
                    seed.username(), PASSWORD, stationName + "部门主管", seed.mobile(), stationId);
            id = userId(seed.username());
            ensureRole(id, "KITCHEN");
        }
    }

    private void ensureRole(long userId, String roleCode) {
        Integer linked = jdbc.queryForObject("""
                SELECT COUNT(*) FROM sys_user_role ur
                JOIN sys_role r ON r.id = ur.role_id
                WHERE ur.user_id = ? AND r.role_code = ? AND r.deleted = 0
                """, Integer.class, userId, roleCode);
        if (linked != null && linked > 0) {
            return;
        }
        jdbc.update("""
                INSERT INTO sys_user_role (user_id, role_id)
                SELECT ?, id FROM sys_role WHERE role_code = ? AND deleted = 0
                """, userId, roleCode);
    }

    private Long userId(String username) {
        List<Long> ids = jdbc.query("SELECT id FROM sys_user WHERE username = ? AND deleted = 0",
                (rs, rowNum) -> rs.getLong(1), username);
        return ids.isEmpty() ? null : ids.get(0);
    }

    private void importCatalogIfEmpty() throws Exception {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM pur_catalog_item", Integer.class);
        if (count != null && count > 0) {
            return;
        }
        JsonNode departments = readSeed("requisition-catalog.json").path("departments");
        List<CatalogRow> rows = new ArrayList<>();
        for (JsonNode department : departments) {
            String name = department.path("name").asText();
            String sheet = department.path("sheetName").asText();
            for (JsonNode item : department.path("items")) {
                rows.add(new CatalogRow(name, sheet, intOrNull(item.get("itemNumber")),
                        item.path("category").asText(""), item.path("itemName").asText(""),
                        item.path("unit").asText(""), item.path("sourceRow").asInt()));
            }
        }
        try {
            transactionTemplate.executeWithoutResult(status -> insertCatalog(rows));
        } catch (RuntimeException exception) {
            jdbc.update("DELETE FROM pur_catalog_item");
            throw exception;
        }
        log.info("厨房申购物料目录已导入 {} 条", rows.size());
    }

    private void insertCatalog(List<CatalogRow> rows) {
        int batch = 400;
        for (int from = 0; from < rows.size(); from += batch) {
            List<CatalogRow> chunk = rows.subList(from, Math.min(from + batch, rows.size()));
            jdbc.batchUpdate("""
                    INSERT INTO pur_catalog_item
                    (station_name, sheet_name, item_number, category_name, item_name, unit, source_row)
                    VALUES (?,?,?,?,?,?,?)
                    """, new BatchPreparedStatementSetter() {
                @Override
                public void setValues(PreparedStatement ps, int index) throws SQLException {
                    CatalogRow row = chunk.get(index);
                    ps.setString(1, row.station());
                    ps.setString(2, row.sheet());
                    if (row.itemNumber() == null) {
                        ps.setNull(3, Types.INTEGER);
                    } else {
                        ps.setInt(3, row.itemNumber());
                    }
                    ps.setString(4, row.category());
                    ps.setString(5, row.itemName());
                    ps.setString(6, row.unit());
                    ps.setInt(7, row.sourceRow());
                }

                @Override
                public int getBatchSize() {
                    return chunk.size();
                }
            });
        }
    }

    private void importPreciousIfEmpty() {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM pur_precious_name", Integer.class);
        if (count != null && count > 0) {
            return;
        }
        Set<String> names = new LinkedHashSet<>(jdbc.query("SELECT DISTINCT item_name FROM pur_catalog_item",
                (rs, rowNum) -> rs.getString(1)));
        List<String> precious = new ArrayList<>();
        precious.add("10头鲍鱼");
        if (names.contains("4头鲍鱼")) {
            precious.add("4头鲍鱼");
        }
        precious.add("三文鱼");
        int sort = 1;
        for (String name : precious) {
            jdbc.update("INSERT INTO pur_precious_name (item_name, sort_no) VALUES (?, ?)", name, sort++);
        }
    }

    private void importHistoryIfEmpty() throws Exception {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM pur_req_entry WHERE id LIKE 'historic-%'", Integer.class);
        if (count != null && count > 0) {
            return;
        }
        if (!new ClassPathResource("kitchen/requisition-history.json").exists()
                || !new ClassPathResource("kitchen/historic-references.json").exists()) {
            return;
        }
        JsonNode records = readSeed("requisition-history.json").path("records");
        Map<String, MaterialHit> materials = materialIndex();
        Map<String, Long> accounts = accountsByDepartment();
        JsonNode references = readSeed("historic-references.json");
        List<HistoryRow> rows = new ArrayList<>();
        int index = 0;
        for (JsonNode record : records) {
            String department = record.path("department").asText();
            String itemName = record.path("itemName").asText();
            String category = record.path("category").asText("");
            MaterialHit material = materials.get(department + "\0" + itemName + "\0" + category);
            String date = record.path("date").asText();
            int sourceRow = record.path("sourceRow").asInt();
            String id = "historic-" + date + "-" + department + "-" + sourceRow + "-" + index;
            // Some historical sheet categories differ from the catalog. Use only verified legacy IDs.
            JsonNode ref = references.path(id);
            if (material == null && itemName.equals(ref.path("itemName").asText())
                    && department.equals(ref.path("department").asText()) && ref.has("itemNumber")) {
                int number = ref.path("itemNumber").asInt();
                int row = ref.path("sourceRow").asInt();
                Integer matched = jdbc.queryForObject("""
                        SELECT COUNT(*) FROM pur_catalog_item WHERE station_name=? AND item_name=?
                        AND item_number=? AND source_row=?
                        """, Integer.class, department, itemName, number, row);
                if (Integer.valueOf(1).equals(matched)) {
                    material = new MaterialHit(number, row, record.path("unit").asText(), category);
                }
            }
            String submitted = date + "T12:00:00";
            String history = historyJson("历史申报导入", "数据导入", submitted, null);
            rows.add(new HistoryRow(id, date, department,
                    material == null ? null : material.itemNumber(),
                    material == null ? null : material.sourceRow(),
                    category, record.path("supplier").asText(""), itemName,
                    record.path("quantity").decimalValue(), record.path("unit").asText(""),
                    record.path("note").asText(""), department + "员工（历史导入）",
                    accounts.get(department), "approved", submitted, history, record.path("sourceSheet").asText("")));
            index++;
        }
        try {
            transactionTemplate.executeWithoutResult(status -> insertHistory(rows));
        } catch (RuntimeException exception) {
            jdbc.update("DELETE FROM pur_req_entry WHERE id LIKE 'historic-%'");
            throw exception;
        }
        log.info("历史厨房申报已导入 {} 条", rows.size());
    }

    private void insertHistory(List<HistoryRow> rows) {
        int batch = 200;
        for (int from = 0; from < rows.size(); from += batch) {
            List<HistoryRow> chunk = rows.subList(from, Math.min(from + batch, rows.size()));
            jdbc.batchUpdate("""
                    INSERT INTO pur_req_entry
                    (id, biz_date, station_name, item_number, source_row, category_name, supplier_name, item_name,
                     quantity, unit, note, person_name, account_id, status, submitted_at, history_json, source_name, deleted)
                    VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,0)
                    """, new BatchPreparedStatementSetter() {
                @Override
                public void setValues(PreparedStatement ps, int index) throws SQLException {
                    HistoryRow row = chunk.get(index);
                    ps.setString(1, row.id());
                    ps.setString(2, row.date());
                    ps.setString(3, row.department());
                    setInt(ps, 4, row.itemNumber());
                    setInt(ps, 5, row.sourceRow());
                    ps.setString(6, row.category());
                    ps.setString(7, row.supplier());
                    ps.setString(8, row.itemName());
                    ps.setBigDecimal(9, row.quantity());
                    ps.setString(10, row.unit());
                    ps.setString(11, row.note());
                    ps.setString(12, row.person());
                    if (row.accountId() == null) {
                        ps.setNull(13, Types.BIGINT);
                    } else {
                        ps.setLong(13, row.accountId());
                    }
                    ps.setString(14, row.status());
                    ps.setTimestamp(15, Timestamp.valueOf(LocalDateTime.parse(row.submittedAt())));
                    ps.setString(16, row.history());
                    ps.setString(17, row.source());
                }

                @Override
                public int getBatchSize() {
                    return chunk.size();
                }
            });
        }
    }

    private void importSamplesIfEmpty() throws Exception {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM pur_req_entry WHERE id = 'demo-1'", Integer.class);
        if (count != null && count > 0) {
            return;
        }
        Map<String, MaterialHit> materials = materialIndex();
        Map<String, Long> accounts = accountsByDepartment();
        Map<String, String> names = namesByDepartment();
        String reviewer = reviewerName();
        LocalDate today = LocalDate.now(ZONE);
        int index = 1;
        for (Sample sample : SAMPLES) {
            MaterialHit material = materials.get(sample.department() + "\0" + sample.itemName() + "\0" + sample.category());
            if (material == null || !sample.unit().equals(material.unit())) {
                throw new IllegalStateException("样例和物料目录不一致：" + sample.department() + "/" + sample.itemName());
            }
            LocalDateTime submitted = LocalDateTime.now(ZONE).minusMinutes(5L * index);
            String at = submitted.withNano(0).toString();
            String actor = "pending".equals(sample.status()) ? sample.department() + "员工" : reviewer;
            String action = "approved".equals(sample.status()) ? "已通过" : "returned".equals(sample.status()) ? "退回修改" : "提交申报";
            jdbc.update("""
                            INSERT INTO pur_req_entry
                            (id, biz_date, station_name, item_number, source_row, category_name, supplier_name, item_name,
                             quantity, unit, note, person_name, account_id, status, submitted_at, history_json, deleted)
                            VALUES (?,?,?,?,?,?, '', ?,?,?,?,?,?,?,?,?,0)
                            """,
                    "demo-" + index, today, sample.department(), material.itemNumber(), material.sourceRow(),
                    material.category(), sample.itemName(), sample.quantity(), sample.unit(), sample.note(),
                    names.getOrDefault(sample.department(), sample.department() + "部门主管"),
                    accounts.get(sample.department()), sample.status(), Timestamp.valueOf(submitted.withNano(0)),
                    historyJson(action, actor, at, sample.reason()));
            index++;
        }
        log.info("当日厨房申报样例已写入 {} 条", SAMPLES.size());
    }

    private void importLossesIfEmpty() {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM pur_food_loss WHERE id = 'loss-1'", Integer.class);
        if (count != null && count > 0) {
            return;
        }
        Map<String, Long> accounts = accountsByDepartment();
        Map<String, String> names = namesByDepartment();
        Timestamp now = Timestamp.valueOf(LocalDateTime.now(ZONE).withNano(0));
        jdbc.update("""
                        INSERT INTO pur_food_loss
                        (id, item_name, station_name, person_name, account_id, quantity, unit, reason, created_at)
                        VALUES ('loss-1', '10头鲍鱼', '热厨', ?, ?, 1, '个', '加工整理时发现受损', ?)
                        """,
                names.getOrDefault("热厨", "热厨部门主管"), accounts.get("热厨"), now);
        jdbc.update("""
                        INSERT INTO pur_food_loss
                        (id, item_name, station_name, person_name, account_id, quantity, unit, reason, created_at)
                        VALUES ('loss-2', '三文鱼', '西厨房', ?, ?, 0.2, 'kg', '修整时产生损耗', ?)
                        """,
                names.getOrDefault("西厨房", "西厨房部门主管"), accounts.get("西厨房"), now);
    }

    private Map<String, MaterialHit> materialIndex() {
        Map<String, MaterialHit> materials = new HashMap<>();
        jdbc.query("SELECT station_name, item_name, category_name, item_number, source_row, unit FROM pur_catalog_item ORDER BY id", rs -> {
            String key = rs.getString(1) + "\0" + rs.getString(2) + "\0" + rs.getString(3);
            if (materials.containsKey(key)) {
                return;
            }
            int number = rs.getInt(4);
            materials.put(key, new MaterialHit(rs.wasNull() ? null : number, rs.getInt(5), rs.getString(6), rs.getString(3)));
        });
        return materials;
    }

    private Map<String, Long> accountsByDepartment() {
        Map<String, Long> accounts = new HashMap<>();
        jdbc.query("""
                SELECT s.station_name, u.id FROM sys_user u
                JOIN sys_station s ON s.id = u.station_id
                WHERE u.deleted = 0 AND u.username LIKE 'staff%'
                """, rs -> {
            accounts.putIfAbsent(rs.getString(1), rs.getLong(2));
        });
        return accounts;
    }

    private Map<String, String> namesByDepartment() {
        Map<String, String> names = new HashMap<>();
        jdbc.query("""
                SELECT s.station_name, u.real_name FROM sys_user u
                JOIN sys_station s ON s.id = u.station_id
                WHERE u.deleted = 0 AND u.username LIKE 'staff%'
                """, rs -> {
            names.putIfAbsent(rs.getString(1), rs.getString(2));
        });
        return names;
    }

    private String reviewerName() {
        List<String> names = jdbc.query("SELECT real_name FROM sys_user WHERE username = 'admin' AND deleted = 0",
                (rs, rowNum) -> rs.getString(1));
        return names.isEmpty() || names.get(0) == null || names.get(0).isBlank() ? "系统管理员" : names.get(0);
    }

    private String historyJson(String action, String actor, String at, String reason) throws Exception {
        Map<String, String> entry = new HashMap<>();
        entry.put("action", action);
        entry.put("actor", actor);
        entry.put("at", at);
        if (reason != null && !reason.isBlank()) {
            entry.put("reason", reason);
        }
        return objectMapper.writeValueAsString(List.of(entry));
    }

    private JsonNode readSeed(String name) throws java.io.IOException {
        try (var stream = new ClassPathResource("kitchen/" + name).getInputStream()) {
            return objectMapper.readTree(stream);
        }
    }

    private static Integer intOrNull(JsonNode node) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return null;
        }
        return node.asInt();
    }

    private static void setInt(PreparedStatement ps, int index, Integer value) throws SQLException {
        if (value == null) {
            ps.setNull(index, Types.INTEGER);
        } else {
            ps.setInt(index, value);
        }
    }

    private record StaffSeed(String username, String stationCode, String mobile) {
    }

    private record Sample(String department, String itemName, String category, BigDecimal quantity, String unit,
                          String note, String status, String reason) {
    }

    private record CatalogRow(String station, String sheet, Integer itemNumber, String category, String itemName,
                              String unit, int sourceRow) {
    }

    private record MaterialHit(Integer itemNumber, int sourceRow, String unit, String category) {
    }

    private record HistoryRow(String id, String date, String department, Integer itemNumber, Integer sourceRow,
                              String category, String supplier, String itemName, BigDecimal quantity, String unit,
                              String note, String person, Long accountId, String status, String submittedAt,
                              String history, String source) {
    }
}
