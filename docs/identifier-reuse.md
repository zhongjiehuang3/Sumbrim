# Sumbrim identifier reuse audit

[English](identifier-reuse.md) · [简体中文](identifier-reuse.zh-CN.md)

## Scope

The allocator covers six business tables.

- `USERS`
- `ALL_INVESTMENT_ASSETS`
- `ALL_NON_INVESTMENT_ASSETS`
- `ANNUAL_INFLATION_RATES_IN_VARIOUS_CURRENCIES`
- `BASIC_VARIABLES_AND_DATA`
- `INCOME_AND_EXPENDITURE_DATA`

The source review found no further independent numeric business ID suitable for this allocator. The review proposed no new allocator, migration, renumbering or account-deletion API.

## Safeguards and limits

The [identity contract](sharding-contract.md) describes generation, ownership, revision and transaction checks. Allocation state, dependent changes, the affected row and the operation result must commit together. Use the original operation UUID to resolve an uncertain response.

The allocator checks visible foreign keys in the current schema and the known ledger reference. Hidden cross-schema links, JSON content, exported reports, external clients and historical snapshots need separate review. Before extending the allowlist or changing relationships, inventory the live metadata and external references, update the safeguards and test them on an isolated copy. Never edit recorder tables by hand to obtain smaller IDs.

## Excluded identifiers

- `LEDGER_JOURNALS.ID` is a UUID. `LEDGER_ENTRIES` uses `(JOURNAL_ID, LINE_NUMBER)`. The line number is local to a journal. Preserve journal history and line order.
- `CLUSTER_ATOMIC_GUARD.ID` and `CLUSTER_ATOMIC_CONFIG.ID` identify singleton protocol records. Revisions and guard versions track transaction state and must never be reset for reuse.
- `ID_RECORDER_*`, `ID_ALLOCATION_STATE` and `ID_RECOVERY_RANGES` hold allocator state. `LOGIN_LIMITS` and `LOGIN_STATUS_LIMITS` use client keys for security limits.
- Login attempts, operations, results, receipts and historical coordinator decisions identify authentication, recovery or transaction history. Preserve their UUIDs and generations.

## Evidence

The operator reported six application schemas and 97 base tables. The inventory included six allocator state rows and the related pool tables. Neither the source review nor the isolated restore independently established trigger status. The inventory cannot rule out external references or references without foreign keys. This read-only review changed no business data, deployed no mechanism and ran no new fault tests.

## Related sources

[Logical schemas and identity contract](sharding-contract.md)

- [`SetIds.java`](../src/main/JavaWeb/Java/DatabaseService/SetIds.java)
- [`DatabaseInit.java`](../src/main/JavaWeb/Java/DatabaseService/DatabaseInit.java)
- [`CreateAllTables.java`](../src/main/JavaWeb/Java/DatabaseService/CreateAllTables.java)
- [`RequestIdentity.java`](../src/main/JavaWeb/Java/DatabaseService/RequestIdentity.java)
- [`AtomicFinanceTransactions.java`](../src/main/JavaWeb/Java/DatabaseService/AtomicFinanceTransactions.java)
- [`Ledger.java`](../src/main/JavaWeb/Java/DatabaseService/Model/Controller/IncomeAndExpenditureData/Ledger.java)
- [`finance-atomic-schema.sql`](../sql/finance-atomic-schema.sql)
- [`finance-atomic-login-schema.sql`](../sql/finance-atomic-login-schema.sql)
- [`finance-schema.sql`](../ops/cluster/finance-schema.sql)

The historical XA code does not establish that the current single-database deployment uses XA.
