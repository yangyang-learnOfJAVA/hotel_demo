-- =============================================================================
-- 酒店餐饮物资管理系统 · 全库建表脚本（MySQL 8）
-- 字符集：utf8mb4 | 引擎：InnoDB
-- 约定：
--   1. 表前缀按限界上下文：sys_ 系统 / md_ 主数据 / pur_ 采购请配 / inv_ 库存申领
--   2. 主键统一 bigint；业务侧可用雪花或自增（本脚本自增，应用可改 assign_id）
--   3. 公共字段：create_time / update_time / create_by / update_by / deleted
--   4. deleted：0 正常 1 已删（逻辑删除）
--   5. 扩展：预留 remark、extra_json，避免后期频繁改表
-- =============================================================================

CREATE DATABASE IF NOT EXISTS hotel_mgmt
  DEFAULT CHARACTER SET utf8mb4
  COLLATE utf8mb4_unicode_ci;

USE hotel_mgmt;

SET NAMES utf8mb4;

-- -----------------------------------------------------------------------------
-- 一、系统模块 sys_*（hotel-system）
-- -----------------------------------------------------------------------------

DROP TABLE IF EXISTS sys_user_role;
DROP TABLE IF EXISTS sys_user;
DROP TABLE IF EXISTS sys_role;
DROP TABLE IF EXISTS sys_station;

-- 角色：管理员 / 仓管 / 申领人（不够再加行即可）
CREATE TABLE sys_role (
  id            BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  role_code     VARCHAR(32)  NOT NULL COMMENT '角色编码 ADMIN/WAREHOUSE/APPLICANT/BUYER/KITCHEN',
  role_name     VARCHAR(64)  NOT NULL COMMENT '角色名称',
  sort_no       INT          NOT NULL DEFAULT 0 COMMENT '排序',
  status        TINYINT      NOT NULL DEFAULT 1 COMMENT '1启用 0停用',
  remark        VARCHAR(255)          DEFAULT NULL COMMENT '备注',
  create_time   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  create_by     VARCHAR(64)           DEFAULT NULL,
  update_by     VARCHAR(64)           DEFAULT NULL,
  deleted       TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (id),
  UNIQUE KEY uk_sys_role_code (role_code)
) ENGINE=InnoDB COMMENT='系统角色';

-- 用户
CREATE TABLE sys_user (
  id            BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  username      VARCHAR(64)  NOT NULL COMMENT '登录名',
  password      VARCHAR(100) NOT NULL COMMENT 'BCrypt 密码',
  real_name     VARCHAR(64)  NOT NULL COMMENT '姓名',
  mobile        VARCHAR(20)           DEFAULT NULL COMMENT '手机号（告警可复用）',
  station_id    BIGINT                DEFAULT NULL COMMENT '所属出品岗位，可空',
  status        TINYINT      NOT NULL DEFAULT 1 COMMENT '1启用 0停用 2待审核',
  remark        VARCHAR(255)          DEFAULT NULL,
  extra_json    JSON                  DEFAULT NULL COMMENT '扩展字段',
  create_time   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  create_by     VARCHAR(64)           DEFAULT NULL,
  update_by     VARCHAR(64)           DEFAULT NULL,
  deleted       TINYINT      NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_sys_user_username (username),
  KEY idx_sys_user_mobile (mobile)
) ENGINE=InnoDB COMMENT='系统用户';

CREATE TABLE sys_user_role (
  id         BIGINT NOT NULL AUTO_INCREMENT,
  user_id    BIGINT NOT NULL,
  role_id    BIGINT NOT NULL,
  create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_user_role (user_id, role_id),
  KEY idx_ur_role (role_id)
) ENGINE=InnoDB COMMENT='用户-角色';

-- 出品岗位（对齐请配 Sheet：热厨、员工餐…）
CREATE TABLE sys_station (
  id            BIGINT       NOT NULL AUTO_INCREMENT,
  station_code  VARCHAR(32)  NOT NULL COMMENT '岗位编码',
  station_name  VARCHAR(64)  NOT NULL COMMENT '岗位名称',
  sort_no       INT          NOT NULL DEFAULT 0,
  status        TINYINT      NOT NULL DEFAULT 1,
  remark        VARCHAR(255)          DEFAULT NULL,
  create_time   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  create_by     VARCHAR(64)           DEFAULT NULL,
  update_by     VARCHAR(64)           DEFAULT NULL,
  deleted       TINYINT      NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_sys_station_code (station_code)
) ENGINE=InnoDB COMMENT='出品岗位';

-- -----------------------------------------------------------------------------
-- 二、主数据 md_*（hotel-masterdata，给采购/库存共用，可先空着由同事填业务）
-- -----------------------------------------------------------------------------

DROP TABLE IF EXISTS md_item_alias;
DROP TABLE IF EXISTS md_item;
DROP TABLE IF EXISTS md_supplier;
DROP TABLE IF EXISTS md_unit_convert;

CREATE TABLE md_supplier (
  id              BIGINT       NOT NULL AUTO_INCREMENT,
  supplier_code   VARCHAR(64)           DEFAULT NULL,
  supplier_name   VARCHAR(128) NOT NULL,
  contact_name    VARCHAR(64)           DEFAULT NULL,
  contact_mobile  VARCHAR(20)           DEFAULT NULL,
  status          TINYINT      NOT NULL DEFAULT 1,
  remark          VARCHAR(255)          DEFAULT NULL,
  extra_json      JSON                  DEFAULT NULL,
  create_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  create_by       VARCHAR(64)           DEFAULT NULL,
  update_by       VARCHAR(64)           DEFAULT NULL,
  deleted         TINYINT      NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_md_supplier_name (supplier_name)
) ENGINE=InnoDB COMMENT='供应商';

