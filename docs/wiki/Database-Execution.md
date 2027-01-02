# Database Platform & Execution (Phases 2–6)

Mind keeps database execution decoupled from `editor.core` and `app` UI across dedicated `database/*` Gradle modules:

- **`:database:api`** (`com.mysteriouszero.mind.database.api`) — `DatabaseExecutor`, `SqlExecutor`, `CommandExecutor`, `ConnectionTestProvider`, `DatabaseDriver`, capability interfaces, and shared models.
- **`:database:common`** (`com.mysteriouszero.mind.database.common`) — `SqlStatementSplitter`, `DataExchange`, `JsonCodec`, `CreateIndexSqlBuilder`, `SystemOrCustomCaSslSocketFactory`, `HttpTlsHelper`, and `SocketTlsHelper`.
- **`:database:runtime`** (`com.mysteriouszero.mind.database.runtime`) — `DatabaseDriverRegistry`, `JdbcRelationalExecutor`, `RespClient` / `RespKeyValueExecutor`, and `CqlClient` / `CqlWideColumnExecutor`.
- **`:database:drivers:sqlite`** (`com.mysteriouszero.mind.database.drivers.sqlite`) — `SqliteExecutor` (`SqliteDriver`) and `SqliteRowIdentity` for local/in-memory SQLite.
- **`:database:drivers:postgresql`** (`com.mysteriouszero.mind.database.drivers.postgresql`) — `PostgresDriver`.
- **`:database:drivers:mysql`** (`com.mysteriouszero.mind.database.drivers.mysql`) & **`:database:drivers:mariadb`** (`com.mysteriouszero.mind.database.drivers.mariadb`) — `MysqlDriver` and `MariadbDriver`.
- **`:database:drivers:couchdb`** (`com.mysteriouszero.mind.database.drivers.couchdb`) — `CouchdbDriver` (HTTP/HTTPS JSON REST API).
- **`:database:drivers:clickhouse`** (`com.mysteriouszero.mind.database.drivers.clickhouse`) — `ClickhouseDriver` (HTTP(S) `FORMAT JSONCompact` SQL API).
- **`:database:drivers:redis`** (`com.mysteriouszero.mind.database.drivers.redis`) & **`:database:drivers:valkey`** (`com.mysteriouszero.mind.database.drivers.valkey`) — `RedisDriver` and `ValkeyDriver` (pure-Kotlin RESP2/RESP3 over TCP/TLS).
- **`:database:drivers:cassandra`** (`com.mysteriouszero.mind.database.drivers.cassandra`) & **`:database:drivers:scylladb`** (`com.mysteriouszero.mind.database.drivers.scylladb`) — `CassandraDriver` and `ScyllaDbDriver` (pure-Kotlin CQL Binary Protocol v4 over TCP/TLS).
- **`:database:drivers:mongodb`** (`com.mysteriouszero.mind.database.drivers.mongodb`) — `MongoDriver` (pure-Kotlin `OP_MSG` + BSON + SCRAM-SHA-256 over TCP/TLS).

## Platform & Driver Boundary

- **`DatabaseExecutor` & `DatabaseDriver`**: Engine-agnostic session and driver contracts (`DatabaseEngine`, `DatabaseCapabilities`, `ConnectionConfig`, `DatabaseDriverRegistry`) so future SQL and NoSQL drivers can coexist without forcing non-relational engines into `SqlExecutor`.
- **`DatabaseMetadataProvider`**: Optional metadata capability (`listObjects()` and `describeObject()` returning `DatabaseObject` / `DatabaseObjectDetails`).
- **`DatabaseIndexProvider` & `DatabaseIndexManager`**: Optional capabilities for listing structured index metadata (`DatabaseIndexInfo` with parent table, columns, uniqueness, origin, partial flag, and `definitionSql`) and creating/dropping indexes (`CreateIndexRequest`).
- **`DatabaseDiagramProvider`**: Optional capability for relational/schema-graph drivers returning `SchemaDiagram` (`SchemaTableNode`s with stable `entityId`s and FK-derived `SchemaRelationship`s with cardinality and optional/mandatory participation).
- **`DatabaseDataProvider`**: Optional capability for browsing (`browseObject()`) and mutating (`insertRecord()`, `updateRecord()`, `deleteRecord()`, and transactional `insertRecords()`) records/documents with `RecordKey` and `DataValue`.
- **`SqlExecutor` & `QueryResult`**: SQL execution boundary returning `QueryResult.Rows` (`CellValue.Null`, `Integer`, `Real`, `Text`, `Blob`), `QueryResult.Update`, or `QueryResult.Error` (`statementStartOffset`, optional `errorOffset`, and `durationMs` without fabricating character offsets SQLite does not provide).

## SQLite Reference Driver Behavior

