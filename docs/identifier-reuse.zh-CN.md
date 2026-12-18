# Sumbrim 标识符复用审计

[English](identifier-reuse.md) · [简体中文](identifier-reuse.zh-CN.md)

## 适用范围

分配器覆盖以下 6 张业务表。

- `USERS`
- `ALL_INVESTMENT_ASSETS`
- `ALL_NON_INVESTMENT_ASSETS`
- `ANNUAL_INFLATION_RATES_IN_VARIOUS_CURRENCIES`
- `BASIC_VARIABLES_AND_DATA`
- `INCOME_AND_EXPENDITURE_DATA`

源码审计未发现其他可安全纳入该分配器的独立数字业务 ID。本次审计未提出新增分配器、迁移数据库、重新编号或增加账户删除接口的方案。

## 保护措施与限制

[身份约定](sharding-contract.zh-CN.md)说明代次、归属、修订号和事务检查。分配器状态、依赖项变更、受影响的记录和操作结果必须一并提交。响应结果不明时，使用原操作 UUID 查询。

分配器检查当前逻辑库可见的外键和已知的账本引用。数据库账户不可见的跨库关系、JSON 内容、导出报表、外部客户端和历史快照均需单独审核。扩大允许范围或变更表关系前，管理员需核对实际元数据和外部引用，更新保护措施并在隔离副本上验证。不可手工修改分配器记录表以取得更小的 ID。

## 排除的标识符

- `LEDGER_JOURNALS.ID` 使用 UUID。`LEDGER_ENTRIES` 以 `(JOURNAL_ID, LINE_NUMBER)` 为标识。行号仅在所属日记账内有效，必须保留历史和行序。
- `CLUSTER_ATOMIC_GUARD.ID` 和 `CLUSTER_ATOMIC_CONFIG.ID` 标识协议中的单例记录。修订号和保护版本用于跟踪事务状态，不可重置后复用。
- `ID_RECORDER_*`、`ID_ALLOCATION_STATE` 和 `ID_RECOVERY_RANGES` 保存分配器状态。`LOGIN_LIMITS` 和 `LOGIN_STATUS_LIMITS` 使用客户端标识执行安全限制。
- 登录尝试、操作、结果、回执和历史协调器决策用于记录身份验证、恢复或事务历史，必须保留其 UUID 和代次。

## 审计依据

运维人员提供的清单涵盖 6 个应用逻辑库和 97 张基本表，包含 6 条分配器状态记录及相关的分配池表。源码审计和隔离恢复均未独立确认触发器状态，清单也无法排除外部引用或未声明外键的引用。本次只读审计未修改业务数据、部署新机制或新增故障测试。

## 相关源码

[逻辑库和身份约定](sharding-contract.zh-CN.md)

- [`SetIds.java`](../src/main/JavaWeb/Java/DatabaseService/SetIds.java)
- [`DatabaseInit.java`](../src/main/JavaWeb/Java/DatabaseService/DatabaseInit.java)
- [`CreateAllTables.java`](../src/main/JavaWeb/Java/DatabaseService/CreateAllTables.java)
- [`RequestIdentity.java`](../src/main/JavaWeb/Java/DatabaseService/RequestIdentity.java)
- [`AtomicFinanceTransactions.java`](../src/main/JavaWeb/Java/DatabaseService/AtomicFinanceTransactions.java)
- [`Ledger.java`](../src/main/JavaWeb/Java/DatabaseService/Model/Controller/IncomeAndExpenditureData/Ledger.java)
- [`finance-atomic-schema.sql`](../sql/finance-atomic-schema.sql)
- [`finance-atomic-login-schema.sql`](../sql/finance-atomic-login-schema.sql)
- [`finance-schema.sql`](../ops/cluster/finance-schema.sql)

历史 XA 代码不能证明当前单库部署使用了 XA。
