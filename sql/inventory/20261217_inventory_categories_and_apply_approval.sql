-- Additive migration. No item records or stock quantities are changed.
ALTER TABLE inv_item
  MODIFY COLUMN kind VARCHAR(32) NOT NULL DEFAULT 'KITCHEN' COMMENT 'KITCHEN/OFFICE/CUSTOM',
  ADD COLUMN kind_name VARCHAR(32) NULL COMMENT '自定义用品分类名称';

ALTER TABLE inv_apply
  MODIFY COLUMN status VARCHAR(16) NOT NULL DEFAULT 'APPROVED'
    COMMENT 'PENDING待审批 APPROVED已通过 REJECTED已退回 DONE历史已完成',
  ADD COLUMN approval_status VARCHAR(16) NOT NULL DEFAULT 'APPROVED' COMMENT '申领本地审批状态',
  ADD COLUMN approved_by VARCHAR(64) NULL,
  ADD COLUMN approved_at DATETIME NULL,
  ADD COLUMN review_remark VARCHAR(255) NULL;

-- Existing DONE applications had already reduced inventory; keep them approved and completed.
UPDATE inv_apply
SET approval_status='APPROVED'
WHERE status='DONE' AND approval_status <> 'APPROVED';
