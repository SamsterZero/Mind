# Features & Workflows

This document summarizes the currently implemented user-facing capabilities across Mind's desktop workspace.

---

## Connections & Profiles

- **Connect (`Ctrl+K`):** Opens [`show_connect_dialog`](../src/ui/dialogs/connect_dialog.rs), featuring a Devicon-based DBMS tab strip:
  - **SQLite:** Browse existing `.db`, `.sqlite`, or `.sqlite3` files, or create a new database.
  - **PostgreSQL:** Connect using Host, Port (`5432`), Database, User, and Password fields. Supports saving connections, optional connection aliases, configurable TLS/SSL modes (`disable`, `prefer`, `require`, `verify-ca`, `verify-full`), optional PEM Root CA certificates, and **Test Connection**.
  - **Upcoming DBMS Tabs:** Muted placeholder tabs for **MySQL**, **MongoDB**, **Redis**, **MariaDB**, and **SQL Server**, displaying `\<DBMS> coming soon` tooltips. These are not yet functional database backends.
- **Open (`Ctrl+O`):** Opens [`show_open_connection_dialog`](../src/ui/dialogs/open_dialog.rs), with live search across recent SQLite files and saved PostgreSQL profiles. Entries display the database or connection icon, profile name, and file directory or server host.
- **Connection Switcher:** The status bar provides access to recent and pinned connections, with quick connect, profile editing, pin/unpin, removal, and **Disconnect** (`Ctrl+W`) actions.

---

## SQL Workspace

- **Multi-Tab Editor:** GtkSourceView 5 SQL editor tabs with left/right overflow navigation, dirty-tab confirmation on close, and automatic per-connection session recovery through `editor_session.rs`.
- **Query Execution:** Run the statement at the cursor (`Ctrl+Return`), execute all statements sequentially (`Ctrl+Shift+Return`), explain query plans (`Ctrl+Shift+E`), cancel running queries through `CancelToken`, and save named queries (`Ctrl+S`).
- **Bind Parameters:** Supports named (`:name`, `@name`), numbered (`?1`, `$1`), and anonymous (`?`) placeholders, with interactive parameter prompts in [`bind_params_dialog.rs`](../src/ui/dialogs/bind_params_dialog.rs).
- **Transaction Controls:** Dedicated `BEGIN`, `COMMIT`, and `ROLLBACK` toolbar actions, transaction-state indicators, and confirmation prompts before disconnecting or switching databases with uncommitted changes.

---

## Schema Explorer, ERD, Data Browser & Maintenance

- **Schema Explorer:** Hierarchical database and schema navigation for SQLite and PostgreSQL:
  - Tables, columns, primary and foreign keys, indexes, and triggers.
  - Views, PostgreSQL materialized views, and foreign tables.
  - PostgreSQL functions, procedures, sequences, and custom types, including enums, domains, and composite types.
- **Interactive ERD:** Automatically laid-out Entity-Relationship Diagram tabs with pan, zoom, node dragging, schema filtering, and preservation of manual node positions across schema refreshes.
- **Data Browser & Import/Export:** Paginated table inspection with column sorting, search, inline cell editing, row insertion and deletion, and explicit `NULL` handling. Supports RFC 4180 CSV import and CSV/JSON query-result export.
- **Diagnostics & Maintenance:**
  - **SQLite:** `PRAGMA integrity_check`, `PRAGMA quick_check`, `PRAGMA foreign_key_check`, online snapshot backups (`rusqlite::backup`), restore, `ANALYZE`, `VACUUM`, `REINDEX`, and database size inspection.
  - **PostgreSQL:** `ANALYZE`, `VACUUM`, `VACUUM (ANALYZE)`, `REINDEX`, and `REFRESH MATERIALIZED VIEW`. Includes a read-only **Administration** suite for database and relation sizes, active queries, idle-in-transaction sessions, locks and blocking queries, index usage, unused indexes, and table scans.

---

## Appearance & Customization

- **Color Modes & Desktop Integration:** Switch between **System**, **Light**, and **Dark** modes from the header bar, **View** popover, or **Settings → Appearance** (`settings_theme.rs`). In System mode, Mind listens for `SettingChanged` events from `org.freedesktop.portal.Settings` to synchronize with desktop color-scheme changes.
- **Scheme Presets & Custom Themes:** Choose the default style or paired GtkSourceView scheme presets (`schemes.rs`). Create custom themes with separate **Light & Dark** palettes or a **Single** fixed variant. The Appearance builder includes live previews, WCAG contrast warnings, resettable color variables, and `.toml` theme import/export. On Linux, user-created themes are stored under `$XDG_CONFIG_HOME/mind/themes/`.
- **Workspace & Shortcuts:** Adjust workspace and SQL editor zoom (`70%`–`200%`), toggle panel and toolbar visibility, and reassign keyboard shortcuts with duplicate detection under **Settings → Shortcuts**.