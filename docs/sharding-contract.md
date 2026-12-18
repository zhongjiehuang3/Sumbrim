# Logical schemas and identity in Sumbrim

[English](sharding-contract.md) · [简体中文](sharding-contract.zh-CN.md)

Both application servers use one production MySQL instance on server 2. The `sumbrim` and `sumbrim_peer` schemas are logical databases on that instance. Their identifiers distinguish records with the same number in different schemas. They provide no information about physical placement or replica availability.

Server 1 uses an SSH tunnel with host-key verification and verifies the database's TLS identity through JDBC. The [API relay](../ops/cluster/sumbrim-relay/README.md) preserves server 1 as the authenticated entry when server 2 handles dynamic requests. Static files and entry identity stay local. Mobile selection still takes precedence.

Failed writes are never replayed on the other server. A database outage stops database operations through both entries. Tomcat replicates sessions only. It cannot take over a request or replicate the database.

## Identity and ownership

The primary user in `sumbrim.USERS` and its counterpart in `sumbrim_peer.USERS` share the same numeric ID and immutable generation.

| Object | Required identity |
| --- | --- |
| User, administrator binding or read-only API binding | Numeric user ID and generation |
| Record | Logical schema, table, numeric ID and generation |
| Account or transfer | Record identity and the generations of the accounts involved |

The application checks the authenticated user's generation, ownership and row generations before a change. Edits and deletions use the generations captured when the data was read. Missing, stale or ambiguous identities are rejected, so a request for a deleted row cannot affect its replacement.

## Transactions and recovery

A shared guard serialises protected transactions. A single physical InnoDB connection accesses both schemas. Identity checks, application changes, transaction state and operation results share one transaction, including cross-schema transfers and ledger effects. The data revision protects newer work against stale pages. Failures roll back changes. A successful commit confirms durability on the shared database only.

A change carries its original operation UUID and request identity. Submitting the same content with the same accepted ID may return the recorded result. Reusing the ID with different content is rejected. If a response is lost, a timeout occurs or the server returns HTTP 503, keep the original ID and query the authenticated result. The outcome may still be uncertain. Back up operation results and transaction state with the database and keep them during retries.

## Numeric ID reuse

The [identifier reuse audit](identifier-reuse.md) lists the six eligible tables, exclusions and implementation files. The following rules apply only to the reviewed paths.

1. At startup, reconcile the ID recorder, high-water mark and recovered gap ranges. Keep writes disabled if the state is inconsistent.
2. Under the allocator locks, check the lowest recorded or recovered candidate first. Reject IDs that exist or are referenced. The fallback uses the next ID above the current maximum. The allocator does not scan every unrecorded gap on each allocation.
3. Check the target table, declared foreign keys referencing it in the current schema and the known nullable ledger reference to `INCOME_AND_EXPENDITURE_DATA`. Review undocumented references separately and update these checks before changing relationships or reopening writes.
4. Return an ID to the pool only after removing the row and processing its dependencies in the same transaction. Assign a new immutable generation to the replacement. Account deletion must preserve ledger consistency and balanced transfer effects.

Do not reset sequences, renumber data or discard receipts to obtain smaller IDs. Schema changes and destructive tests require a separate maintenance plan, a verified recovery copy and isolated data. The current operations instructions are in the local OneDrive files matching `Linux_Server_*/README.md`.
