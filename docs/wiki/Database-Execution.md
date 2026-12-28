# Database Execution (Phase 2)

Mind keeps SQLite execution decoupled from `editor.core` behind the `SqlExecutor` interface (`com.mysteriouszero.mind.feature.database.domain`).

## Components

- **`SqlStatementSplitter`**: Pure-Kotlin script splitter that ignores semicolons inside `'strings'`, `"identifiers"`, `--` line comments, and `/* ... */` block comments. Also provides `statementAtOffset()` and `bindParameters()` (`?`, `?1`, `:name`, `@name`, `$name`).
- **`SqlExecutor` & `QueryResult`**: Typed boundary returning `QueryResult.Rows` (`CellValue.Null`, `Integer`, `Real`, `Text`, `Blob`), `QueryResult.Update`, or `QueryResult.Error` with statement offset and duration.
- **`SqliteExecutor`**: Android `SQLiteDatabase` implementation running on `Dispatchers.IO` with a `Mutex`, `CancellationSignal`, explicit transaction wrapping for multi-statement scripts, and a configurable `maxRows` cap (`1000` by default).
- **`DatabaseSession` & `DatabaseViewModel`**: Manages active `.db` files under `filesDir/databases/` and `:memory:` connections, runs selected SQL (or the full script when selection is collapsed), and supports query cancellation.
- **`QueryResultsPanel` & `DatabaseSelectorDialog`**: Collapsible bottom results table with execution timing, `Cancel` button, italic `NULL` rendering, error details, and database switching.
