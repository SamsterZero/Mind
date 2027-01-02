# Mind

An editor-centric native Android SQL client built with Kotlin and Jetpack Compose.

**Current Status:** Phase 5 — Relational Database Expansion (PostgreSQL, MySQL, and MariaDB remote drivers with TLS/custom CA support, dialect-aware SQL splitting/parameter binding, multi-schema discovery, ERD, CRUD, and index management alongside SQLite). See [ROADMAP.md](ROADMAP.md) for milestones, dependencies, and upcoming work.

## Implemented Capabilities

- **Custom SQL Editor (`BasicTextField` + `TextFieldState`)** with **JetBrains Mono** query typography, native Android IME / Gboard support, and explicit restoration lock (`isRestoring`)
- **Incremental Line-Stateful SQL Lexer** (`Dispatchers.Default`) with monotonic revision guards and viewport-scoped syntax highlighting
- **Zero-Allocation Line Number Gutter** using pre-measured digit glyphs
- **Find & Replace Bar** with case-sensitive toggle, wrap-around match navigation, `replaceCurrent`, and `replaceAll` on a Liquid Glass surface
- **Liquid Glass Workspace Chrome:** Real-time backdrop blur (API 31+) and AGSL edge lens refraction (API 33+) across edge-to-edge top app bars (`LiquidGlassTopAppBar`), `LineNumberGutter`, floating query tab pills, floating autocomplete suggestion pills, editing toolbar, `Ln/Col` pill, and Run button, plus a draggable full-screen `QueryResultsPanel`
- **Smart Editing:** auto-indentation on newline, context-aware bracket/quote auto-pairing & skip-over, word/line selection, indent/outdent, indentation-preserving `-- ` line commenting, and line duplication
- **Hardware Keyboard Shortcuts** (`Ctrl/Cmd+Z`, `Ctrl/Cmd+Y`, `Ctrl/Cmd+F`, `Ctrl/Cmd+H`, `Ctrl/Cmd+L`, `Ctrl/Cmd+/`, `Ctrl/Cmd+D`, `Tab`, `Shift+Tab`)
- **Multi-Tab Workspace & Unsaved-Change Protection:** Create, rename, save, and close query tabs with dirty indicators and atomic file-backed session recovery (`DocumentDraftRepository` + `EditorSession`)
- **Pluggable SQL Language Intelligence:** Dialect-aware keyword, function, table, view, and column autocomplete (`AutocompleteSuggestionStrip`), comment/string/bracket-identifier-aware bracket matching, debounced syntax diagnostics, configurable **SQL Beautify** (`SqlBeautifyOptions` with keyword casing, indentation, and clause/comma breaks), and token-based **SQL Uglify / Minify** (`SqlUglifyOptions` with configurable comment handling) supporting undo and selection-only formatting (`LanguageIntelligenceProvider` / `SqlLanguageIntelligence`)
- **Welcome Hub & User-Owned Database Files:** Animated launch splash (`MindSplashScreen` / API 31+ system `SplashScreen` exit transition) leading into `WelcomeScreen` with unified **Connect** (SQLite file creation or remote PostgreSQL/MySQL/MariaDB server with TLS & Test Connection), **Open** (existing `.db` file via SAF), **In-Memory Scratchpad (`:memory:`)**, and **Recent Connections** (`RecentConnectionsRepository`); no default or internal DBs are exposed
- **Multi-Engine Relational Support (`SqlExecutor` / `JdbcRelationalExecutor`):**
  - **SQLite (`SqliteExecutor`):** Fully supported local/in-memory engine with `CancellationSignal`, multi-statement transactions, `CREATE TRIGGER` splitting, `PRAGMA` diagnostics, `VACUUM`/`ANALYZE`, backup/restore, and `ATTACH`/`DETACH`.
  - **PostgreSQL (`PostgresDriver`):** Supported remote engine (verified against PostgreSQL 17) with multi-schema discovery (tables, views, materialized views, sequences, triggers, functions), `$$...$$`/`$tag$...$tag$` dollar-quoting, `::` casts, `JSONB`/arrays, composite PK/FK ERD, CRUD, indexes, and TLS (`DISABLE`, `PREFER`, `REQUIRE`, `VERIFY_CA`, `VERIFY_FULL` with optional custom CA PEM).
  - **MySQL & MariaDB (`MysqlDriver`, `MariadbDriver`):** Supported remote engines (verified against MySQL 8.1 and MariaDB 11 via MariaDB Connector/J wire-protocol compatibility) with `DELIMITER` procedural/trigger script splitting, `#` comments, `JSON`, composite PKs, foreign keys/ERD, CRUD, index management, and TLS (`DISABLE`, `PREFER` with SSL-unsupported fallback, `REQUIRE`, `VERIFY_CA`, `VERIFY_FULL` with optional custom CA PEM).
  - **SQL Server & Oracle:** Planned (Phase 5 P2).