-- 物料主数据：请配与库存均可引用；库存台账也可独立用 inv_item
CREATE TABLE md_item (
  id              BIGINT       NOT NULL AUTO_INCREMENT,
  item_code       VARCHAR(64)           DEFAULT NULL COMMENT '物料编码',
  item_name       VARCHAR(128) NOT NULL COMMENT '酒店侧品名',
  category_name   VARCHAR(64)           DEFAULT NULL COMMENT '类别：蔬菜/调料等',
  kind            VARCHAR(16)  NOT NULL DEFAULT 'KITCHEN' COMMENT 'KITCHEN食材厨房 OFFICE办公',
  spec            VARCHAR(128)          DEFAULT NULL COMMENT '规格',
  unit            VARCHAR(16)  NOT NULL DEFAULT '斤' COMMENT '默认单位',
  supplier_id     BIGINT                DEFAULT NULL,
  ref_price       DECIMAL(12,2)         DEFAULT NULL COMMENT '参考单价',
  precious_flag   TINYINT      NOT NULL DEFAULT 0 COMMENT '是否贵重 1是',
  focus_flag      TINYINT      NOT NULL DEFAULT 0 COMMENT '是否重点规格（如麒麟西瓜）',
  status          TINYINT      NOT NULL DEFAULT 1,
  remark          VARCHAR(255)          DEFAULT NULL,
  extra_json      JSON                  DEFAULT NULL,
  create_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  create_by       VARCHAR(64)           DEFAULT NULL,
  update_by       VARCHAR(64)           DEFAULT NULL,
  deleted         TINYINT      NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_md_item_name (item_name),
  KEY idx_md_item_kind (kind)
) ENGINE=InnoDB COMMENT='物料主数据';

CREATE TABLE md_item_alias (
  id            BIGINT       NOT NULL AUTO_INCREMENT,
  item_id       BIGINT       NOT NULL COMMENT 'md_item.id',
  alias_name    VARCHAR(128) NOT NULL COMMENT '别名/供应商品名（含 LS/SJP 等）',
  source        VARCHAR(32)           DEFAULT 'MANUAL' COMMENT 'MANUAL/SUPPLIER/LLM',
  create_time   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  deleted       TINYINT      NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_alias_item (item_id),
  KEY idx_alias_name (alias_name)
) ENGINE=InnoDB COMMENT='物料别名（识别匹配用）';

CREATE TABLE md_unit_convert (
  id              BIGINT        NOT NULL AUTO_INCREMENT,
  from_unit       VARCHAR(16)   NOT NULL COMMENT '源单位',
  to_unit         VARCHAR(16)   NOT NULL COMMENT '目标单位',
  factor          DECIMAL(18,6) NOT NULL COMMENT '1 from = factor to；公斤→斤为 2',
  remark          VARCHAR(255)           DEFAULT NULL,
  create_time     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted         TINYINT       NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_unit_pair (from_unit, to_unit)
) ENGINE=InnoDB COMMENT='单位换算';

-- -----------------------------------------------------------------------------
-- 三、采购请配 pur_*（hotel-purchase 同事实现；表先建好避免后期大改）
-- -----------------------------------------------------------------------------

DROP TABLE IF EXISTS pur_food_loss;
DROP TABLE IF EXISTS pur_precious_name;
DROP TABLE IF EXISTS pur_emergency_cc;
DROP TABLE IF EXISTS pur_emergency_step;
DROP TABLE IF EXISTS pur_emergency_flow;
DROP TABLE IF EXISTS pur_collection_config;
DROP TABLE IF EXISTS pur_req_entry;
DROP TABLE IF EXISTS pur_catalog_item;
DROP TABLE IF EXISTS pur_kitchen_clock;
DROP TABLE IF EXISTS pur_kitchen_alloc;
DROP TABLE IF EXISTS pur_delivery_match;
DROP TABLE IF EXISTS pur_delivery_line;
DROP TABLE IF EXISTS pur_delivery;
DROP TABLE IF EXISTS pur_requisition_line;
DROP TABLE IF EXISTS pur_requisition;

CREATE TABLE pur_requisition (
  id              BIGINT       NOT NULL AUTO_INCREMENT,
  biz_date        DATE         NOT NULL COMMENT '业务日',
  status          VARCHAR(16)  NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT/CONFIRMED 系统无审批',
  remark          VARCHAR(255)          DEFAULT NULL,
  extra_json      JSON                  DEFAULT NULL,
  create_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  create_by       VARCHAR(64)           DEFAULT NULL,
  update_by       VARCHAR(64)           DEFAULT NULL,
  deleted         TINYINT      NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_pur_req_date (biz_date)
) ENGINE=InnoDB COMMENT='请配单头';

CREATE TABLE pur_requisition_line (
  id              BIGINT        NOT NULL AUTO_INCREMENT,
  requisition_id  BIGINT        NOT NULL,
  station_id      BIGINT                 DEFAULT NULL COMMENT '出品岗位',
  item_id         BIGINT                 DEFAULT NULL COMMENT 'md_item，可空（识别未匹配）',
  item_name       VARCHAR(128)  NOT NULL,
  category_name   VARCHAR(64)            DEFAULT NULL,
  supplier_name   VARCHAR(128)           DEFAULT NULL,
  spec            VARCHAR(128)           DEFAULT NULL,
  balance_qty     DECIMAL(18,3)          DEFAULT NULL COMMENT '结存',
  unit            VARCHAR(16)   NOT NULL DEFAULT '斤',
  apply_qty       DECIMAL(18,3) NOT NULL DEFAULT 0 COMMENT '申购数量',
  remark_req      VARCHAR(255)           DEFAULT NULL COMMENT '备注要求',
  applicant_name  VARCHAR(64)            DEFAULT NULL,
  urgent_flag     TINYINT       NOT NULL DEFAULT 0 COMMENT '紧急加采',
  focus_flag      TINYINT       NOT NULL DEFAULT 0 COMMENT '重点标注',
  recv_unit       VARCHAR(16)            DEFAULT NULL COMMENT '实收单位',
  recv_qty        DECIMAL(18,3)          DEFAULT NULL COMMENT '实收数量',
  unit_price      DECIMAL(12,2)          DEFAULT NULL,
  amount          DECIMAL(14,2)          DEFAULT NULL,
  data_source     VARCHAR(32)            DEFAULT 'MANUAL' COMMENT 'MANUAL/LLM_TEXT/LLM_IMAGE/IMPORT',
  attach_url      VARCHAR(512)           DEFAULT NULL COMMENT '识别原件',
  extra_json      JSON                   DEFAULT NULL,
  create_time     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  create_by       VARCHAR(64)            DEFAULT NULL,
  update_by       VARCHAR(64)            DEFAULT NULL,
  deleted         TINYINT       NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_pur_line_req (requisition_id),
  KEY idx_pur_line_item (item_id)
) ENGINE=InnoDB COMMENT='请配明细（申购+实收同表）';

