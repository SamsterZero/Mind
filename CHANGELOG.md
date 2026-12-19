# Changelog

All notable changes to Mind will be documented in this file.

The format loosely follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## [0.1.0] - Unreleased

### Added

- **Multi-backend engine abstraction (`DatabaseBackend`, `DriverRegistry`, `DbSession`):**
  - Bundled SQLite backend via `rusqlite` with online backup, restore, integrity checks, and foreign-key violation inspection.
  - PostgreSQL backend via `postgres` + `rustls` with configurable SSL modes (`disable`, `prefer`, `require`, `verify-ca`, `verify-full`), optional Root CA PEM selection, and OS keyring password storage via `org.freedesktop.secrets`.

- **Connection management UX:**
  - `Connect` (`Ctrl+K`) dialog with Devicon DBMS tabs (SQLite, PostgreSQL, and upcoming engines) and `Open` (`Ctrl+O`) searchable recent/saved connection picker.
  - Status bar connection switcher with pin, edit, and remove actions.

- **Dialect-aware SQL workspace:**
  - Multi-tab GtkSourceView 5 editor with dirty state tracking, session recovery, bind variable prompts, find/replace, SQL formatting, local and server diagnostics, schema autocomplete, and Go to Definition (`F12`).
  - Transaction controls (`BEGIN`, `COMMIT`, `ROLLBACK`) with active transaction indicators and confirmation guards.

- **Schema Explorer & Interactive ERD:**
  - Schema-grouped object trees for SQLite and PostgreSQL, including views, materialized views, foreign tables, indexes, triggers, functions, procedures, sequences, and enums/domains/composite types.
  - Interactive ERD tab with automatic layout, node dragging, panning, zooming, and schema filtering.

- **Data Browser, Import/Export & Maintenance:**
  - Paginated data browser with sorting, search, inline cell editing, row insertion and deletion, and explicit `NULL` handling.
  - CSV and JSON query result export and RFC 4180 CSV table import with delimiter detection and type inference.
  - SQLite online backup, restore, integrity checks, and foreign-key violation inspection.
  - Database maintenance (`ANALYZE`, `VACUUM`, `REINDEX`, `REFRESH MATERIALIZED VIEW`) and read-only PostgreSQL administration views.

- **Customization & Theming:**
  - Dedicated `View` popover controls for panel visibility, workspace/editor zoom, and System/Light/Dark theme selection.
  - Settings workspace panel with customizable keyboard shortcuts and conflict detection.
  - Custom theme system (`src/ui/theme/`) supporting live `org.freedesktop.portal.Settings` color-scheme tracking, auto-discovered paired GtkSourceView style scheme presets, and a live **Settings → Appearance** theme builder.
  - Light and Dark or Single theme variants, contrast warnings, duplicate/import/export `.toml` theme files in `$XDG_CONFIG_HOME/mind/themes/`, and theme-aware styling across GTK widgets, dropdowns, and the ERD canvas.

- **Cross-platform distribution:**
  - Linux packages for Flatpak, RPM, Snap, and DEB on `x86_64` and `aarch64`.
  - Windows portable ZIP builds for x64 and ARM64.
  - Automated GitHub Actions release pipeline with parallel platform builds and GitHub Release artifact publishing.

### Security

- PostgreSQL transport encryption using `rustls` with configurable certificate verification.
- PostgreSQL passwords stored in the operating system's Secret Service rather than application configuration or workspace databases.
- Local-first application architecture with no telemetry or cloud synchronization.

### Documentation

- Added user-facing guides covering connections, security, SQL workflows, schema exploration, data browsing, maintenance, and troubleshooting.
- Added engineering documentation covering architecture, features, data security, SQL tooling, and the roadmap.
- Documented Linux and Windows installation options and supported release architectures.