- **`SqlStatementSplitter`**: Pure-Kotlin script splitter that ignores semicolons inside `'strings'`, `"escaped""identifiers"`, `` `escaped``ticks` ``, `[brackets]`, `--` line comments, `/* ... */` block comments, and `CREATE TRIGGER ... BEGIN ... END` bodies. Also provides `classifyExecution()` (handling `WITH ... SELECT/INSERT/UPDATE/DELETE` and `RETURNING` clauses), `findDestructiveReasons()` (per-depth `DELETE`/`UPDATE` `WHERE` tracking including data-modifying CTEs), `extractParameterNames()`, and typed `bindParameters()`.
- **Automatic Transaction Policy (`SqliteExecutor`)**: Multi-statement scripts are wrapped in an implicit transaction **only** when every statement is transaction-compatible. Scripts containing `VACUUM`, `PRAGMA`, `ATTACH`, `DETACH`, or explicit transaction control (`BEGIN`, `COMMIT`, `END`, `ROLLBACK`, `SAVEPOINT`, `RELEASE`) run without an implicit wrapper transaction.
- **Cancellation & Rollback**: `SqliteExecutor` runs on `Dispatchers.IO` with a `Mutex` and `CancellationSignal`, rolling back implicit transactions (and unclosed explicit transactions opened in a failing/cancelled script) on error or cancellation.
- **`DatabaseSession` & `QueryResultsPanel`**: Guards against stale results via monotonic `executionGeneration`, cancels active `CancellationSignal` on `close()`, prompts for typed parameters (`ParameterInputDialog`), supports multi-statement `<` / `>` result navigation, and lets users drag the results panel up to full screen (or toggle via its expand/restore button).

## Productivity Features (Phase 4)

- **Welcome Hub & User-Owned Database Files (`WelcomeScreen`, `RecentConnectionsRepository`)**: No default database is opened on launch and no internal app-private `.db` files are exposed; users create (**Connect**) or open (**Open**) `.db` files in device storage via Android Storage Access Framework (`CreateDocument` / `OpenDocument` with persistable URI permissions and checkpointed mirror sync) or start an `:memory:` scratchpad.
- **Query Library (`QueryLibraryRepository` & `QueryLibrarySheet`)**: File-backed atomic JSON persistence (`JsonCodec`) for query execution history (with consecutive-duplicate deduplication and 200-entry cap) and named saved queries, searchable and filterable by connection.
- **CSV / JSON Data Exchange (`DataExchange`)**: Pure-Kotlin strict RFC 4180 CSV and RFC 8259 JSON export/import with field-type coercion, wired to `QueryResultsPanel` (result export) and `DatabaseExplorerSheet` (table/view export and mutable table import via Android Storage Access Framework). Rejects inconsistent CSV row widths, malformed/unclosed quoting, empty headers, and unescaped JSON control characters.
  - **Null Policy (`CsvImportOptions`)**: Defaults to preserving empty cells (`""`) and literal `"NULL"` as text; empty-as-NULL and explicit NULL tokens (e.g. `\N`) are opt-in via the import options dialog.
  - **Transactional Import (`ImportAtomicityPolicy`)**: Defaults to `ATOMIC` (wrapping all inserts in a single SQLite transaction and rolling back on error), with an explicit `PARTIAL_BEST_EFFORT` option.
  - **BLOB Encoding**: `CellValue.Blob` values carrying raw bytes are exported losslessly without colliding with ordinary text (`{"$mindType":"blob","base64":"..."}` in JSON; `\B:<base64>` with `\T:` text escaping in CSV) and decoded back to `DataValue.Blob` on import (falling back to metadata placeholders only when a driver omits raw bytes).
- **Index Explorer & Management**: `DatabaseExplorerSheet` displays per-table indexes (`PRAGMA index_list` / `index_info` in SQLite), supports creating unique/composite/partial indexes (`CreateIndexDialog`), and requires confirmation before dropping indexes.
- **Interactive ER Diagrams (`ErdLayoutEngine`, `ErdLayoutRepository`, `ErdDiagramSheet`)**: Pure-Kotlin layout, `N:M` junction detection, and crow's-foot orthogonal routing (including self-referencing loops and multi-FK lane separation) paired with per-connection persisted entity positions, draggable cards, pinch/wheel zoom, pan, fit-to-screen, and auto/reset layout controls.

## Relational Driver Expansion (Phase 5)