CREATE TABLE pur_delivery (
  id              BIGINT       NOT NULL AUTO_INCREMENT,
  delivery_no     VARCHAR(64)           DEFAULT NULL COMMENT '销售单号',
  delivery_date   DATE                  DEFAULT NULL,
  supplier_name   VARCHAR(128)          DEFAULT NULL,
  customer_name   VARCHAR(128)          DEFAULT NULL,
  total_amount    DECIMAL(14,2)         DEFAULT NULL,
  attach_url      VARCHAR(512)          DEFAULT NULL COMMENT '送货单原图',
  raw_json        JSON                  DEFAULT NULL COMMENT 'LLM 原始结果',
  raw_text        LONGTEXT              DEFAULT NULL COMMENT '识别原文',
  confidence      DECIMAL(6,4)          DEFAULT NULL COMMENT '识别置信度',
  recognition_note VARCHAR(500)         DEFAULT NULL COMMENT '识别提示/人工补录原因',
  file_hash       VARCHAR(64)           DEFAULT NULL COMMENT '原文件 SHA-256，用于防重复导入',
  status          VARCHAR(16)  NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT 草稿待确认 / CONFIRMED 已实收',
  remark          VARCHAR(255)          DEFAULT NULL,
  confirmed_by    VARCHAR(64)           DEFAULT NULL,
  confirmed_at    DATETIME              DEFAULT NULL,
  create_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  create_by       VARCHAR(64)           DEFAULT NULL,
  update_by       VARCHAR(64)           DEFAULT NULL,
  deleted         TINYINT      NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_pur_del_no (delivery_no),
  KEY idx_pur_del_date (delivery_date),
  KEY idx_pur_del_status (status, create_time),
  KEY idx_pur_del_hash (file_hash)
) ENGINE=InnoDB COMMENT='送货单头';

CREATE TABLE pur_delivery_line (
  id              BIGINT        NOT NULL AUTO_INCREMENT,
  delivery_id     BIGINT        NOT NULL,
  line_no         INT                    DEFAULT NULL,
  product_name    VARCHAR(128)  NOT NULL,
  unit            VARCHAR(32)            DEFAULT NULL,
  qty             DECIMAL(18,3)          DEFAULT NULL COMMENT '实发数量（认送货单）',
  unit_price      DECIMAL(12,2)          DEFAULT NULL,
  amount          DECIMAL(14,2)          DEFAULT NULL,
  remark_line     VARCHAR(255)           DEFAULT NULL,
  matched_req_line_id BIGINT             DEFAULT NULL COMMENT '匹配的请配行',
  matched_entry_id VARCHAR(128)          DEFAULT NULL COMMENT '匹配的厨房申报 pur_req_entry.id',
  match_type      VARCHAR(16)  NOT NULL DEFAULT 'UNMATCHED' COMMENT 'UNMATCHED/REQ/EXTRA',
  received_qty    DECIMAL(18,3)          DEFAULT NULL COMMENT '按申报单位折算后的本行实收数量',
  received_unit   VARCHAR(32)            DEFAULT NULL COMMENT '计收单位，匹配申报时取申报单位',
  focus_flag      TINYINT       NOT NULL DEFAULT 0,
  extra_json      JSON                   DEFAULT NULL,
  create_time     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted         TINYINT       NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_pur_dl_del (delivery_id),
  KEY idx_pur_dl_entry (matched_entry_id),
  KEY idx_pur_dl_type (match_type)
) ENGINE=InnoDB COMMENT='送货单明细';

CREATE TABLE pur_delivery_match (
  id                BIGINT       NOT NULL AUTO_INCREMENT,
  delivery_line_id  BIGINT       NOT NULL,
  entry_id          VARCHAR(128) NOT NULL COMMENT '匹配的厨房申报 pur_req_entry.id',
  received_qty      DECIMAL(18,3) NOT NULL COMMENT '本行分配给该申报的实收数量',
  received_unit     VARCHAR(32)  NOT NULL COMMENT '计收单位，取申报单位',
  amount            DECIMAL(14,2)         DEFAULT NULL COMMENT '按送货行金额分摊到该申报的金额',
  create_time       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_pur_dm_line_entry (delivery_line_id, entry_id),
  KEY idx_pur_dm_entry (entry_id),
  KEY idx_pur_dm_line (delivery_line_id)
) ENGINE=InnoDB COMMENT='送货行与已通过申报的多对多匹配';

-- 分给厨房：纯手填，禁止自动按比例拆
CREATE TABLE pur_kitchen_alloc (
  id              BIGINT        NOT NULL AUTO_INCREMENT,
  biz_date        DATE          NOT NULL,
  delivery_line_id BIGINT                DEFAULT NULL,
  requisition_line_id BIGINT             DEFAULT NULL,
  station_id      BIGINT        NOT NULL,
  item_name       VARCHAR(128)  NOT NULL,
  unit            VARCHAR(32)   NOT NULL,
  alloc_qty       DECIMAL(18,3) NOT NULL COMMENT '手填分发数量',
  unit_price      DECIMAL(12,2)          DEFAULT NULL,
  amount          DECIMAL(14,2)          DEFAULT NULL COMMENT '分发数量×单价',
  remark          VARCHAR(255)           DEFAULT NULL,
  create_time     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  create_by       VARCHAR(64)            DEFAULT NULL,
  update_by       VARCHAR(64)            DEFAULT NULL,
  deleted         TINYINT       NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_pur_alloc_date (biz_date),
  KEY idx_pur_alloc_station (station_id)
) ENGINE=InnoDB COMMENT='厨房分发（手填）';

