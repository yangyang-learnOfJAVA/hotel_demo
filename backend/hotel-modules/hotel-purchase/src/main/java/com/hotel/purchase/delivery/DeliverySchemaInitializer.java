package com.hotel.purchase.delivery;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 送货单为已有库补字段；新库的全量 DDL 也包含相同结构。
 */
@Slf4j
@Component
@Order(30)
@RequiredArgsConstructor
public class DeliverySchemaInitializer implements ApplicationRunner {

    private final JdbcTemplate jdbc;

    @Override
    public void run(ApplicationArguments args) {
        ensureDeliveryColumns();
        ensureLineColumns();
        ensureReceiptColumns();
        ensureMatchTable();
        clearObsoleteMockRecognitionNotes();
        ensureIndex("pur_delivery", "idx_pur_del_status", "(status, create_time)");
        ensureIndex("pur_delivery", "idx_pur_del_hash", "(file_hash)");
        ensureIndex("pur_delivery_line", "idx_pur_dl_entry", "(matched_entry_id)");
        ensureIndex("pur_delivery_line", "idx_pur_dl_type", "(match_type)");
        log.info("送货单表结构检查完成");
    }

    private void clearObsoleteMockRecognitionNotes() {
        int cleared = jdbc.update(
                "UPDATE pur_delivery SET recognition_note = NULL WHERE recognition_note = ?",
                DeliveryRecognitionNote.LEGACY_MOCK_NOTE);
        if (cleared > 0) {
            log.info("已清理旧版本未配置模型识别提示 {} 条", cleared);
        }
    }

    private void ensureMatchTable() {
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS pur_delivery_match (
                  id BIGINT NOT NULL AUTO_INCREMENT,
                  delivery_line_id BIGINT NOT NULL,
                  entry_id VARCHAR(128) NOT NULL,
                  received_qty DECIMAL(18,3) NOT NULL,
                  received_unit VARCHAR(32) NOT NULL,
                  amount DECIMAL(14,2) NULL,
                  create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                  PRIMARY KEY (id),
                  UNIQUE KEY uk_pur_dm_line_entry (delivery_line_id, entry_id),
                  KEY idx_pur_dm_entry (entry_id),
                  KEY idx_pur_dm_line (delivery_line_id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        // 兼容旧版单匹配字段：有历史数据时迁入多对多表，原字段暂保留不删除。
        jdbc.update("""
                INSERT IGNORE INTO pur_delivery_match
                (delivery_line_id, entry_id, received_qty, received_unit, amount)
                SELECT id, matched_entry_id, COALESCE(received_qty, 0), COALESCE(received_unit, unit), amount
                FROM pur_delivery_line
                WHERE deleted = 0 AND matched_entry_id IS NOT NULL AND received_qty IS NOT NULL
                """);
    }

    private void ensureDeliveryColumns() {
        jdbc.execute("ALTER TABLE pur_delivery MODIFY COLUMN status VARCHAR(16) NOT NULL DEFAULT 'DRAFT'");
        ensureColumn("pur_delivery", "raw_text", "LONGTEXT NULL COMMENT '识别原文'");
        ensureColumn("pur_delivery", "confidence", "DECIMAL(6,4) NULL COMMENT '识别置信度'");
        ensureColumn("pur_delivery", "recognition_note", "VARCHAR(500) NULL COMMENT '识别提示/人工补录原因'");
        ensureColumn("pur_delivery", "file_hash", "VARCHAR(64) NULL COMMENT '原文件 SHA-256，用于防重复导入'");
        ensureColumn("pur_delivery", "confirmed_by", "VARCHAR(64) NULL");
        ensureColumn("pur_delivery", "confirmed_at", "DATETIME NULL");
    }

    private void ensureLineColumns() {
        jdbc.execute("ALTER TABLE pur_delivery_line MODIFY COLUMN unit VARCHAR(32) NULL");
        ensureColumn("pur_delivery_line", "matched_entry_id",
                "VARCHAR(128) NULL COMMENT '匹配的厨房申报 pur_req_entry.id'");
        ensureColumn("pur_delivery_line", "match_type",
                "VARCHAR(16) NOT NULL DEFAULT 'UNMATCHED' COMMENT 'UNMATCHED/REQ/EXTRA'");
        ensureColumn("pur_delivery_line", "received_qty",
                "DECIMAL(18,3) NULL COMMENT '按申报单位折算后的本行实收数量'");
        ensureColumn("pur_delivery_line", "received_unit", "VARCHAR(32) NULL COMMENT '计收单位'");
    }

    private void ensureReceiptColumns() {
        ensureColumn("pur_req_entry", "recv_unit", "VARCHAR(32) NULL COMMENT '实收单位'");
        ensureColumn("pur_req_entry", "recv_qty", "DECIMAL(18,3) NULL COMMENT '累计实收数量'");
        ensureColumn("pur_req_entry", "unit_price", "DECIMAL(18,6) NULL COMMENT '实收单价'");
        ensureColumn("pur_req_entry", "amount", "DECIMAL(14,2) NULL COMMENT '累计实收金额'");
        ensureColumn("pur_req_entry", "received_at", "DATETIME NULL COMMENT '最近一次实收回填时间'");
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

    private void ensureIndex(String table, String index, String columns) {
        Integer count = jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.STATISTICS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? AND INDEX_NAME = ?
                """, Integer.class, table, index);
        if (count == null || count == 0) {
            jdbc.execute("ALTER TABLE " + table + " ADD INDEX " + index + " " + columns);
        }
    }
}
