-- Apply after backend startup in a dedicated demo database.
-- Pass a database named hotel_demo or hotel_demo_* to the MySQL client.
SET NAMES utf8mb4 COLLATE utf8mb4_unicode_ci;
START TRANSACTION;
SET @demo = DATABASE() REGEXP '^hotel_demo(_[a-zA-Z0-9]+)*$';
SET @day = DATE(UTC_TIMESTAMP() + INTERVAL 8 HOUR);
SET @month = DATE_FORMAT(@day, '%Y-%m');
SET @actor = 'system-demo';
SET @supplier = '示例·江南鲜配';
SET @item = '示例·食品级一次性手套';
SET @delivery_no = CONCAT('DEMO-DH-', DATE_FORMAT(@day, '%Y%m%d'));
SET @apply_no = CONCAT('DEMO-SL-', DATE_FORMAT(@day, '%Y%m%d'));

INSERT INTO md_supplier (supplier_name, status, remark, create_by)
SELECT @supplier, 1, '演示供应商', @actor
WHERE @demo AND NOT EXISTS (SELECT 1 FROM md_supplier WHERE supplier_name=@supplier);

INSERT INTO pur_delivery (delivery_no, delivery_date, supplier_name, customer_name, total_amount,
                          status, confirmed_by, confirmed_at, remark, create_by)
SELECT @delivery_no, @day, @supplier, '度假酒店', 414.00,
       'CONFIRMED', @actor, NOW(), '演示单据 · 周末备餐', @actor
WHERE @demo AND NOT EXISTS (SELECT 1 FROM pur_delivery WHERE delivery_no=@delivery_no AND create_by=@actor);

SET @delivery = (SELECT MIN(id) FROM pur_delivery WHERE @demo AND delivery_no=@delivery_no AND create_by=@actor AND deleted=0);
INSERT INTO pur_delivery_line (delivery_id, line_no, product_name, unit, qty, unit_price, amount, match_type, remark_line)
SELECT @delivery, data.line_no, data.item_name, '公斤', data.qty, data.price, data.qty * data.price, 'EXTRA', '演示到货'
FROM (
    SELECT 1 AS line_no, '三文鱼' AS item_name, 4 AS qty, 78.00 AS price
    UNION ALL SELECT 2, '上海青', 12, 5.00
    UNION ALL SELECT 3, '西兰花', 7, 6.00
) data
WHERE @delivery IS NOT NULL AND NOT EXISTS (
    SELECT 1 FROM pur_delivery_line WHERE delivery_id=@delivery AND line_no=data.line_no
);

INSERT INTO pur_kitchen_alloc (biz_date, delivery_line_id, station_id, item_name, unit, alloc_qty, unit_price, amount, remark, create_by)
SELECT @day, l.id, s.id, l.product_name, l.unit, 6, l.unit_price, 6 * l.unit_price, '演示·员工午餐用菜', @actor
FROM pur_delivery_line l JOIN sys_station s ON s.station_code='STAFF' AND s.deleted=0
WHERE l.delivery_id=@delivery AND l.line_no=2 AND l.deleted=0
  AND NOT EXISTS (SELECT 1 FROM pur_kitchen_alloc WHERE delivery_line_id=l.id AND station_id=s.id);

INSERT INTO inv_item (item_name, kind, kind_name, spec, unit, quantity, safety_qty, remark, create_by)
SELECT @item, 'CUSTOM', '餐饮耗材', 'M码 100只/盒', '盒', 8, 12, '演示库存', @actor
WHERE @demo AND NOT EXISTS (SELECT 1 FROM inv_item WHERE item_name=@item AND create_by=@actor);

SET @item_id = (SELECT MIN(id) FROM inv_item WHERE @demo AND item_name=@item AND create_by=@actor AND deleted=0);
INSERT INTO inv_stock_txn (item_id, txn_type, qty, qty_before, qty_after, biz_no, remark, create_by)
SELECT @item_id, 'IN', 8, 0, 8, 'DEMO-STOCK-IN', '演示·供应商首批到货', @actor
WHERE @item_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM inv_stock_txn WHERE item_id=@item_id AND biz_no='DEMO-STOCK-IN');

