# Monthly inflation maintenance

[English](README.md) · [简体中文](README.zh-CN.md)

## Daily verification

Tomcat checks the shared deadline in the background at startup. A first or overdue check covers all months. Subsequent runs are due 24 hours after the previous start. If both servers stop, the next start catches up in one pass. An atomic receipt grants one server 15 minutes to complete. An expired worker cannot publish. Mobile compute nodes do not run this job. Downloads use fixed HTTPS origins with size and time limits outside any database transaction. Redirects are refused. Failures retain the last good observations and longer `Retry-After` delays are respected.

Store headline year-on-year rates on the 15th of the reference month. Derive US and Canadian rates from unadjusted official indices using the same month a year earlier and decimal half-up rounding to one place. Other current sources are ONS, Eurostat, Statistics Bureau of Japan via e-Stat files, Hong Kong C&SD, ABS and SingStat. Compare earlier segments against the corresponding BIS, e-Stat and ABS series. BIS translations are unofficial. No extra fee may be charged for BIS statistics. CNY from January 2008 and CHF from December 1983 receive local checks only. Automated sources with unresolved permissions and commercial charts are excluded. Open Sources & method for credits and terms. Recheck rights when datasets, terms or uses change.

Administrator access checks are unchanged. Manual mutations also record protected months. Keep unexplained initial conflicts, batches of more than 12 corrections per series, differences above two percentage points and changed values of magnitude 100% or higher for review. Preserve gaps, zero and negative rates. Failed verification rolls back the transaction. Only changes to business data advance the business revision.

Production uses the existing `CLUSTER_OPERATIONS` and `CLUSTER_RESULTS` tables under `system:inflation:v1`. Receipts include provenance, digest, source publication date when available, verification time, before and after values and manual protection ranges. Retain these with the series. `CreateAllTables` supplies `INFLATION_SYNC_LOG` in isolated validation databases. Inspect the in-app status and Tomcat messages containing `Sumbrim inflation` for deferred sources. Reconcile manual overrides before using the offline maintenance tool below.

## Offline maintenance

This tool merges monthly observations from statistical agencies and documented historical series. See [source coverage and caveats](data/SOURCE_NOTES.md). Values are monthly headline **year-on-year percentages**, with reference months normalized to their 15th day. EUR uses headline HICP. Values are exact decimals with at most two decimal places. Zero and negative inflation are valid.

The importer preserves existing observations outside the supplied source months. A source observation replaces a conflicting existing value for that same currency and month, and the dry-run report lists both values. If old rows disagree with one another for a month, the importer resolves them only when the supplied verified source explicitly covers that month and separately reports every old value. Conflicting old months outside source coverage stop the operation. Missing months are not invented or carried forward. Only adjacent known months with identical values are combined. `OBSERVED_THROUGH` preserves the final month of each combined interval. Existing rows without that field count only as observations of their own month.

### Connection and dry run

Use Python 3.10+ with PyMySQL installed. Supply `SUMBRIM_DB_URL` (for example `jdbc:mysql://localhost:3306/sumbrim`) and `SUMBRIM_DB_USER` through the maintenance environment, or specify `--database`, `--db-user`, and `--socket` explicitly. The password is requested securely when neither `SUMBRIM_MIGRATION_PASSWORD` nor `SUMBRIM_DB_PASSWORD` is set. `--prompt-password` always requests it interactively and ignores both password environment variables. Do not put credentials into the URL, command line, source code, or output files. The application runtime identity can retain DML-only privileges. Migration uses a separate maintenance identity.

Run each command separately from the repository root. The default command runs in read-only mode.

```sh
python3 tools/inflation/import_inflation.py
```

The server maintenance identity can run the same check with its separately installed PyMySQL library and an interactive password prompt.

```sh
env PYTHONPATH=/root/sumbrim-maintenance-libs python3 tools/inflation/import_inflation.py --db-user root --database sumbrim --socket /var/run/mysqld/mysqld.sock --prompt-password
```

Replace the database name with the existing configured database if different. The password prompt is not echoed and contains no shell argument secret.

### Apply changes

Review source coverage, new months, conflicting old and source values, and final row counts. Stop incompatible application and import writers for the maintenance window.

Before applying, run the project's `DatabaseService.CreateAllTables` maintenance entry point against a backed-up database and allow its `SetIds` consistency check to finish. The importer requires the existing `OBSERVED_THROUGH` and immutable `GENERATION` columns, unique currency/date index, `INFLATION_SERIES_LOCK`, `ID_ALLOCATION_STATE`, and `ID_RECOVERY_RANGES`. It does not execute schema changes or migrate obsolete negative counters. `--maintenance` confirms that incompatible old application instances and importers are stopped.

```sh
python3 tools/inflation/import_inflation.py --apply --maintenance --backup-dir /root/sumbrim-inflation-backups
```

`--apply` locks the atomic snapshot guard when present, then the inflation series and its allocator in application order. A changed import advances the guard and business revision together. A repeated identical import leaves both untouched.

Before any mutation, the importer writes and verifies an exclusive mode-`0600` backup of the locked inflation rows (including generations), explicit recycle pool, allocation high-water state, and recovery ranges.

The importer updates only changed intervals and explicitly deletes/recycles superseded starts. Existing currency/start identities retain their ID and generation. New starts receive a fresh UUID generation and the smallest safe ID from the explicit pool or recovery ranges. Only an empty pool permits the current `MAX(ID)+1`. Newly deleted IDs may be reused within that same transaction. It never replaces the entire table. Repeating an identical import leaves observations and identity metadata unchanged.

Data changes, ID claims, recycling, and high-water updates commit together after exact monthly read-back and active/reusable-ID checks. Backup, insertion, deletion, or verification failure rolls back the whole transaction. Declared references to removed inflation intervals stop the import instead of relying on foreign-key cascading deletes.

### Restore a backup

Keep the private backup outside the web application and source archive. Restore it in a separate maintenance window.

1. Stop all writers and acquire the same locks.
2. In one transaction, restore the saved rows with their original IDs and generations, the table's recorder, the allocation state and the recovery ranges.
3. Validate the restored monthly data and ID invariants before resuming writes.

Never restore only the observation rows while leaving the later recycle state in place. Retain the normal database backup for schema and full-database recovery. Never commit private backup files.

### Administrator edits

Administrator changes use the same series lock and preserve the interval rules. Adding an already covered month with the same rate is idempotent. A different rate returns `409` and requires editing/deleting the existing interval first. Editing a multi-month interval changes its entire rate while keeping its dates and currency. Changing either field returns `400`. Deleting a row deletes its full displayed interval. Adjacent identical known intervals merge automatically while gaps remain gaps.

### Offline checks

Run the offline builder to rebuild the source CSVs from the extracted observations and compare them with the archived chart.

```sh
python3 tools/inflation/data/build_dataset.py
```

Run the importer tests separately.

```sh
python3 -m unittest discover -s src/test/python -p test_inflation_import.py
```

The optional real-MySQL importer tests use only the disposable `sumbrim_inflation_import_test` schema on localhost with a passwordless local test root account. Prepare that schema with `DatabaseService.CreateAllTables`, then set `SUMBRIM_INFLATION_TEST_MYSQL_PORT` to the isolated test server's port when running the same test command. Without that explicit variable, the MySQL cases are skipped. Do not point the test runtime at a production MySQL instance.