- **Capability-Driven Object Explorer, Index Management & Data CRUD:** `DatabaseExplorerSheet` for inspecting tables, views, and indexes (`DatabaseIndexProvider`), creating/dropping indexes with confirmation (`DatabaseIndexManager`), generating `SELECT` queries, and browsing/inserting/updating/deleting rows where supported
- **Interactive ER Diagrams (ERD):** Capability-gated `ErdDiagramSheet` (`DatabaseDiagramProvider` + pure-Kotlin `ErdLayoutEngine` + `ErdLayoutRepository`) with crow's-foot notation (`1:1`, `1:N`, `N:M` junction detection, optional vs mandatory participation, self-referencing loops), draggable entities with per-connection persisted positions, pinch/wheel zoom, pan, fit-to-screen, and auto/reset layout
- **Query History & Saved Queries:** Searchable `QueryLibrarySheet` with per-connection filtering, automatic execution history (`QueryLibraryRepository`), and reusable saved query bookmarks
- **CSV / JSON Import & Export:** Strict RFC 4180 CSV and RFC 8259 JSON export/import (`DataExchange` + `JsonCodec`) with explicit NULL/atomicity policies and lossless BLOB round-tripping, rejecting inconsistent row widths, malformed quoting, and unescaped JSON control characters
- **Settings & Custom Theme Management:** `ThemeSettingsScreen`, `ThemeManagerScreen`, and `ThemeEditorScreen` with 9 built-in presets (**Adwaita**, **Dynamic (Material You)**, **Dracula**, **Nord**, **Tokyo Night**, **Catppuccin**, **GitHub**, **Solarized**, **Monokai**), independent Light/Dark variants, 46 live color tokens (including SQL syntax highlighting, Data Browser, and ERD), recreation-safe draft restoration, and versioned JSON import/export (`ThemeSerializer`)

## Tech Stack

- **Language:** Kotlin (`2.5.0`)
- **UI:** Jetpack Compose (Material 3, Compose BOM `2026.12.00`)
- **Architecture:** Modular `editor/*` (`core`, `language-api`, `language-runtime`, `ui`) + `database/*` (`api`, `common`, `runtime`, `drivers/{sqlite,postgresql,mysql,mariadb,couchdb,clickhouse,redis,valkey,cassandra,scylladb,mongodb}`) + `app` ViewModels/UI (`EditorSession`, `DatabaseViewModel`, `DocumentDraftRepository`)
- **Build System:** Gradle Kotlin DSL (AGP `9.5.3`)
- **SDK Configuration:** `compileSdk` 37.2, `minSdk` 29, `targetSdk` 37 (JVM target 17; daemon toolchain 25)

## Build, Test & Lint

```bash
# Build debug APK
./gradlew assembleDebug

# Run JVM unit tests (Android + JVM database/editor modules)
./gradlew testDebugUnitTest :database:api:test :database:common:test :database:runtime:test :database:drivers:postgresql:test :database:drivers:mysql:test :database:drivers:mariadb:test :database:drivers:couchdb:test :database:drivers:clickhouse:test :database:drivers:redis:test :database:drivers:valkey:test :database:drivers:cassandra:test :database:drivers:scylladb:test :database:drivers:mongodb:test :editor:core:test :editor:language-api:test :editor:language-runtime:test

# Run live PostgreSQL / MySQL / MariaDB integration tests (requires docker/podman compose)
podman compose -f docker/docker-compose.test.yml up -d
MIND_DB_INTEGRATION=true ./gradlew testDebugUnitTest --tests "com.mysteriouszero.mind.feature.database.data.RelationalIntegrationTest"

# Compile Android instrumentation tests
./gradlew compileDebugAndroidTestKotlin

# Run Android Lint
./gradlew lintDebug
```

## Continuous Integration

Pull requests to `main` and pushes to `main` / `feat/**` are validated by [Android CI](.github/workflows/ci.yml) across five checks:

1. **Gradle Wrapper Validation** (`gradle/actions/wrapper-validation`)
2. **Kotlin Compile & Unit Tests** (`compileDebugKotlin testDebugUnitTest` + JVM `:database:*:test` and `:editor:*:test`)
3. **Assemble Debug APK** (`assembleDebug`)
4. **Compile Instrumentation Tests** (`compileDebugAndroidTestKotlin`)
5. **Android Lint** (`lintDebug`)

## Documentation

- [Development Roadmap](ROADMAP.md)
- [Wiki Home](docs/wiki/Home.md)
- [Editor Architecture](docs/wiki/Editor-Architecture.md)
- [Database Execution](docs/wiki/Database-Execution.md)
- [Theme System](docs/wiki/Theme-System.md)
- [Keyboard Shortcuts](docs/wiki/Keyboard-Shortcuts.md)
- [ADR 0001: Editor Architecture](docs/adr/0001-editor-architecture.md)
- [ADR 0002: Draft Persistence & Background Lexing](docs/adr/0002-draft-persistence-and-background-lexing.md)

## Contributing

Contributions are welcome! Please read [CONTRIBUTING.md](CONTRIBUTING.md) and our [Code of Conduct](CODE_OF_CONDUCT.md) before opening a pull request.

## Security

If you discover a security vulnerability, please see [SECURITY.md](SECURITY.md) for reporting instructions.
