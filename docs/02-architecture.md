# System Architecture

Mind separates GTK4 UI components, application actions and state, framework-independent Rust services, and database drivers behind an object-safe `DatabaseBackend` contract.

```mermaid
flowchart TD
  subgraph UI["src/ui — GTK4 Interface"]
    Window["layout/main_window & workspace"]
    Panels["panels/ — Editor, Schema Browser, Results, Settings"]
    Components["components/ — Menus, ERD Canvas, Completion, Results Grid"]
    Dialogs["dialogs/ — Connect, Open, Backup, CSV, Bind Params"]
  end

  subgraph App["src/app — Actions & State"]
    Actions["actions/ — Query, Browse, Transaction, Maintenance, View"]
    Prefs["preferences.rs & shortcuts.rs"]
    State["state.rs — AppState, ThemeManager, Stores"]
  end

  subgraph Services["src/services — Framework-Independent Logic & Workers"]
    Sql["sql/ — Dialect Lexer, Formatter, Diagnostics, Completion, Scope"]
    Erd["erd/ — Graph Model & Sugiyama-style Layout"]
    Worker["query_service/worker.rs — DbSession Worker Thread"]
  end

  subgraph Db["src/db — Backend Abstraction & Drivers"]
    Backend["backend.rs & registry.rs — DatabaseBackend + DriverRegistry"]
    Sqlite["sqlite/ — rusqlite Backend, Backup, Diagnostics"]
    Postgres["postgres/ — postgres + rustls TLS, Schema, Admin"]
    Stores["Local Stores — connections, history, editor_session, keyring"]
  end

  UI --> App
  Actions --> Services
  Actions --> Db
  Worker --> Backend
  Backend --> Sqlite
  Backend --> Postgres
  State --> Stores

  style UI fill:#1e3a8a,stroke:#3b82f6,color:#fff
  style App fill:#312e81,stroke:#6366f1,color:#fff
  style Services fill:#064e3b,stroke:#10b981,color:#fff
  style Db fill:#1f2937,stroke:#f59e0b,color:#fff
```

---

## Layer Responsibilities

1. **`src/ui/` — Presentation Layer**

   Owns GTK4 widgets, custom Adwaita CSS (`styles.rs`), theming (`theme/` — `colors.rs`, `schemes.rs`, `mod.rs`), menu popovers (`app_menu.rs`, `view_menu.rs`), dialogs, workspace tabs, Settings → Appearance (`settings_theme.rs`), and the theme-aware Cairo ERD renderer.

   UI components communicate with the application layer through callbacks and `gio::SimpleAction`s. They do not directly execute database drivers.

2. **`src/app/` — Application Layer**

   Coordinates GTK actions (`database.rs`, `query/`, `browse.rs`, `transaction.rs`, `maintenance.rs`, `view.rs`) with `AppState` and manages application workflows.

   Handles preferences (`settings.ini`), custom themes (`themes/*.toml`), keyboard shortcuts, and workspace transitions.

3. **`src/services/` — Service Layer**

   Contains framework-independent Rust logic for SQL lexing, formatting, completion, diagnostics, and scope resolution; CSV delimiter detection and type inference; ERD graph construction and layout; and background query execution through the dedicated worker thread.

   These services keep core processing logic independent of GTK widgets and database-specific implementations wherever possible.

4. **`src/db/` — Database Layer**

   Provides database abstraction, driver implementations, and local persistence.

   - **`DatabaseBackend`:** An object-safe trait defining backend capabilities (`BackendCapabilities`), schema loading, SQL execution, validation and explain operations, transactions, table browsing and mutations, maintenance, and backup.
   - **`DriverRegistry`:** Resolves a `ConnectionConfig` (`driver` and connection parameters) to the appropriate backend implementation, currently `SqliteBackend` or `PostgresBackend`.
   - **Local Stores:** `ConnectionStore`, `HistoryStore`, and `EditorSessionStore` manage saved connection profiles, query history, saved queries, and editor session state. On Linux, application data is stored under `$XDG_DATA_HOME/mind/mind.db` by default.

---

## Worker Thread & Cancellation Model

Long-running database operations execute outside the GTK main loop through the dedicated `DbSession` background worker thread (`src/services/query_service/worker.rs`).

Results are delivered back to the GTK main context through channels and GLib polling/dispatch, keeping the interface responsive while database operations are running.

Query cancellation uses cooperative `CancelToken` handles and backend-specific cancellation mechanisms:

- **SQLite:** Uses `sqlite3_interrupt` to interrupt an active database operation.
- **PostgreSQL:** Uses PostgreSQL backend cancellation support to request cancellation of an active query.

Cancellation behavior depends on the active backend and operation. The worker and UI coordinate cancellation without blocking the GTK main loop.