-- 厨房食材申报：按行审核，和上面的请配单头分开，避免把送货实收写进申报流程。
CREATE TABLE pur_kitchen_clock (
  id         TINYINT      NOT NULL,
  updated_at DATETIME(3)  NOT NULL,
  PRIMARY KEY (id)
) ENGINE=InnoDB COMMENT='厨房申报变更时钟，供多窗口同步';

CREATE TABLE pur_collection_config (
  id           TINYINT      NOT NULL,
  cutoff_time  TIME         NOT NULL DEFAULT '16:00:00' COMMENT '每日常规收集截止时间，北京时间',
  updated_by   VARCHAR(64)           DEFAULT NULL,
  updated_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id)
) ENGINE=InnoDB COMMENT='厨房申报常规收集截止时间配置';

CREATE TABLE pur_catalog_item (
  id            BIGINT       NOT NULL AUTO_INCREMENT,
  station_name  VARCHAR(64)  NOT NULL COMMENT '出品部门，与申购模板 Sheet 一致',
  sheet_name    VARCHAR(64)  NOT NULL COMMENT '原始工作表名',
  item_number   INT                   DEFAULT NULL COMMENT '品名编号，模板未编号则为空',
  category_name VARCHAR(64)  NOT NULL DEFAULT '',
  item_name     VARCHAR(128) NOT NULL,
  unit          VARCHAR(32)  NOT NULL DEFAULT '',
  source_row    INT          NOT NULL COMMENT '模板行号',
  PRIMARY KEY (id),
  UNIQUE KEY uk_pur_catalog (station_name, source_row),
  KEY idx_pur_catalog_name (station_name, item_name)
) ENGINE=InnoDB COMMENT='出品部申购物料目录';

CREATE TABLE pur_req_entry (
  id            VARCHAR(128)  NOT NULL,
  biz_date      DATE          NOT NULL COMMENT '申报业务日',
  station_name  VARCHAR(64)   NOT NULL,
  item_number   INT                    DEFAULT NULL,
  source_row    INT                    DEFAULT NULL,
  category_name VARCHAR(64)   NOT NULL DEFAULT '',
  supplier_name VARCHAR(128)  NOT NULL DEFAULT '',
  item_name     VARCHAR(128)  NOT NULL,
  quantity      DECIMAL(18,3) NOT NULL,
  unit          VARCHAR(32)   NOT NULL,
  note          VARCHAR(500)  NOT NULL DEFAULT '',
  person_name   VARCHAR(64)   NOT NULL,
  account_id    BIGINT                 DEFAULT NULL COMMENT '提交人 sys_user.id',
  status        VARCHAR(24)   NOT NULL COMMENT 'pending/approved/returned/emergency_pending',
  submitted_at  DATETIME      NOT NULL,
  history_json  LONGTEXT      NOT NULL COMMENT '提交、通过、退回、重提',
  source_name   VARCHAR(128)           DEFAULT NULL COMMENT '历史导入的工作表',
  recv_unit     VARCHAR(32)            DEFAULT NULL COMMENT '实收单位（由已确认送货单回填）',
  recv_qty      DECIMAL(18,3)          DEFAULT NULL COMMENT '累计实收数量（按申报单位）',
  unit_price    DECIMAL(18,6)          DEFAULT NULL COMMENT '实收单价（金额合计/实收数量）',
  amount        DECIMAL(14,2)          DEFAULT NULL COMMENT '累计实收金额',
  received_at   DATETIME               DEFAULT NULL COMMENT '最近一次实收回填时间',
  emergency     TINYINT       NOT NULL DEFAULT 0 COMMENT '是否截止后紧急加采',
  emergency_flow_id VARCHAR(64)         DEFAULT NULL COMMENT '当前紧急审批流程',
  deleted       TINYINT       NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_pur_entry_date (biz_date, station_name, status),
  KEY idx_pur_entry_account (account_id),
  KEY idx_pur_entry_flow (emergency_flow_id)
) ENGINE=InnoDB COMMENT='厨房食材申报行';

CREATE TABLE pur_emergency_flow (
  id                  VARCHAR(64)  NOT NULL,
  biz_date            DATE         NOT NULL,
  station_name        VARCHAR(64)  NOT NULL,
  applicant_account_id BIGINT               DEFAULT NULL,
  applicant_name      VARCHAR(64)  NOT NULL,
  reason              VARCHAR(500) NOT NULL COMMENT '紧急原因',
  status              VARCHAR(16)  NOT NULL DEFAULT 'pending' COMMENT 'pending/approved/rejected',
  current_step        INT          NOT NULL DEFAULT 1,
  total_steps         INT          NOT NULL,
  created_at          DATETIME     NOT NULL,
  finished_at         DATETIME              DEFAULT NULL,
  items_json          LONGTEXT              DEFAULT NULL COMMENT '提交时的食材行快照',
  PRIMARY KEY (id),
  KEY idx_pur_emg_status (status, current_step),
  KEY idx_pur_emg_account (applicant_account_id),
  KEY idx_pur_emg_date (biz_date, station_name)
) ENGINE=InnoDB COMMENT='截止后紧急食材审批流程（本地模拟飞书审批）';

