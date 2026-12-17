# SQL

业务表结构在实现阶段再提交，按模块分文件：

- `system/` 用户、角色、岗位
- `masterdata/` 物料、供应商、单位
- `purchase/` 请配、送货、分发、成本查询不单独建宽表也可
- `inventory/` 库存、申领、告警接收人、盘点

当前仅 Docker 初始化空库 `hotel_mgmt`。

已有库的追溯期初与实际使用导入使用增量脚本 [20261217_trace_manual_import.sql](purchase/20261217_trace_manual_import.sql)，只创建两张追溯导入表。该脚本随后端打包，由启动初始化器幂等执行。已有业务库不要重新执行全量 `hotel_mgmt.sql`。

厨房分配和贵重食材登记的增量升级见 [厨房分配](purchase/20261217_kitchen_allocation.sql) 与 [贵重食材登记](purchase/20261217_precious_registration.sql)。应用启动时按需执行。
