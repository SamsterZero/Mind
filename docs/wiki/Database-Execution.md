# Database Execution (Phase 2)

Mind keeps database execution decoupled from `editor.core` behind `DatabaseExecutor` (`com.mysteriouszero.mind.feature.database.domain`), with `SqlExecutor` extending it for SQL-capable engines and `SqliteExecutor` as the first reference driver.

## Platform & Driver Boundary

- **`DatabaseExecutor` & `DatabaseDriver`**: Engine-agnostic session and driver contracts (`DatabaseEngine`, `DatabaseCapabilities`, `ConnectionConfig`, `DatabaseDriverRegistry`) so future SQL and NoSQL drivers can coexist without forcing non-relational engines into `SqlExecutor`.
- **`DatabaseMetadataProvider`**: Optional metadata capability (`listObjects()` returning `DatabaseObject`s).
- **`SqlExecutor` & `QueryResult`**: SQL execution boundary returning `QueryResult.Rows` (`CellValue.Null`, `Integer`, `Real`, `Text`, `Blob`), `QueryResult.Update`, or `QueryResult.Error` (`statementStartOffset`, optional `errorOffset`, and `durationMs` without fabricating character offsets SQLite does not provide).

## SQLite Reference Driver Behavior

- **`SqlStatementSplitter`**: Pure-Kotlin script splitter that ignores semicolons inside `'strings'`, `"escaped""identifiers"`, `` `escaped``ticks` ``, `[brackets]`, `--` line comments, `/* ... */` block comments, and `CREATE TRIGGER ... BEGIN ... END` bodies. Also provides `classifyExecution()` (handling `WITH ... SELECT/INSERT/UPDATE/DELETE` and `RETURNING` clauses), `extractParameterNames()`, and typed `bindParameters()`.
- **Automatic Transaction Policy (`SqliteExecutor`)**: Multi-statement scripts are wrapped in an implicit transaction **only** when every statement is transaction-compatible. Scripts containing `VACUUM`, `PRAGMA`, `ATTACH`, `DETACH`, or explicit transaction control (`BEGIN`, `COMMIT`, `END`, `ROLLBACK`, `SAVEPOINT`, `RELEASE`) run without an implicit wrapper transaction.
- **Cancellation & Rollback**: `SqliteExecutor` runs on `Dispatchers.IO` with a `Mutex` and `CancellationSignal`, rolling back implicit transactions (and unclosed explicit transactions opened in a failing/cancelled script) on error or cancellation.
- **`DatabaseSession` & `QueryResultsPanel`**: Guards against stale results via monotonic `executionGeneration`, cancels active `CancellationSignal` on `close()`, prompts for typed parameters (`ParameterInputDialog`), and supports multi-statement `<` / `>` result navigation.