CREATE TABLE pur_emergency_step (
  id             BIGINT      NOT NULL AUTO_INCREMENT,
  flow_id        VARCHAR(64) NOT NULL,
  step_no        INT         NOT NULL,
  node_name      VARCHAR(64) NOT NULL,
  approver_role  VARCHAR(16) NOT NULL COMMENT 'ADMIN/BUYER',
  status         VARCHAR(16) NOT NULL DEFAULT 'pending' COMMENT 'pending/approved/rejected',
  approver_name  VARCHAR(64)          DEFAULT NULL,
  comment        VARCHAR(500)         DEFAULT NULL,
  acted_at       DATETIME             DEFAULT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_pur_emg_step (flow_id, step_no),
  KEY idx_pur_emg_step_role (approver_role, status)
) ENGINE=InnoDB COMMENT='紧急审批节点，按角色认领处理';

CREATE TABLE pur_emergency_cc (
  id               BIGINT      NOT NULL AUTO_INCREMENT,
  flow_id          VARCHAR(64) NOT NULL,
  recipient_id     BIGINT      NOT NULL,
  recipient_name   VARCHAR(64) NOT NULL,
  recipient_role   VARCHAR(16) NOT NULL DEFAULT 'WAREHOUSE',
  created_at       DATETIME    NOT NULL,
  read_at          DATETIME             DEFAULT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_pur_emg_cc (flow_id, recipient_id),
  KEY idx_pur_emg_cc_recipient (recipient_id, read_at)
) ENGINE=InnoDB COMMENT='紧急审批抄送，终审通过后发给仓管账号（本地模拟）';

CREATE TABLE pur_precious_name (
  item_name VARCHAR(128) NOT NULL,
  sort_no   INT          NOT NULL DEFAULT 0,
  PRIMARY KEY (item_name)
) ENGINE=InnoDB COMMENT='贵重食材名称，报损只能选这里的品名';

CREATE TABLE pur_food_loss (
  id           VARCHAR(64)   NOT NULL,
  item_name    VARCHAR(128)  NOT NULL,
  station_name VARCHAR(64)   NOT NULL,
  person_name  VARCHAR(64)   NOT NULL,
  account_id   BIGINT                 DEFAULT NULL,
  quantity     DECIMAL(18,3) NOT NULL,
  unit         VARCHAR(32)   NOT NULL,
  reason       VARCHAR(500)  NOT NULL,
  created_at   DATETIME      NOT NULL,
  PRIMARY KEY (id),
  KEY idx_pur_loss_station (station_name)
) ENGINE=InnoDB COMMENT='贵重食材报损';

-- -----------------------------------------------------------------------------
-- 四、库存申领 inv_*（hotel-inventory · 需求 13 主战场）
-- -----------------------------------------------------------------------------

DROP TABLE IF EXISTS inv_alert_log;
DROP TABLE IF EXISTS inv_check_line;
DROP TABLE IF EXISTS inv_check;
DROP TABLE IF EXISTS inv_approval_cc;
DROP TABLE IF EXISTS inv_approval_step;
DROP TABLE IF EXISTS inv_approval_flow;
DROP TABLE IF EXISTS inv_stock_change_log;
DROP TABLE IF EXISTS inv_stock_inbound_change_log;
DROP TABLE IF EXISTS inv_stock_inbound;
DROP TABLE IF EXISTS inv_stock_ledger;
DROP TABLE IF EXISTS inv_apply_line;
DROP TABLE IF EXISTS inv_apply;
DROP TABLE IF EXISTS inv_stock_txn;
DROP TABLE IF EXISTS inv_item;

-- 用品台账：可独立维护，也可关联 md_item
CREATE TABLE inv_item (
  id              BIGINT        NOT NULL AUTO_INCREMENT,
  md_item_id      BIGINT                 DEFAULT NULL COMMENT '关联主数据，可空',
  item_name       VARCHAR(128)  NOT NULL,
  kind            VARCHAR(32)   NOT NULL DEFAULT 'KITCHEN' COMMENT 'KITCHEN/OFFICE/CUSTOM',
  kind_name       VARCHAR(32)            DEFAULT NULL COMMENT '自定义用品分类名称',
  spec            VARCHAR(128)           DEFAULT NULL,
  unit            VARCHAR(16)   NOT NULL DEFAULT '个',
  quantity        DECIMAL(18,3) NOT NULL DEFAULT 0 COMMENT '当前账面库存',
  safety_qty      DECIMAL(18,3) NOT NULL DEFAULT 0 COMMENT '安全库存',
  precious_flag   TINYINT       NOT NULL DEFAULT 0 COMMENT '贵重品才走盘点账实',
  alert_mobile    VARCHAR(20)            DEFAULT NULL COMMENT '低于安全库存短信接收人',
  last_alert_time DATETIME               DEFAULT NULL COMMENT '上次告警时间（24h 冷却）',
  status          TINYINT       NOT NULL DEFAULT 1,
  remark          VARCHAR(255)           DEFAULT NULL,
  extra_json      JSON                   DEFAULT NULL,
  create_time     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  create_by       VARCHAR(64)            DEFAULT NULL,
  update_by       VARCHAR(64)            DEFAULT NULL,
  deleted         TINYINT       NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_inv_item_name (item_name),
  KEY idx_inv_item_kind (kind),
  KEY idx_inv_item_low (quantity, safety_qty)
) ENGINE=InnoDB COMMENT='用品库存台账';

-- 库存流水：入库手录 / 申领扣减
CREATE TABLE inv_stock_txn (
  id              BIGINT        NOT NULL AUTO_INCREMENT,
  item_id         BIGINT        NOT NULL,
  txn_type        VARCHAR(16)   NOT NULL COMMENT 'IN入库 OUT_APPLY申领 ADJUST调整',
  qty             DECIMAL(18,3) NOT NULL COMMENT '变动数量，入库为正；出库存正数由方向表达',
  qty_before      DECIMAL(18,3) NOT NULL,
  qty_after       DECIMAL(18,3) NOT NULL,
  biz_id          BIGINT                 DEFAULT NULL COMMENT '关联申领单等',
  biz_no          VARCHAR(64)            DEFAULT NULL,
  remark          VARCHAR(255)           DEFAULT NULL,
  create_time     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  create_by       VARCHAR(64)            DEFAULT NULL,
  deleted         TINYINT       NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_inv_txn_item (item_id),
  KEY idx_inv_txn_type (txn_type),
  KEY idx_inv_txn_time (create_time)
) ENGINE=InnoDB COMMENT='库存流水';

