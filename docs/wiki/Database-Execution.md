# Database Execution (Phase 2)

Mind keeps SQLite execution decoupled from `editor.core` behind the `SqlExecutor` interface (`com.mysteriouszero.mind.feature.database.domain`).

## Components

- **`SqlStatementSplitter`**: Pure-Kotlin script splitter that ignores semicolons inside `'strings'`, `"escaped""identifiers"`, `` `escaped``ticks` ``, `[brackets]`, `--` line comments, and `/* ... */` block comments. Also provides `statementAtOffset()` and `bindParameters()` (`?`, `?1`, `?2`, `:name`, `@name`, `$name`) while skipping comments, strings, and quoted/bracketed identifiers.
- **`SqlExecutor` & `QueryResult`**: Typed boundary returning `QueryResult.Rows` (`CellValue.Null`, `Integer`, `Real`, `Text`, `Blob`), `QueryResult.Update`, or `QueryResult.Error` (`statementStartOffset`, optional `errorOffset`, and `durationMs` without fabricating character offsets SQLite does not provide).
- **`SqliteExecutor`**: Android `SQLiteDatabase` implementation running on `Dispatchers.IO` with a `Mutex`, `CancellationSignal`, explicit transaction wrapping for multi-statement scripts (rolling back on error or cancellation), and a configurable `maxRows` cap (`1000` by default).
- **`DatabaseSession` & `DatabaseViewModel`**: Manages active `.db` files under `filesDir/databases/` and `:memory:` connections, runs selected SQL (or the full script when selection is collapsed), guards against stale results via monotonic `executionGeneration`, and supports query cancellation.
- **`QueryResultsPanel` & `DatabaseSelectorDialog`**: Collapsible bottom results table with multi-statement `<` / `>` navigation, per-statement status and timing, `Cancel` button, italic `NULL` rendering, error details, and database switching.
