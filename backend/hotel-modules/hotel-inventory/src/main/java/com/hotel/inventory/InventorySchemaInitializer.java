package com.hotel.inventory;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
@Order(5)
@RequiredArgsConstructor
public class InventorySchemaInitializer implements ApplicationRunner {
    private final JdbcTemplate jdbc;

    @Override
    public void run(ApplicationArguments args) {
        ensureColumn("inv_item", "kind_name", "VARCHAR(32) NULL COMMENT '自定义用品分类名称'");
        ensureColumn("inv_apply", "approval_status", "VARCHAR(16) NOT NULL DEFAULT 'APPROVED' COMMENT '本地审批状态'");
        ensureColumn("inv_apply", "approved_by", "VARCHAR(64) NULL");
        ensureColumn("inv_apply", "approved_at", "DATETIME NULL");
        ensureColumn("inv_apply", "review_remark", "VARCHAR(255) NULL");
        jdbc.execute("ALTER TABLE inv_item MODIFY COLUMN kind VARCHAR(32) NOT NULL DEFAULT 'KITCHEN'");
        jdbc.execute("UPDATE inv_apply SET approval_status='APPROVED' WHERE status='DONE' AND approval_status<>'APPROVED'");
    }

    private void ensureColumn(String table, String column, String definition) {
        Integer count = jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.COLUMNS
                WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME=? AND COLUMN_NAME=?
                """, Integer.class, table, column);
        if (count == null || count == 0) jdbc.execute("ALTER TABLE " + table + " ADD COLUMN " + column + " " + definition);
    }
}
