# Database Platform & Productivity (Phases 2–4)

Mind keeps database execution decoupled from `editor.core` behind `DatabaseExecutor` (`com.mysteriouszero.mind.feature.database.domain`), with `SqlExecutor` extending it for SQL-capable engines and `SqliteExecutor` as the first reference driver.

## Platform & Driver Boundary

- **`DatabaseExecutor` & `DatabaseDriver`**: Engine-agnostic session and driver contracts (`DatabaseEngine`, `DatabaseCapabilities`, `ConnectionConfig`, `DatabaseDriverRegistry`) so future SQL and NoSQL drivers can coexist without forcing non-relational engines into `SqlExecutor`.
- **`DatabaseMetadataProvider`**: Optional metadata capability (`listObjects()` and `describeObject()` returning `DatabaseObject` / `DatabaseObjectDetails`).
- **`DatabaseDataProvider`**: Optional capability for browsing (`browseObject()`) and mutating (`insertRecord()`, `updateRecord()`, `deleteRecord()`) records/documents with `RecordKey` and `DataValue`.
- **`SqlExecutor` & `QueryResult`**: SQL execution boundary returning `QueryResult.Rows` (`CellValue.Null`, `Integer`, `Real`, `Text`, `Blob`), `QueryResult.Update`, or `QueryResult.Error` (`statementStartOffset`, optional `errorOffset`, and `durationMs` without fabricating character offsets SQLite does not provide).

## SQLite Reference Driver Behavior

- **`SqlStatementSplitter`**: Pure-Kotlin script splitter that ignores semicolons inside `'strings'`, `"escaped""identifiers"`, `` `escaped``ticks` ``, `[brackets]`, `--` line comments, `/* ... */` block comments, and `CREATE TRIGGER ... BEGIN ... END` bodies. Also provides `classifyExecution()` (handling `WITH ... SELECT/INSERT/UPDATE/DELETE` and `RETURNING` clauses), `extractParameterNames()`, and typed `bindParameters()`.
- **Automatic Transaction Policy (`SqliteExecutor`)**: Multi-statement scripts are wrapped in an implicit transaction **only** when every statement is transaction-compatible. Scripts containing `VACUUM`, `PRAGMA`, `ATTACH`, `DETACH`, or explicit transaction control (`BEGIN`, `COMMIT`, `END`, `ROLLBACK`, `SAVEPOINT`, `RELEASE`) run without an implicit wrapper transaction.
- **Cancellation & Rollback**: `SqliteExecutor` runs on `Dispatchers.IO` with a `Mutex` and `CancellationSignal`, rolling back implicit transactions (and unclosed explicit transactions opened in a failing/cancelled script) on error or cancellation.
- **`DatabaseSession` & `QueryResultsPanel`**: Guards against stale results via monotonic `executionGeneration`, cancels active `CancellationSignal` on `close()`, prompts for typed parameters (`ParameterInputDialog`), and supports multi-statement `<` / `>` result navigation.

## Productivity Features (Phase 4)

- **Query Library (`QueryLibraryRepository` & `QueryLibrarySheet`)**: File-backed atomic JSON persistence (`JsonCodec`) for query execution history (with consecutive-duplicate deduplication and 200-entry cap) and named saved queries, searchable and filterable by connection.
- **CSV / JSON Data Exchange (`DataExchange`)**: Pure-Kotlin RFC 4180 CSV and JSON export/import with field-type coercion, wired to `QueryResultsPanel` (result export) and `DatabaseExplorerSheet` (table/view export and mutable table import via Android Storage Access Framework).
  - **Null Policy (`CsvImportOptions`)**: Defaults to preserving empty cells (`""`) and literal `"NULL"` as text; empty-as-NULL and explicit NULL tokens (e.g. `\N`) are opt-in via the import options dialog.
  - **Transactional Import (`ImportAtomicityPolicy`)**: Defaults to `ATOMIC` (wrapping all inserts in a single SQLite transaction and rolling back on error), with an explicit `PARTIAL_BEST_EFFORT` option.
  - **BLOB Encoding**: `CellValue.Blob` values carrying raw bytes are exported losslessly without colliding with ordinary text (`{"$mindType":"blob","base64":"..."}` in JSON; `\B:<base64>` with `\T:` text escaping in CSV) and decoded back to `DataValue.Blob` on import (falling back to metadata placeholders only when a driver omits raw bytes).
