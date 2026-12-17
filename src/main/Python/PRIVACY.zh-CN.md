# 报表导入数据

[English](PRIVACY.md) · [简体中文](PRIVACY.zh-CN.md)

Python 源代码是可发布的代码。银行对账单和交易有效负载是私有输入文件，绝不能提交到公共存储库。

| 帐户 | 导入脚本 | 投入 |
| --- | --- | --- |
| 中国邮政储蓄银行经常账户 | [import_income_expense.py (韩语)](psbc_current_account/import_income_expense.py) | 所有者提供的 XLS 语句通过 `--xls` |
| 汇丰在线奖金储蓄 | [import_hsbc_online_bonus_saver.py (韩语)](hsbc_online_bonus_saver/import_hsbc_online_bonus_saver.py) | 当地 `private_data.json` |
| 汇丰银行英国银行账户 | [import_hsbc_all_statements.py (韩语)](hsbc_uk_bank_account/import_hsbc_all_statements.py) | 当地 `private_data.json` |
| 劳埃德经典账户 | [import_lloyds_49_statements.py (韩语)](lloyds_classic_account/import_lloyds_49_statements.py) | 当地 `private_data.json` |

汇丰银行和劳埃德进口商 `private_data.json` 他们的源文件旁边。每个文件包含原始解码的JSON事务数组; SHA- 256 完整性检查保留在导入器中。这些私有文件被排除在源代码库和交付 ZIP 文件之外; 请在导入计算机上单独提供它们。它们包含银行交易详情，所以保留模式 `0600` 并安全地存储它们。公共结帐故意省略它们，并显示明确的缺失数据消息，而不是发送个人交易示例。

PDF、XLS、CSV、检查点、数据库快照和调节计划也不包括在内。`.gitignore` 发布时也必须检查所有可访问的提交、分支和标签，以查找之前嵌入的有效负载或凭据。

`reconcile_internal_transfers.py` 是只读的。它检查原始文件和可选的私有实时 JSONL 导出，然后生成匿名摘要和私有配对计划。它要求 `pypdf`. 相等的日期和数额本身永远不会确立内部转账。该计划保留不确定的案件供审查。

`scripts/migrate_ledger.py` 使用显式所有者 ID 和电子邮件，默认为试运行，并且在应用之前需要新的私有备份路径。它保留原始报表行和所有账户余额。对转账产生相等的借方和贷方账簿数额； 原始金额仍可用于货币调节。费用是单独的外部支出记录。保留零值历史行，不进行制造货币分录。