INSERT INTO inv_stock_ledger (item_id, period, source_key, source_sheet, source_row, item_name, category_name, location, supplier, unit,
                              purchase_qty, purchase_price, purchase_amount, closing_qty, closing_price, closing_amount)
SELECT @item_id, @month, CONCAT('demo-gloves-', @month), '演示用品进销存', 1, @item, '餐饮耗材', '一楼备品仓 A-03', '示例·江南酒店用品', '盒',
       8, 24.00, 192.00, 8, 24.00, 192.00
WHERE @item_id IS NOT NULL
ON DUPLICATE KEY UPDATE source_key=inv_stock_ledger.source_key;

INSERT INTO inv_stock_inbound (category_name, supplier_name, inbound_date, department_name, material_name, spec, unit, quantity,
                               tax_excluded_unit_price, tax_excluded_amount, receipt_unit_price, receipt_amount, inbound_no, remark,
                               period, source_key, source_sheet, source_row, update_by)
SELECT '餐饮耗材', '示例·江南酒店用品', @day, '餐饮部', @item, 'M码 100只/盒', '盒', 8,
       24.00, 192.00, 24.00, 192.00, CONCAT('DEMO-RK-', DATE_FORMAT(@day, '%Y%m%d')), '演示·客房与餐饮耗材到货',
       @month, CONCAT('demo-inbound-', @day), '演示供应商入库明细', 1, @actor
WHERE @item_id IS NOT NULL
ON DUPLICATE KEY UPDATE source_key=inv_stock_inbound.source_key;

INSERT INTO inv_alert_log (item_id, item_name, quantity, safety_qty, mobile, content, send_status, error_msg)
SELECT @item_id, @item, 8, 12, '演示接收人', '演示·一次性手套库存低于安全值', 'FAIL', '演示记录，未发送短信'
WHERE @item_id IS NOT NULL AND NOT EXISTS (
    SELECT 1 FROM inv_alert_log WHERE item_id=@item_id AND mobile='演示接收人'
);

INSERT INTO inv_apply (apply_no, applicant_id, applicant_name, purpose, status, approval_status, remark, create_by)
SELECT @apply_no, u.id, u.real_name, '周末宴会开餐前补充手套', 'PENDING', 'PENDING', '演示申领', @actor
FROM sys_user u
WHERE @item_id IS NOT NULL AND u.username='apply' AND u.deleted=0 AND u.status=1
  AND NOT EXISTS (SELECT 1 FROM inv_apply WHERE apply_no=@apply_no);

SET @apply = (SELECT MIN(id) FROM inv_apply WHERE @demo AND apply_no=@apply_no AND create_by=@actor AND deleted=0);
INSERT INTO inv_apply_line (apply_id, item_id, item_name, unit, apply_qty)
SELECT @apply, @item_id, @item, '盒', 2
WHERE @apply IS NOT NULL AND NOT EXISTS (SELECT 1 FROM inv_apply_line WHERE apply_id=@apply);

SET @flow = CONCAT('demo-apply-', @day);
INSERT INTO inv_approval_flow (id, business_type, business_id, biz_no, title, applicant_id, applicant_name, reason, detail_json, status, created_at)
SELECT @flow, 'APPLY', a.id, a.apply_no, '演示·宴会耗材申领', a.applicant_id, a.applicant_name, a.purpose, JSON_ARRAY(CONCAT(@item, ' × 2 盒')), 'pending', a.create_time
FROM inv_apply a WHERE a.id=@apply AND NOT EXISTS (SELECT 1 FROM inv_approval_flow WHERE id=@flow);

