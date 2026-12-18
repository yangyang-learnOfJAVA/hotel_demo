# SQL

从 GitHub 新部署并保留历史申报、进销存月报和入库明细时，按[脱敏快照恢复说明](../docs/新部署恢复历史数据.md)操作。快照已包含表结构，不能与全量初始化脚本叠加使用。

业务表结构已按模块落成 SQL。全量初始化脚本为 [hotel_mgmt.sql](hotel_mgmt.sql)，空库可直接执行；已有业务库按下列增量脚本升级，保留存量数据。

- `system/` 用户、角色、岗位
- `masterdata/` 物料、供应商、单位
- `purchase/` 请配、送货、分发、成本查询不单独建宽表也可
- `inventory/` 库存、申领、告警接收人、盘点

已有库的追溯期初与实际使用导入使用增量脚本 [20261217_trace_manual_import.sql](purchase/20261217_trace_manual_import.sql)，创建两张追溯导入表。该脚本随后端打包，由启动初始化器幂等执行。

厨房分配和贵重食材登记的增量升级见 [厨房分配](purchase/20261217_kitchen_allocation.sql) 与 [贵重食材登记](purchase/20261217_precious_registration.sql)。应用启动时按需执行。

用品库存的本轮增量迁移见 [用品进销存月报](inventory/20261217_inventory_monthly_ledger.sql) 与 [用品审批和修改日志](inventory/20261217_inventory_approval_and_change_log.sql)。新表由后端 `InventorySchemaInitializer` 幂等创建。

供应商入库明细及修改日志的增量迁移见 [供应商入库明细](inventory/20261217_supplier_inbound_detail.sql)。新表同样由后端启动时幂等补建。

## 独立演示库

[workflow.sql](demo/workflow.sql) 为当天补充晚宴紧急食材审批、供应商送货样例和部门分配、用品库存与入库、进销存、告警和用品申领审批。现有开发样例提供角色、常规申报、贵重品账实和食材登记；告警样例用于页面展示，真实短信通道由配置接入。

1. 为演示单独准备空库，库名用 `hotel_demo` 或 `hotel_demo_*`，例如 `hotel_demo_training`。把初始化脚本中的数据库名改为演示库名，再初始化该空库。
2. 启动使用该库的开发后端，设置 `SPRING_DATASOURCE_URL` 指向演示库，按需设置连接账号。等启动完成后，将 `sql/demo/workflow.sql` 导入演示库。脚本检查当前库名，同日重复运行只补缺少的样例。
3. 如果演示后端使用另一端口，启动前端时用 `HOTEL_API_PROXY=http://127.0.0.1:18081 npm run dev` 指向对应地址。按角色切换可演示发起人、管理员初审、采购复核及仓管抄送。

开发配置使用 `HOTEL_DEMO_ENABLED=false` 可关闭厨房演示账号、样例申报、样例食材登记与用品库存盘点样例的自动初始化。该开关在其他配置默认为关闭。已写入的数据由相应数据库管理。
