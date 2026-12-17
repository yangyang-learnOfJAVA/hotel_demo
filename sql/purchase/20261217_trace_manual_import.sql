-- Additive only. No sample business records. Also packaged as a classpath migration.
CREATE TABLE IF NOT EXISTS pur_trace_import_batch (
    id VARCHAR(36) NOT NULL,
    file_name VARCHAR(255) NOT NULL,
    file_hash CHAR(64) NOT NULL,
    row_count INT NOT NULL,
    usage_excludes_losses TINYINT NOT NULL DEFAULT 0,
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    imported_by VARCHAR(64) NOT NULL,
    imported_account_id BIGINT NOT NULL,
    imported_at DATETIME NOT NULL,
    voided_by VARCHAR(64) NULL,
    voided_at DATETIME NULL,
    void_reason VARCHAR(500) NULL,
    PRIMARY KEY (id),
    KEY idx_trace_batch_time (imported_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS pur_trace_manual_event (
    id VARCHAR(36) NOT NULL,
    batch_id VARCHAR(36) NOT NULL,
    event_type VARCHAR(16) NOT NULL,
    occurred_at DATETIME NOT NULL,
    item_name VARCHAR(128) NOT NULL,
    department VARCHAR(64) NOT NULL,
    quantity DECIMAL(18,3) NOT NULL,
    unit VARCHAR(32) NOT NULL,
    actor VARCHAR(64) NOT NULL,
    source_no VARCHAR(64) NOT NULL,
    source_line VARCHAR(32) NOT NULL,
    remark VARCHAR(500) NOT NULL,
    active_key CHAR(64) NULL COMMENT 'Unique source event; cleared on batch void',
    opening_key CHAR(64) NULL COMMENT 'Unique active opening per timestamp/material/department/unit',
    PRIMARY KEY (id),
    UNIQUE KEY uk_trace_event_source (active_key),
    UNIQUE KEY uk_trace_opening (opening_key),
    KEY idx_trace_event_date (occurred_at),
    KEY idx_trace_event_batch (batch_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