-- 申领单（本地审批；通过后扣库存）
CREATE TABLE inv_apply (
  id              BIGINT       NOT NULL AUTO_INCREMENT,
  apply_no        VARCHAR(32)  NOT NULL COMMENT '申领单号',
  applicant_id    BIGINT       NOT NULL COMMENT '申请人用户 ID',
  applicant_name  VARCHAR(64)  NOT NULL,
  purpose         VARCHAR(255)          DEFAULT NULL COMMENT '用途',
  status          VARCHAR(16)  NOT NULL DEFAULT 'APPROVED' COMMENT 'PENDING待审批 APPROVED已通过 REJECTED已退回 DONE历史已完成',
  approval_status VARCHAR(16) NOT NULL DEFAULT 'APPROVED' COMMENT '申领本地审批状态',
  approved_by     VARCHAR(64)          DEFAULT NULL,
  approved_at     DATETIME             DEFAULT NULL,
  review_remark   VARCHAR(255)         DEFAULT NULL,
  remark          VARCHAR(255)          DEFAULT NULL,
  create_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  create_by       VARCHAR(64)           DEFAULT NULL,
  update_by       VARCHAR(64)           DEFAULT NULL,
  deleted         TINYINT      NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_inv_apply_no (apply_no),
  KEY idx_inv_apply_user (applicant_id),
  KEY idx_inv_apply_time (create_time)
) ENGINE=InnoDB COMMENT='申领单头';

CREATE TABLE inv_apply_line (
  id              BIGINT        NOT NULL AUTO_INCREMENT,
  apply_id        BIGINT        NOT NULL,
  item_id         BIGINT        NOT NULL,
  item_name       VARCHAR(128)  NOT NULL,
  unit            VARCHAR(16)   NOT NULL,
  apply_qty       DECIMAL(18,3) NOT NULL COMMENT '申领数量',
  create_time     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  deleted         TINYINT       NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_inv_al_apply (apply_id),
  KEY idx_inv_al_item (item_id)
) ENGINE=InnoDB COMMENT='申领明细';

-- 用品申领、贵重用品修改共用的本地模拟飞书审批
CREATE TABLE inv_approval_flow (
  id              VARCHAR(64)  NOT NULL,
  business_type   VARCHAR(20)  NOT NULL COMMENT 'APPLY / STOCK_EDIT',
  business_id     BIGINT       NOT NULL,
  biz_no          VARCHAR(64)  NOT NULL,
  title           VARCHAR(200) NOT NULL,
  applicant_id    BIGINT       NOT NULL,
  applicant_name  VARCHAR(64)  NOT NULL,
  reason          VARCHAR(500)          DEFAULT NULL,
  detail_json     LONGTEXT              DEFAULT NULL,
  status          VARCHAR(16)  NOT NULL DEFAULT 'pending' COMMENT 'pending/approved/rejected',
  current_step    INT          NOT NULL DEFAULT 1,
  total_steps     INT          NOT NULL DEFAULT 2,
  created_at      DATETIME     NOT NULL,
  finished_at     DATETIME              DEFAULT NULL,
  updated_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_inv_approval_business (business_type, business_id),
  KEY idx_inv_approval_status (status, current_step),
  KEY idx_inv_approval_applicant (applicant_id)
) ENGINE=InnoDB COMMENT='用品库存域本地模拟飞书审批';

CREATE TABLE inv_approval_step (
  id             BIGINT      NOT NULL AUTO_INCREMENT,
  flow_id        VARCHAR(64) NOT NULL,
  step_no        INT         NOT NULL,
  node_name      VARCHAR(64) NOT NULL,
  approver_role  VARCHAR(16) NOT NULL COMMENT 'ADMIN/BUYER',
  status         VARCHAR(16) NOT NULL DEFAULT 'pending' COMMENT 'pending/approved/rejected',
  approver_id    BIGINT               DEFAULT NULL,
  approver_name  VARCHAR(64)          DEFAULT NULL,
  comment        VARCHAR(500)         DEFAULT NULL,
  acted_at       DATETIME             DEFAULT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_inv_approval_step (flow_id, step_no),
  KEY idx_inv_approval_step_role (approver_role, status)
) ENGINE=InnoDB COMMENT='用品审批节点';

CREATE TABLE inv_approval_cc (
  id             BIGINT      NOT NULL AUTO_INCREMENT,
  flow_id        VARCHAR(64) NOT NULL,
  recipient_id   BIGINT      NOT NULL,
  recipient_name VARCHAR(64) NOT NULL,
  created_at     DATETIME    NOT NULL,
  read_at        DATETIME             DEFAULT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_inv_approval_cc (flow_id, recipient_id),
  KEY idx_inv_approval_cc_recipient (recipient_id, read_at)
) ENGINE=InnoDB COMMENT='用品审批终审后抄送仓管';

-- 用品资料修改日志；贵重用品修改需经过上面的审批。
CREATE TABLE inv_stock_change_log (
  id             BIGINT       NOT NULL AUTO_INCREMENT,
  change_no      VARCHAR(32)  NOT NULL,
  item_id        BIGINT       NOT NULL,
  item_name      VARCHAR(128) NOT NULL,
  status         VARCHAR(16)  NOT NULL COMMENT 'APPLIED/PENDING/APPROVED/REJECTED',
  applicant_id   BIGINT       NOT NULL,
  applicant_name VARCHAR(64)  NOT NULL,
  reason         VARCHAR(255)          DEFAULT NULL,
  before_json    LONGTEXT     NOT NULL,
  after_json     LONGTEXT     NOT NULL,
  flow_id        VARCHAR(64)           DEFAULT NULL,
  applied_at     DATETIME              DEFAULT NULL,
  create_time    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_inv_change_no (change_no),
  KEY idx_inv_change_item (item_id, status),
  KEY idx_inv_change_flow (flow_id)
) ENGINE=InnoDB COMMENT='用品资料修改日志及贵重用品修改审批';

