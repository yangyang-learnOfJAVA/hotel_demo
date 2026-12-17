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
        createLedgerTable();
        createApprovalTables();
        createInboundTables();
    }

    private void ensureColumn(String table, String column, String definition) {
        Integer count = jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.COLUMNS
                WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME=? AND COLUMN_NAME=?
                """, Integer.class, table, column);
        if (count == null || count == 0) jdbc.execute("ALTER TABLE " + table + " ADD COLUMN " + column + " " + definition);
    }

    private void createLedgerTable() {
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS inv_stock_ledger (
                  id BIGINT NOT NULL AUTO_INCREMENT,
                  item_id BIGINT NOT NULL,
                  period VARCHAR(7) NOT NULL,
                  source_key VARCHAR(128) NOT NULL,
                  source_sheet VARCHAR(64) NOT NULL,
                  source_row INT NOT NULL,
                  serial_no VARCHAR(32) NULL,
                  item_name VARCHAR(128) NOT NULL,
                  category_name VARCHAR(64) NULL,
                  inbound_date VARCHAR(64) NULL,
                  location VARCHAR(128) NULL,
                  supplier VARCHAR(255) NULL,
                  unit VARCHAR(32) NULL,
                  opening_qty DECIMAL(18,3) NOT NULL DEFAULT 0,
                  opening_price DECIMAL(18,6) NOT NULL DEFAULT 0,
                  opening_amount DECIMAL(18,6) NOT NULL DEFAULT 0,
                  purchase_qty DECIMAL(18,3) NOT NULL DEFAULT 0,
                  purchase_price DECIMAL(18,6) NOT NULL DEFAULT 0,
                  purchase_amount DECIMAL(18,6) NOT NULL DEFAULT 0,
                  issue_qty DECIMAL(18,3) NOT NULL DEFAULT 0,
                  issue_price DECIMAL(18,6) NOT NULL DEFAULT 0,
                  issue_amount DECIMAL(18,6) NOT NULL DEFAULT 0,
                  transfer_qty DECIMAL(18,3) NOT NULL DEFAULT 0,
                  transfer_price DECIMAL(18,6) NOT NULL DEFAULT 0,
                  transfer_amount DECIMAL(18,6) NOT NULL DEFAULT 0,
                  profit_loss_qty DECIMAL(18,3) NOT NULL DEFAULT 0,
                  profit_loss_price DECIMAL(18,6) NOT NULL DEFAULT 0,
                  profit_loss_amount DECIMAL(18,6) NOT NULL DEFAULT 0,
                  closing_qty DECIMAL(18,3) NOT NULL DEFAULT 0,
                  closing_price DECIMAL(18,6) NOT NULL DEFAULT 0,
                  closing_amount DECIMAL(18,6) NOT NULL DEFAULT 0,
                  create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                  update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
                  PRIMARY KEY (id),
                  UNIQUE KEY uk_inv_ledger_source (source_key),
                  KEY idx_inv_ledger_item (item_id),
                  KEY idx_inv_ledger_period (period),
                  KEY idx_inv_ledger_name (item_name)
                ) ENGINE=InnoDB COMMENT='用品进销存月报快照'
                """);
    }

    private void createApprovalTables() {
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS inv_approval_flow (
                  id VARCHAR(64) NOT NULL,
                  business_type VARCHAR(20) NOT NULL,
                  business_id BIGINT NOT NULL,
                  biz_no VARCHAR(64) NOT NULL,
                  title VARCHAR(200) NOT NULL,
                  applicant_id BIGINT NOT NULL,
                  applicant_name VARCHAR(64) NOT NULL,
                  reason VARCHAR(500) NULL,
                  detail_json LONGTEXT NULL,
                  status VARCHAR(16) NOT NULL DEFAULT 'pending',
                  current_step INT NOT NULL DEFAULT 1,
                  total_steps INT NOT NULL DEFAULT 2,
                  created_at DATETIME NOT NULL,
                  finished_at DATETIME NULL,
                  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
                  PRIMARY KEY (id),
                  KEY idx_inv_approval_business (business_type, business_id),
                  KEY idx_inv_approval_status (status, current_step),
                  KEY idx_inv_approval_applicant (applicant_id)
                ) ENGINE=InnoDB
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS inv_approval_step (
                  id BIGINT NOT NULL AUTO_INCREMENT,
                  flow_id VARCHAR(64) NOT NULL,
                  step_no INT NOT NULL,
                  node_name VARCHAR(64) NOT NULL,
                  approver_role VARCHAR(16) NOT NULL,
                  status VARCHAR(16) NOT NULL DEFAULT 'pending',
                  approver_id BIGINT NULL,
                  approver_name VARCHAR(64) NULL,
                  comment VARCHAR(500) NULL,
                  acted_at DATETIME NULL,
                  PRIMARY KEY (id),
                  UNIQUE KEY uk_inv_approval_step (flow_id, step_no),
                  KEY idx_inv_approval_step_role (approver_role, status)
                ) ENGINE=InnoDB
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS inv_approval_cc (
                  id BIGINT NOT NULL AUTO_INCREMENT,
                  flow_id VARCHAR(64) NOT NULL,
                  recipient_id BIGINT NOT NULL,
                  recipient_name VARCHAR(64) NOT NULL,
                  created_at DATETIME NOT NULL,
                  read_at DATETIME NULL,
                  PRIMARY KEY (id),
                  UNIQUE KEY uk_inv_approval_cc (flow_id, recipient_id),
                  KEY idx_inv_approval_cc_recipient (recipient_id, read_at)
                ) ENGINE=InnoDB
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS inv_stock_change_log (
                  id BIGINT NOT NULL AUTO_INCREMENT,
                  change_no VARCHAR(32) NOT NULL,
                  item_id BIGINT NOT NULL,
                  item_name VARCHAR(128) NOT NULL,
                  status VARCHAR(16) NOT NULL,
                  applicant_id BIGINT NOT NULL,
                  applicant_name VARCHAR(64) NOT NULL,
                  reason VARCHAR(255) NULL,
                  before_json LONGTEXT NOT NULL,
                  after_json LONGTEXT NOT NULL,
                  flow_id VARCHAR(64) NULL,
                  applied_at DATETIME NULL,
                  create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                  update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
                  PRIMARY KEY (id),
                  UNIQUE KEY uk_inv_change_no (change_no),
                  KEY idx_inv_change_item (item_id, status),
                  KEY idx_inv_change_flow (flow_id)
                ) ENGINE=InnoDB
                """);
    }

    private void createInboundTables() {
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS inv_stock_inbound (
                  id BIGINT NOT NULL AUTO_INCREMENT,
                  category_name VARCHAR(64) NULL,
                  estimate_label VARCHAR(64) NULL,
                  supplier_name VARCHAR(255) NOT NULL,
                  inbound_date DATE NOT NULL,
                  department_name VARCHAR(64) NULL,
                  material_name VARCHAR(128) NOT NULL,
                  spec VARCHAR(128) NULL,
                  unit VARCHAR(32) NOT NULL,
                  quantity DECIMAL(18,3) NOT NULL,
                  tax_excluded_unit_price DECIMAL(18,4) NOT NULL DEFAULT 0,
                  tax_excluded_amount DECIMAL(18,2) NOT NULL DEFAULT 0,
                  checker VARCHAR(64) NULL,
                  receiver VARCHAR(64) NULL,
                  tax_rate VARCHAR(32) NOT NULL DEFAULT '普票',
                  receipt_unit_price DECIMAL(18,4) NOT NULL DEFAULT 0,
                  tax_amount DECIMAL(18,2) NOT NULL DEFAULT 0,
                  receipt_amount DECIMAL(18,2) NOT NULL DEFAULT 0,
                  inbound_no VARCHAR(64) NULL,
                  invoice_type VARCHAR(64) NULL,
                  plan_no VARCHAR(64) NULL,
                  remark VARCHAR(255) NULL,
                  period VARCHAR(7) NOT NULL,
                  source_key VARCHAR(160) NOT NULL,
                  source_sheet VARCHAR(64) NOT NULL,
                  source_row INT NOT NULL,
                  create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                  update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
                  update_by VARCHAR(64) NULL,
                  PRIMARY KEY (id),
                  UNIQUE KEY uk_inv_inbound_source (source_key),
                  KEY idx_inv_inbound_date (inbound_date),
                  KEY idx_inv_inbound_supplier (supplier_name),
                  KEY idx_inv_inbound_material (material_name),
                  KEY idx_inv_inbound_period (period)
                ) ENGINE=InnoDB
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS inv_stock_inbound_change_log (
                  id BIGINT NOT NULL AUTO_INCREMENT,
                  inbound_id BIGINT NOT NULL,
                  material_name VARCHAR(128) NOT NULL,
                  operator VARCHAR(64) NOT NULL,
                  changes_json LONGTEXT NOT NULL,
                  create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                  PRIMARY KEY (id),
                  KEY idx_inv_inbound_log (inbound_id, id)
                ) ENGINE=InnoDB
                """);
    }
}
