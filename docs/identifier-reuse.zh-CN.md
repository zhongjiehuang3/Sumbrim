# 标识符重用:当前范围和审计

[English](identifier-reuse.md) · [简体中文](identifier-reuse.zh-CN.md)

## 决定

现有实施涵盖六个业务表: `USERS`, `ALL_INVESTMENT_ASSETS`, `ALL_NON_INVESTMENT_ASSETS`, `ANNUAL_INFLATION_RATES_IN_VARIOUS_CURRENCIES`, `BASIC_VARIABLES_AND_DATA`, 并 `INCOME_AND_EXPENDITURE_DATA`. 来源审计发现 **没有可安全添加到此分配器的额外独立数字业务表 ID**. 此次审计没有提出任何额外的分配器、模式迁移、标识符重新编号或帐户删除 API。

## 如何保护现有范围

sumbrim 使用一个具有两个逻辑模式的生产 MySQL 实例， `sumbrim` 以及 `sumbrim_peer`; 记录标识是根据配置的逻辑模式进行评估的，包括表、数字 ID 和不可变生成。重用整数只能识别新生成的新记录。账户、记录、所有权和生成检查拒绝过时的请求； 单独的数字 ID 并不是权威。共享原子事务保护、分配器锁定和数据修订检查将受影响的突变序列化并加以保护。受影响的行、其依赖的工作、分配器状态和操作结果必须一起提交; 回滚不能留下部分重用。未知响应使用原始操作 UUID 解析，而不是通过发明新的操作 ID 或假设回滚来解析。

在审查的实施情况中，调节使用记录器/高潮/差距范围状态； 候选重用检查现有行、当前模式中可见的声明的导出外键，以及收入/支出记录的已知分类账记录参考。分配器并不证明每个未建模引用的缺失:对其 DB 帐户不可见的交叉架构链接、嵌入 JSON 中的数据、导出的报告、外部客户端和历史快照需要自己进行审查。特别是，在管理员清单了完整的实时元数据和应用程序/外部引用、根据需要更新了保护并在隔离副本上进行了测试之前，不要扩展允许列表或更改关系。不要重置序列、手动编辑记录器表、重新编号行或丢弃收据以强制更小的 ID。

## 为什么剩余的 ID 不是新候选 ID

- `LEDGER_JOURNALS.ID` 是一种日志 UUID。`LEDGER_ENTRIES` 用途 `(JOURNAL_ID, LINE_NUMBER)`; 行号是其日志的本地编号，并且可能已经出现在另一个日志中。它是分类账历史的一部分，不得在全球范围内进行回收或重新排序。
- `CLUSTER_ATOMIC_GUARD.ID` 以及 `CLUSTER_ATOMIC_CONFIG.ID` 是单元协议标记。修订和保护版本跟踪交易状态而不是免费标识符; 不能重置以供重复使用。
- `ID_RECORDER_*`, `ID_ALLOCATION_STATE` 以及 `ID_RECOVERY_RANGES` 是现有分配者的会计记录，而不是独立的业务实体重新编号。`LOGIN_LIMITS` 以及 `LOGIN_STATUS_LIMITS` 使用客户端相关的密钥来设置安全限制，而不是一次性的数字序列。
- 登录尝试、操作、结果和收据标识符用于识别身份验证或交易历史记录以及未知结果调节。他们的 UUID 和代码不能被循环使用。旧的交易/协调员决定标识符同样是恢复身份(如果存在)； 不要仅仅为了减少数量而删除它们。

## 证据和界限

运营商报告的当前服务器清单涵盖六个应用程序架构和 97 基表，并观察到六个分配器状态行/池表。触发状态未由此源审计或孤立还原独立确定。这是上下文库存，而不是证明任意的外部或非FK引用不存在。此文档是只读代码审计; 它没有改变业务数据，部署新的机制或进行新的故障测试。

相对于 `Sumbrim`: `docs/SHARDING_CONTRACT.md`; `src/main/JavaWeb/Java/DatabaseService/SetIds.java`, `DatabaseInit.java`, `CreateAllTables.java`, `RequestIdentity.java`, `AtomicFinanceTransactions.java`; `src/main/JavaWeb/Java/DatabaseService/Model/Controller/IncomeAndExpenditureData/Ledger.java`; `sql/finance-atomic-schema.sql`, `sql/finance-atomic-login-schema.sql`; 以及 `ops/cluster/finance-schema.sql`. 历史 XA 代码并不证明当前单个数据库部署使用 XA。
