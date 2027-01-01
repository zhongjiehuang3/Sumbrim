# 银行账单导入数据

<a name="报表导入数据"></a>

[English](PRIVACY.md) · [简体中文](PRIVACY.zh-CN.md)

Python 脚本可以公开。银行账单和交易明细属于私有输入，禁止提交到仓库。

## 导入脚本与输入文件

| 账户 | 导入脚本 | 输入文件 |
| --- | --- | --- |
| 中国邮政储蓄银行活期账户 | [`import_income_expense.py`](psbc_current_account/import_income_expense.py) | 通过 `--xls` 指定账户持有人提供的 XLS 账单 |
| HSBC Online Bonus Saver | [`import_hsbc_online_bonus_saver.py`](hsbc_online_bonus_saver/import_hsbc_online_bonus_saver.py) | 本机的 `private_data.json` |
| HSBC UK Bank Account | [`import_hsbc_all_statements.py`](hsbc_uk_bank_account/import_hsbc_all_statements.py) | 本机的 `private_data.json` |
| Lloyds Classic Account | [`import_lloyds_49_statements.py`](lloyds_classic_account/import_lloyds_49_statements.py) | 本机的 `private_data.json` |

HSBC 和 Lloyds 导入器从各自的脚本目录读取 `private_data.json`。每个文件保存解码后的原始 JSON 交易数组。导入器会校验文件的 SHA-256 摘要，缺少文件时会提示数据缺失。

## 私有文件

在执行导入的机器上单独提供这些文件，权限保持为 `0600`。源码仓库和交付 ZIP 均应排除这些文件，以及 PDF、XLS 和 CSV 账单、检查点、数据库快照和对账计划。

将路径加入 `.gitignore` 后，早期提交仍会保留。发布前应检查所有可达的提交、分支和标签，确认其中没有交易明细或凭据。

## 内部转账核对

[`reconcile_internal_transfers.py`](reconcile_internal_transfers.py) 只读核对原始文件和可选的私有 JSONL 导出文件，不改动账本。脚本依赖 `pypdf`，会生成匿名摘要和私有配对计划。仅凭日期和金额相同无法认定内部转账，存疑的候选记录会留待人工复核。

[`scripts/migrate_ledger.py`](../../../scripts/migrate_ledger.py) 要求明确指定账户持有人的 ID 和邮箱。脚本默认试运行，实际写入前必须指定新的私有备份路径。

- 保留原始账单记录和所有账户余额。
- 配对转账的记账币种借贷金额相等，同时保留原币金额供对账。
- 手续费单独记为外部支出。金额为零的历史记录仍保留在账单中，不生成资金分录。
