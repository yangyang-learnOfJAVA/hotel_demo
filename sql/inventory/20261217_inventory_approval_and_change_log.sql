-- Additive migration for the local simulated approval flow and stock edit audit.
-- All logged-in employees can submit applications. ADMIN and BUYER approve in two steps,
-- and WAREHOUSE accounts receive a CC after final approval.
CREATE TABLE IF NOT EXISTS inv_approval_flow (
  id VARCHAR(64) NOT NULL,
  business_type VARCHAR(20) NOT NULL COMMENT 'APPLY / STOCK_EDIT',
  business_id BIGINT NOT NULL,
  biz_no VARCHAR(64) NOT NULL,
  title VARCHAR(200) NOT NULL,
  applicant_id BIGINT NOT NULL,
  applicant_name VARCHAR(64) NOT NULL,
  reason VARCHAR(500) NULL,
  detail_json LONGTEXT NULL COMMENT '审批内容快照',
  status VARCHAR(16) NOT NULL DEFAULT 'pending' COMMENT 'pending/approved/rejected',
  current_step INT NOT NULL DEFAULT 1,
  total_steps INT NOT NULL DEFAULT 2,
  created_at DATETIME NOT NULL,
  finished_at DATETIME NULL,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_inv_approval_business (business_type, business_id),
  KEY idx_inv_approval_status (status, current_step),
  KEY idx_inv_approval_applicant (applicant_id)
) ENGINE=InnoDB COMMENT='用品库存域本地模拟飞书审批';

CREATE TABLE IF NOT EXISTS inv_approval_step (
  id BIGINT NOT NULL AUTO_INCREMENT,
  flow_id VARCHAR(64) NOT NULL,
  step_no INT NOT NULL,
  node_name VARCHAR(64) NOT NULL,
  approver_role VARCHAR(16) NOT NULL COMMENT 'ADMIN/BUYER',
  status VARCHAR(16) NOT NULL DEFAULT 'pending' COMMENT 'pending/approved/rejected',
  approver_id BIGINT NULL,
  approver_name VARCHAR(64) NULL,
  comment VARCHAR(500) NULL,
  acted_at DATETIME NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_inv_approval_step (flow_id, step_no),
  KEY idx_inv_approval_step_role (approver_role, status)
) ENGINE=InnoDB COMMENT='用品审批节点';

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
) ENGINE=InnoDB COMMENT='终审后抄送仓管';

CREATE TABLE IF NOT EXISTS inv_stock_change_log (
  id BIGINT NOT NULL AUTO_INCREMENT,
  change_no VARCHAR(32) NOT NULL,
  item_id BIGINT NOT NULL,
  item_name VARCHAR(128) NOT NULL,
  status VARCHAR(16) NOT NULL COMMENT 'APPLIED/PENDING/APPROVED/REJECTED',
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
) ENGINE=InnoDB COMMENT='用品资料修改日志及贵重用品修改审批';