-- 用品进销存月报：来自“用品进销存”工作表，保留月度快照
CREATE TABLE inv_stock_ledger (
  id                BIGINT        NOT NULL AUTO_INCREMENT,
  item_id           BIGINT        NOT NULL,
  period            VARCHAR(7)    NOT NULL COMMENT '所属月份 yyyy-MM',
  source_key        VARCHAR(128)  NOT NULL,
  source_sheet      VARCHAR(64)   NOT NULL,
  source_row        INT           NOT NULL,
  serial_no         VARCHAR(32)            DEFAULT NULL,
  item_name         VARCHAR(128)  NOT NULL,
  category_name     VARCHAR(64)            DEFAULT NULL,
  inbound_date      VARCHAR(64)            DEFAULT NULL,
  location          VARCHAR(128)           DEFAULT NULL,
  supplier          VARCHAR(255)           DEFAULT NULL,
  unit              VARCHAR(32)            DEFAULT NULL,
  opening_qty       DECIMAL(18,3) NOT NULL DEFAULT 0,
  opening_price     DECIMAL(18,6) NOT NULL DEFAULT 0,
  opening_amount    DECIMAL(18,6) NOT NULL DEFAULT 0,
  purchase_qty      DECIMAL(18,3) NOT NULL DEFAULT 0,
  purchase_price    DECIMAL(18,6) NOT NULL DEFAULT 0,
  purchase_amount   DECIMAL(18,6) NOT NULL DEFAULT 0,
  issue_qty         DECIMAL(18,3) NOT NULL DEFAULT 0,
  issue_price       DECIMAL(18,6) NOT NULL DEFAULT 0,
  issue_amount      DECIMAL(18,6) NOT NULL DEFAULT 0,
  transfer_qty      DECIMAL(18,3) NOT NULL DEFAULT 0,
  transfer_price    DECIMAL(18,6) NOT NULL DEFAULT 0,
  transfer_amount   DECIMAL(18,6) NOT NULL DEFAULT 0,
  profit_loss_qty   DECIMAL(18,3) NOT NULL DEFAULT 0,
  profit_loss_price DECIMAL(18,6) NOT NULL DEFAULT 0,
  profit_loss_amount DECIMAL(18,6) NOT NULL DEFAULT 0,
  closing_qty       DECIMAL(18,3) NOT NULL DEFAULT 0,
  closing_price     DECIMAL(18,6) NOT NULL DEFAULT 0,
  closing_amount    DECIMAL(18,6) NOT NULL DEFAULT 0,
  create_time       DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time       DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_inv_ledger_source (source_key),
  KEY idx_inv_ledger_item (item_id),
  KEY idx_inv_ledger_period (period),
  KEY idx_inv_ledger_name (item_name)
) ENGINE=InnoDB COMMENT='用品进销存月报快照';

-- 供应商入库明细：逐条保存供应商送货原始行；可编辑字段由业务层校验，金额字段由系统重算。
CREATE TABLE inv_stock_inbound (
  id                       BIGINT        NOT NULL AUTO_INCREMENT,
  category_name            VARCHAR(64)            DEFAULT NULL,
  estimate_label           VARCHAR(64)            DEFAULT NULL,
  supplier_name            VARCHAR(255)  NOT NULL,
  inbound_date             DATE          NOT NULL,
  department_name          VARCHAR(64)            DEFAULT NULL,
  material_name            VARCHAR(128)  NOT NULL,
  spec                     VARCHAR(128)           DEFAULT NULL,
  unit                     VARCHAR(32)   NOT NULL,
  quantity                 DECIMAL(18,3) NOT NULL,
  tax_excluded_unit_price  DECIMAL(18,4) NOT NULL DEFAULT 0 COMMENT '送货单价/抵扣税单价',
  tax_excluded_amount      DECIMAL(18,2) NOT NULL DEFAULT 0 COMMENT '抵扣税金额',
  checker                  VARCHAR(64)            DEFAULT NULL,
  receiver                 VARCHAR(64)            DEFAULT NULL,
  tax_rate                 VARCHAR(32)   NOT NULL DEFAULT '普票',
  receipt_unit_price       DECIMAL(18,4) NOT NULL DEFAULT 0 COMMENT '送货单单价',
  tax_amount               DECIMAL(18,2) NOT NULL DEFAULT 0 COMMENT '税额',
  receipt_amount           DECIMAL(18,2) NOT NULL DEFAULT 0 COMMENT '送货单金额',
  inbound_no               VARCHAR(64)            DEFAULT NULL,
  invoice_type             VARCHAR(64)            DEFAULT NULL COMMENT '发票联',
  plan_no                  VARCHAR(64)            DEFAULT NULL,
  remark                   VARCHAR(255)           DEFAULT NULL,
  period                   VARCHAR(7)    NOT NULL,
  source_key               VARCHAR(160)  NOT NULL,
  source_sheet             VARCHAR(64)   NOT NULL,
  source_row               INT           NOT NULL,
  create_time              DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time              DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  update_by                VARCHAR(64)            DEFAULT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_inv_inbound_source (source_key),
  KEY idx_inv_inbound_date (inbound_date),
  KEY idx_inv_inbound_supplier (supplier_name),
  KEY idx_inv_inbound_material (material_name),
  KEY idx_inv_inbound_period (period)
) ENGINE=InnoDB COMMENT='供应商入库明细';