- **Shared JDBC Relational Executor (`JdbcRelationalExecutor`)**: Implements `SqlExecutor`, `DatabaseMetadataProvider`, `DatabaseDataProvider`, `DatabaseIndexProvider`, `DatabaseIndexManager`, and `DatabaseDiagramProvider` behind `JdbcDialectConfig` for **PostgreSQL** (`PostgresDriver`), **MySQL** (`MysqlDriver`), and **MariaDB** (`MariadbDriver`).
  - **MySQL & MariaDB Driver Architecture**: Both `MysqlDriver` and `MariadbDriver` use MariaDB Connector/J (`mariadb-java-client:2.3.0`, avoiding `java.sql.DriverAction` absent in Android's `java.sql`) over the MySQL wire protocol with `enabledSslProtocolSuites=TLSv1.2,TLSv1.3` for Android Conscrypt compatibility (`mysql_native_password` is recommended for MySQL 8.x), paired with separate `SqlDialect.MYSQL` / `SqlDialect.MARIADB` statement splitters.
  - **PostgreSQL Driver Architecture**: Uses `org.postgresql:postgresql:42.2.5` (supporting SCRAM-SHA-256 without `java.lang.management.ManagementFactory`, which was added in `42.2.6` and is unavailable on Android).
- **Dialect-Aware SQL Processing (`SqlDialect`)**: `SqlStatementSplitter` and `SqlLanguageIntelligence` support PostgreSQL dollar-quoted strings (`$$...$$`, `$tag$...$tag$`), `E'...'` escape strings, and `::` casts, as well as MySQL/MariaDB `DELIMITER <token>` directives, `#` line comments, `-- ` whitespace/control-delimited comments, `\'` escapes (honoring server/session `NO_BACKSLASH_ESCAPES` SQL mode), and `/*!...*/` executable comments.
- **TLS & Security (`TlsMode`, `SystemOrCustomCaSslSocketFactory`)**:
  - `DISABLE`: Plaintext connection.
  - `PREFER`: Attempts TLS; for MySQL/MariaDB falls back to plaintext only when the server reports TLS is unsupported (never on auth or certificate errors).
  - `REQUIRE`: Requires TLS without custom CA pinning.
  - `VERIFY_CA` / `VERIFY_FULL`: Validates certificate chains (and hostname for `VERIFY_FULL`) using either the system truststore or an optional user-supplied X.509 CA PEM (`ConnectionConfig.Remote.caCertificatePem`).
  - Passwords are never persisted in `RecentConnectionsRepository`.
- **Multi-Schema Discovery & ERD**: PostgreSQL discovers across all non-system schemas (`TABLE`, `VIEW`, `MATERIALIZED_VIEW` via `pg_matviews`, `SEQUENCE`, `TRIGGER`, `FUNCTION`, `PROCEDURE`) and keys ERD nodes by schema-qualified `stableId` to prevent cross-schema name collisions.
- **Local Integration Testing**: Run `podman compose -f docker/docker-compose.test.yml up -d` and `MIND_DB_INTEGRATION=true ./gradlew testDebugUnitTest --tests "com.mysteriouszero.mind.feature.database.data.RelationalIntegrationTest"`.

## Phase 6 — Multi-Model Database Matrix & Android Compatibility

| Engine | Module | Protocol / Client | Capabilities |
|---|---|---|---|
| **Apache CouchDB** | `:database:drivers:couchdb` | HTTP/HTTPS REST JSON (`HttpTlsHelper` + `JsonCodec`) | DB/design view discovery, `_all_docs` browsing, `_id`/`_rev` CRUD, Mango `_find`, views, `_replicate`, TLS |
| **ClickHouse** | `:database:drivers:clickhouse` | HTTP(S) `FORMAT JSONCompact` | SQL execution, `system.tables`/`system.columns` inspection, table browsing, `KILL QUERY` cancellation, TLS |
| **Redis / Valkey** | `:database:drivers:redis`, `:database:drivers:valkey` | Pure-Kotlin RESP2/RESP3 (`SocketTlsHelper`) | `AUTH`, `SELECT`, `SCAN` key discovery, `TYPE`/`TTL`, type-aware browsing, `SET`/`EXPIRE`/`DEL`, command execution, TLS |
| **Cassandra / ScyllaDB** | `:database:drivers:cassandra`, `:database:drivers:scylladb` | Pure-Kotlin CQL v4 (`SocketTlsHelper`) | PlainText SASL auth, `USE` keyspace, `system_schema` discovery, table browsing, CQL execution, TLS |
| **MongoDB** | `:database:drivers:mongodb` | Pure-Kotlin `OP_MSG` + BSON + SCRAM-SHA-256 | `listDatabases`/`listCollections`, `find` browsing, document CRUD, `aggregate`/JSON commands, TLS (`mongodb+srv://` DNS SRV not included) |
| **DuckDB** | *Evaluated / Deferred* | Desktop `org.duckdb:duckdb_jdbc` | **Blocked on Android**: Maven Central `duckdb_jdbc` lacks Android Bionic JNI `.so` natives (`arm64-v8a` / `x86_64`) and throws `UnsatisfiedLinkError` on Android devices. |