INSERT INTO inv_approval_step (flow_id, step_no, node_name, approver_role, status)
SELECT @flow, 1, '管理员初审', 'ADMIN', 'pending' FROM inv_approval_flow f
WHERE @apply IS NOT NULL AND f.id=@flow AND NOT EXISTS (SELECT 1 FROM inv_approval_step WHERE flow_id=@flow AND step_no=1)
UNION ALL
SELECT @flow, 2, '采购复核', 'BUYER', 'pending' FROM inv_approval_flow f
WHERE @apply IS NOT NULL AND f.id=@flow AND NOT EXISTS (SELECT 1 FROM inv_approval_step WHERE flow_id=@flow AND step_no=2);

SET @emergency = CONCAT('demo-emergency-', @day);
SET @entry = CONCAT(@emergency, '-1');
SET @reason = '演示·晚宴临时加开两桌，需要补充鲈鱼';
INSERT INTO pur_req_entry (id, biz_date, station_name, category_name, item_name, quantity, unit, note, person_name,
                           account_id, status, submitted_at, history_json, emergency, emergency_flow_id)
SELECT @entry, @day, s.station_name, '水产', '大鲈鱼', 5, '斤', '晚宴备餐，整鱼', u.real_name,
       u.id, 'emergency_pending', NOW(), JSON_ARRAY(), 1, @emergency
FROM sys_user u JOIN sys_station s ON s.id=u.station_id AND s.deleted=0
WHERE @demo AND u.username='staff1' AND u.status=1 AND u.deleted=0
  AND NOT EXISTS (SELECT 1 FROM pur_req_entry WHERE id=@entry);

INSERT INTO pur_emergency_flow (id, biz_date, station_name, applicant_account_id, applicant_name,
                                reason, status, current_step, total_steps, created_at, items_json)
SELECT @emergency, e.biz_date, e.station_name, e.account_id, e.person_name,
       @reason, 'pending', 1, 2, e.submitted_at,
       JSON_ARRAY(JSON_OBJECT('id', e.id, 'category', e.category_name, 'itemName', e.item_name,
                              'quantity', e.quantity, 'unit', e.unit, 'note', e.note))
FROM pur_req_entry e WHERE @demo AND e.id=@entry AND e.deleted=0
  AND NOT EXISTS (SELECT 1 FROM pur_emergency_flow WHERE id=@emergency);

INSERT INTO pur_emergency_step (flow_id, step_no, node_name, approver_role)
SELECT @emergency, 1, '管理员初审', 'ADMIN' FROM pur_emergency_flow f
WHERE @demo AND f.id=@emergency AND NOT EXISTS (SELECT 1 FROM pur_emergency_step WHERE flow_id=@emergency AND step_no=1)
UNION ALL
SELECT @emergency, 2, '采购复核', 'BUYER' FROM pur_emergency_flow f
WHERE @demo AND f.id=@emergency AND NOT EXISTS (SELECT 1 FROM pur_emergency_step WHERE flow_id=@emergency AND step_no=2);

INSERT INTO pur_food_loss
 (id, record_type, demo, item_name, station_name, person_name, account_id, quantity, unit, reason, created_at)
SELECT CONCAT('demo-trace-', events.record_type, '-', DATE_FORMAT(@day, '%Y%m%d')), events.record_type, 1, marked.item_name,
       s.station_name, u.real_name, u.id, events.qty, '公斤', events.reason, NOW()
FROM pur_precious_name marked
JOIN sys_user u ON u.username='staff1' AND u.status=1 AND u.deleted=0
JOIN sys_station s ON s.id=u.station_id AND s.deleted=0
CROSS JOIN (
    SELECT 'USAGE' AS record_type, 0.800 AS qty, '演示·周末宴会三文鱼备餐' AS reason
    UNION ALL SELECT 'LOSS', 0.120, '演示·三文鱼切配修边'
) events
WHERE @demo AND marked.item_name='三文鱼'
ON DUPLICATE KEY UPDATE id=pur_food_loss.id;

COMMIT;
SELECT IF(@demo, '演示数据已准备', '跳过：当前数据库不是 hotel_demo 或 hotel_demo_*') AS result;
