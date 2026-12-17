# SQL

业务表结构在实现阶段再提交，按模块分文件：

- `system/` 用户、角色、岗位
- `masterdata/` 物料、供应商、单位
- `purchase/` 请配、送货、分发、成本查询不单独建宽表也可
- `inventory/` 库存、申领、告警接收人、盘点

当前仅 Docker 初始化空库 `hotel_mgmt`。
