# Sumbrim

[English](README.md) · [简体中文](README.zh-CN.md)

Sumbrim is a personal finance application built with Java 21, Jakarta Servlet 6.1 and Tomcat 11. The `Controller`, `Model` and `DatabaseService` layers exchange monetary values as strings. Calculations use exact minor units and handle exchange rates separately at higher precision.

## Build and test

Run these commands from the repository root with Java 21, Maven, Node.js and Python 3.

```sh
mvn clean verify
node --test src/test/js/*.test.cjs
python3 -m unittest discover -s src/test/python
```

Maven builds `target/sumbrim.war` and writes results to `target/surefire-reports/`. The default Java tests use isolated H2 databases.

### Browser and script tests

- The Node.js tests cover the browser scripts. The Python suite tests the importers with synthetic inputs and checks the bundled inflation data.
- The optional browser test uses Playwright, Chromium, a loopback HTTP server, synthetic accounts and simulated API responses. Set `CHROME_PATH` to use an installed Chromium executable.

```sh
node src/test/js/finance-browser-smoke.cjs
```

### Optional MySQL checks

Use a disposable loopback instance to exercise MySQL Connector/J 26.10.0. See the test-only connection properties in [`IdRecoveryTest`](src/test/java/DatabaseService/IdRecoveryTest.java), [`CascadeDeletionTest`](src/test/java/DatabaseService/CascadeDeletionTest.java) and [`RequestIdentityIntegrationTest`](src/test/java/DatabaseService/RequestIdentityIntegrationTest.java). The [inflation tests](tools/inflation/README.md#offline-maintenance) use `SUMBRIM_INFLATION_TEST_MYSQL_PORT` and a separate disposable schema. See the [data model](docs/sharding-contract.md) for logical schemas and identity rules.

## Amounts and risk bands

[`Computing`](src/main/JavaWeb/Java/Model/Tools/Computing.java) normalizes money to two decimal places. One minor unit is `0.01`. Net assets are summed in each native currency before conversion. Each risk band follows the same rule. Conversion and proportional scaling round to the nearest minor unit, with ties away from zero. `percentage` returns zero when its denominator is zero.

In [`MoneyFinancialModelsTest`](src/test/java/MoneyFinancialModelsTest.java), a total of `1000.01` and a rate parameter of `21.0` give a low-risk minimum of `100.00`, a medium-risk maximum of `900.01` and a high-risk maximum of `300.00`. Each limit applies independently to the same total.

## Runtime configuration

To run the application, configure the database and deploy `target/sumbrim.war` to Tomcat 11. Keep the following settings outside the repository and deployment archive.

- `SUMBRIM_DB_URL`, `SUMBRIM_DB_USER`, `SUMBRIM_DB_PASSWORD`, or `SUMBRIM_DB_JNDI` for a configured DataSource.
- `SUMBRIM_SCHEMA_AUTO_INIT=false` in production. Apply schema changes with a maintenance identity before startup. The runtime identity needs `SELECT`, `INSERT`, `UPDATE` and `DELETE` on this application's schema only.
- `SUMBRIM_ADMIN_USER_IDS` as comma-separated `id:generation` bindings. `generation` is the immutable UUID in `USERS.GENERATION`.
- Optional read-only `SUMBRIM_API_KEYS` as semicolon-separated `id:generation:sha256hex` bindings. Generate a key with [`scripts/export_user_data.py`](scripts/export_user_data.py). Keep raw keys private.
- Only the European Central Bank (ECB) supplies exchange rates. Check on startup and hourly. Keep the dated ECB cache at `SUMBRIM_EXCHANGE_RATE_CACHE` (by default under Tomcat work) across releases. Failures retain the last verified ECB values and reference date. For information only.
- [Inflation verification](tools/inflation/README.md) checks the shared deadline at startup and reviews the full monthly history every 24 hours. Both servers coordinate a single run. Administrator edits and deletions take priority.

ECB reference data is converted from its EUR base into other bases and pairs; the interface and exported metadata must identify the ECB as the source and explain the conversion and any display rounding. The original data is available free from the ECB. If these data are included in documents sold to others, the [ECB website terms](https://www.ecb.europa.eu/services/using-our-site/disclaimer/html/index.en.html) require informing buyers that the original data is free before payment and whenever they access it.

Existing numeric-only administrator/API bindings deliberately fail closed. During a controlled migration, bind each existing configured user to its current generation after backfill. Do not automatically bind a recycled ID to a new person.

## Current two-host deployment and transactions

Both hosts run the same application and use Server 2's single production MySQL on private port 332. Server 1 connects through a restricted, host-key-verified SSH tunnel and JDBC TLS identity verification. The public entry on Server 1 serves static files and its server identity locally. Its [Sumbrim API relay](ops/cluster/sumbrim-relay/README.md) sends eligible dynamic requests to Server 2 over mutually authenticated HTTPS after the existing mobile-origin decision. The application on Server 2 executes the SQL locally and preserves logical ingress 1. Both entries enforce admission. Tomcat session replication remains enabled. The relay has no automatic request replay or database failover. If the shared MySQL is unavailable, database operations on both hosts stop; the site must not claim a second live copy or automatic database failover.

`transaction.backend=atomic` keeps the two logical finance schemas, shared transaction guard, identity generations, operation UUID and result in one InnoDB transaction on that one physical database. Concurrent modifications use revision and generation checks. A known rolled-back operation may follow the documented retry policy; for an unknown result retain the original operation ID and query its result before deciding whether to retry. Do not infer rollback from a timeout. Successful writes have single-database durability, not dual-node database confirmation. Each application JVM uses a bounded connection pool of at most four connections and a bounded 64-entry prepared-statement cache; these limits do not guarantee a specific latency under load.

For current operations and rebuild steps see local OneDrive `Linux_Server_*/README.md`. The checked-in `ops/single-database` directory contains the reviewed single-database backup, isolated restore and limited maintenance tools; follow their safety prerequisites and current receipts. A successful build or an encrypted backup alone is not proof of recovery.

### Interactive reads

The web client requests `compact: true` in the assets or transactions filter of `/pageData` and at the top level for overview. The response retains the ordered `items` and pagination metadata. Clients omitting this option also receive the legacy numbered fields. For deep pages the two-schema reader locates the split of the skipped rows by comparing sort keys with the same schema tie-break used in the final merge. A single nonempty schema can use the requested offset directly.

The client keeps up to eight recent asset and transaction bundles for 15 seconds in tab memory for back-and-forth navigation. The cache preserves the original revision, clears on session or financial data invalidation, and drops entries for other revisions when a read returns. The service worker only caches the public shell. When changing shell files, update both the HTML and worker asset versions and bump the shell cache key.

## Maintenance and migration

Stop incompatible application and import writers before migration. Keep a full database backup, the current WAR and the private Tomcat configuration on the owner’s local device, outside both production hosts. Restore the database backup into a separate database and verify original table counts, field hashes, associations and journal balance before applying changes to production.

Run the existing `DatabaseService.CreateAllTables` entry point with Java 21, the application classes and dependencies, the Servlet API and the maintenance database configuration. With Tomcat installed, run the command from the expanded WAR directory.

```sh
java -cp 'WEB-INF/classes:WEB-INF/lib/*:/opt/tomcat/lib/servlet-api.jar' DatabaseService.CreateAllTables
```

Use the actual Servlet API path on the target host. MySQL commits DDL implicitly. If a schema migration fails, keep writers stopped, inspect the database and either complete the idempotent migration or restore the validated backup. Changing `SUMBRIM_DB_URL` selects the isolated rehearsal database. Do not run this entry against production until rehearsal succeeds.

Startup inspects the two logical schemas on the shared database and rejects incompatible cascading foreign-key actions. Ledger schemas use non-cascading foreign keys and explicit child-first deletion. `CREATE TABLE IF NOT EXISTS` does not update existing constraints; rehearse and validate any necessary schema migration before changing production. This metadata check is not a backup or restore test.

The migration adds immutable record generations, explicit ID coordination/high-water metadata, compact recovery ranges for large historical gaps, and a nullable `CLOSED_ON` date on both asset tables. Apply the closing-date migration to both logical schemas before deploying archive-aware application code. Existing recorder tables retain explicit recycled IDs. `SetIds` reconciles every recyclable table on each startup; startup fails if consistency cannot be established. Allocation, insertion, deletion and recycling share the business transaction. Small recoverable gaps are restored to recorder tables; large gaps are represented as ranges without loading or inserting billions of integers.

Account deletion removes related transactions and complete paired transfers, reverses the surviving counterpart's balance, removes ledger children explicitly and recycles released integer IDs. Ambiguous historical transfers and corrupt ownership references require evidence-based repair. `POST /deleteUser` removes the authenticated user's data and invalidates that session.

## HTTP identity contract

Successful login/read responses expose `userGeneration`. Mutation requests send it in `X-Sumbrim-User-Generation`. List rows expose `generation`. Edits and deletions submit the captured value. Income and expense requests include `platformGeneration`. Transfers include `fromPlatformGeneration` and `toPlatformGeneration`. Selectors expose account generations. Missing/stale identities fail closed, so old pages cannot change a replacement row that reuses an integer ID. The UI and bank importers preserve the identities captured when data were selected.

Keep HTTPS, same-origin checks, Secure/HttpOnly cookies and the existing ten-minute session timeout. The reverse proxy must overwrite `Host` and forwarding headers. The application trusts forwarding only from loopback. Public registration remains controlled by the existing servlet policy. Lists default to 100 rows per page and enforce a server-side limit.

## Private data

The Python statement importers are organised by bank account under `src/main/Python`. Keep credentials, bank statements, private transaction payloads, checkpoints and database backups outside the source package. See the [importer list and private input requirements](src/main/Python/PRIVACY.md) and [inflation data maintenance](tools/inflation/README.md). The [July 2026 brand review](docs/legal-and-brand-review.md) records the project naming changes.

## Period performance

Open Financial Report after signing in. The purchasing-power estimate uses the account balances, transactions and inflation observations already recorded in Sumbrim. Previously saved period reports are available below it. See [Period performance](docs/period-performance.md) for the calculation basis.

## Identifier reuse

See [identifier reuse policy](docs/identifier-reuse.md) for the current safe numeric-ID scope, transaction and generation requirements, and identifiers that must not be recycled.

## Release and recovery

Keep the WAR name `sumbrim.war` and Maven version `current`. Record the Git commit, UTC deployment time and package digest. Keep the database and configuration in dated, off-host recovery copies. Check a restore in isolation before retiring a previous copy.
