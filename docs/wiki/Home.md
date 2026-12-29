# Mind Android Wiki

Welcome to the **Mind** Android documentation. Mind is an editor-centric SQL database client built natively with Kotlin and Jetpack Compose.

## Pages

- **[Editor Architecture](Editor-Architecture.md)** — How the pure-Kotlin `editor.core` engine, `EditorViewModel`, `DocumentDraftRepository`, and Compose `SqlEditor` fit together.
- **[Database Execution](Database-Execution.md)** — `SqlExecutor`, `SqliteExecutor`, `JdbcRelationalExecutor` (PostgreSQL, MySQL, MariaDB), TLS, `SqlStatementSplitter`, and `QueryResultsPanel`.
- **[Theme System](Theme-System.md)** — Built-in presets, Material You Dynamic theme, custom theme editor, and JSON import/export.
- **[Keyboard Shortcuts](Keyboard-Shortcuts.md)** — Hardware keyboard shortcuts and editor toolbar actions.

## Architecture Decision Records

- [ADR 0001: SQL Editor Architecture](../adr/0001-editor-architecture.md)
- [ADR 0002: File-Backed Draft Persistence & Background Lexing](../adr/0002-draft-persistence-and-background-lexing.md)
