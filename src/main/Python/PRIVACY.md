# Statement import data

[English](PRIVACY.md) · [简体中文](PRIVACY.zh-CN.md)

The Python scripts can be published. Keep bank statements and transaction data private and out of the repository.

## Importers and inputs

| Account | Import script | Input |
| --- | --- | --- |
| Postal Savings Bank of China current account | [`import_income_expense.py`](psbc_current_account/import_income_expense.py) | Owner-supplied XLS statement passed with `--xls` |
| HSBC Online Bonus Saver | [`import_hsbc_online_bonus_saver.py`](hsbc_online_bonus_saver/import_hsbc_online_bonus_saver.py) | Local `private_data.json` |
| HSBC UK Bank Account | [`import_hsbc_all_statements.py`](hsbc_uk_bank_account/import_hsbc_all_statements.py) | Local `private_data.json` |
| Lloyds Classic Account | [`import_lloyds_49_statements.py`](lloyds_classic_account/import_lloyds_49_statements.py) | Local `private_data.json` |

The HSBC and Lloyds importers read `private_data.json` beside the corresponding script. Each file contains the original decoded JSON array of transactions. The importer checks its SHA-256 digest and reports missing data if the file is absent.

## Private files

Supply the files separately on the importing machine and keep permissions at `0600`. Exclude them from the repository and delivery ZIP along with PDF, XLS and CSV statements, checkpoints, database snapshots and reconciliation plans.

Adding a path to `.gitignore` leaves earlier commits intact. Before publication, check all reachable commits, branches and tags for embedded transaction data or credentials.

## Transfer reconciliation

[`reconcile_internal_transfers.py`](reconcile_internal_transfers.py) reads the original files and an optional private JSONL export without changing the ledger. It requires `pypdf` and writes an anonymised summary and a private pairing plan. Matching dates and amounts alone cannot establish an internal transfer. The plan keeps uncertain pairs for review.

[`scripts/migrate_ledger.py`](../../../scripts/migrate_ledger.py) requires the owner's ID and email. It defaults to a dry run and requires a new private backup path before applying changes.

- Original statement rows and account balances are preserved.
- Paired transfers have equal book debits and credits. Native amounts remain available for reconciliation.
- Fees remain separate external expenses. Zero-value historical rows remain in the statement without creating monetary postings.