CREATE TABLE inv_stock_inbound_change_log (
  id             BIGINT       NOT NULL AUTO_INCREMENT,
  inbound_id     BIGINT       NOT NULL,
  material_name  VARCHAR(128) NOT NULL,
  operator       VARCHAR(64)  NOT NULL,
  changes_json   LONGTEXT     NOT NULL,
  create_time    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_inv_inbound_log (inbound_id, id)
) ENGINE=InnoDB COMMENT='供应商入库明细修改日志';

-- 安全库存告警记录
CREATE TABLE inv_alert_log (
  id              BIGINT       NOT NULL AUTO_INCREMENT,
  item_id         BIGINT       NOT NULL,
  item_name       VARCHAR(128) NOT NULL,
  quantity        DECIMAL(18,3) NOT NULL,
  safety_qty      DECIMAL(18,3) NOT NULL,
  mobile          VARCHAR(20)  NOT NULL,
  content         VARCHAR(512) NOT NULL,
  send_status     VARCHAR(16)  NOT NULL DEFAULT 'SUCCESS' COMMENT 'SUCCESS/FAIL',
  error_msg       VARCHAR(512)          DEFAULT NULL,
  create_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_inv_alert_item (item_id),
  KEY idx_inv_alert_time (create_time)
) ENGINE=InnoDB COMMENT='低库存短信告警日志';

-- 贵重品盘点
CREATE TABLE inv_check (
  id              BIGINT       NOT NULL AUTO_INCREMENT,
  check_no        VARCHAR(32)  NOT NULL,
  check_date      DATE         NOT NULL,
  status          VARCHAR(16)  NOT NULL DEFAULT 'DONE',
  remark          VARCHAR(255)          DEFAULT NULL,
  create_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  create_by       VARCHAR(64)           DEFAULT NULL,
  update_by       VARCHAR(64)           DEFAULT NULL,
  deleted         TINYINT      NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_inv_check_no (check_no),
  KEY idx_inv_check_date (check_date)
) ENGINE=InnoDB COMMENT='贵重品盘点单';

CREATE TABLE inv_check_line (
  id              BIGINT        NOT NULL AUTO_INCREMENT,
  check_id        BIGINT        NOT NULL,
  item_id         BIGINT        NOT NULL,
  item_name       VARCHAR(128)  NOT NULL,
  unit            VARCHAR(16)   NOT NULL,
  book_qty        DECIMAL(18,3) NOT NULL COMMENT '账面',
  actual_qty      DECIMAL(18,3) NOT NULL COMMENT '实盘',
  diff_qty        DECIMAL(18,3) NOT NULL COMMENT '实盘-账面',
  remark          VARCHAR(255)           DEFAULT NULL,
  create_time     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  deleted         TINYINT       NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_inv_cl_check (check_id),
  KEY idx_inv_cl_diff (diff_qty)
) ENGINE=InnoDB COMMENT='贵重品盘点明细';

-- -----------------------------------------------------------------------------
-- 五、初始化数据
-- -----------------------------------------------------------------------------

INSERT INTO sys_role (id, role_code, role_name, sort_no, remark) VALUES
(1, 'ADMIN', '管理员', 1, '系统管理、厨房申报审核、贵重标记'),
(2, 'WAREHOUSE', '仓管', 2, '库存入库/盘点/告警配置'),
(3, 'APPLICANT', '申领人', 3, '用品申领与本人记录'),
(4, 'BUYER', '采购', 4, '查看已通过的厨房申报、导出与追溯'),
(5, 'KITCHEN', '厨房员工', 5, '本岗位食材申报、退回修改与报损');

INSERT INTO sys_station (station_code, station_name, sort_no) VALUES
('HOT', '热厨', 1),
('STAFF', '员工餐', 2),
('COLD', '冷菜', 3),
('STEAM', '蒸箱', 4),
('TASTE', '试菜', 5),
('PASTRY', '点心', 6),
('TAKEOUT', '外卖（度假小厨）', 7),
('WEST', '西厨房', 8);

-- 默认密码均为 admin123（BCrypt，$2b$ 与 Spring Security 兼容）
INSERT INTO sys_user (id, username, password, real_name, mobile, status) VALUES
(1, 'admin', '$2b$10$RNI0LiUxm8.aMvQKERAKueWf.7CnxzRASlSCyJS82Dxn0/npSk5sm', '系统管理员', '13800000001', 1),
(2, 'warehouse', '$2b$10$RNI0LiUxm8.aMvQKERAKueWf.7CnxzRASlSCyJS82Dxn0/npSk5sm', '仓管员', '13800000002', 1),
(3, 'apply', '$2b$10$RNI0LiUxm8.aMvQKERAKueWf.7CnxzRASlSCyJS82Dxn0/npSk5sm', '申领员', '13800000003', 1);

INSERT INTO sys_user_role (user_id, role_id) VALUES
(1, 1), (2, 2), (3, 3);

INSERT INTO pur_collection_config (id, cutoff_time, updated_by) VALUES
(1, '16:00:00', '系统初始化');

INSERT INTO md_unit_convert (from_unit, to_unit, factor, remark) VALUES
('公斤', '斤', 2.000000, '需求确认：2斤=1公斤'),
('千克', '斤', 2.000000, '同公斤'),
('kg', '斤', 2.000000, '英文单位'),
('斤', '公斤', 0.500000, '反向');

-- 示例用品（可删）
INSERT INTO inv_item (item_name, kind, spec, unit, quantity, safety_qty, precious_flag, alert_mobile, remark) VALUES
('A4打印纸', 'OFFICE', '70g 500张/包', '包', 20, 5, 0, '13800000002', '办公示例'),
('垃圾袋', 'OFFICE', '大号', '卷', 8, 3, 0, '13800000002', '办公示例'),
('黑松露', 'KITCHEN', '罐装', '罐', 2, 2, 1, '13800000002', '贵重示例'),
('洗洁精', 'KITCHEN', '1.5L', '瓶', 12, 4, 0, '13800000002', '厨房物资示例');
