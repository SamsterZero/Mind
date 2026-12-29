# Android Mind — Development Roadmap

Mind is an **editor-centric, native Android database client designed to support multiple database engines and database categories**, built with Kotlin and Jetpack Compose. This document is the single source of truth for product vision, architectural principles, milestones, dependencies, and priorities.

## Product Vision

Mind prioritizes the query editor and workspace experience while adapting seamlessly to different database engines, query languages, and data models.

Long-term database targets (not commitments to implement every engine immediately):

- **Relational:** SQLite, PostgreSQL, MySQL, MariaDB
- **Enterprise SQL:** SQL Server, Oracle
- **Document:** MongoDB, CouchDB
- **Key-Value:** Redis, Valkey
- **Wide-Column:** Cassandra, ScyllaDB
- **Analytical:** DuckDB, ClickHouse

## Architectural Principles

1. The editor core must remain independent of database implementations.
2. Database drivers must be independently implementable.
3. Shared interfaces must represent common capabilities without pretending every database behaves identically.
4. Query languages and execution modes must be extensible.
5. Results and errors must support database-specific information without leaking driver implementation details.
6. Database capabilities must be discoverable rather than assumed.
7. Connection configuration and authentication must accommodate different engine requirements securely.
8. UI components should adapt to database capabilities and query experiences.
9. SQLite is the first reference implementation, not the architectural definition of Mind.
10. Avoid speculative abstractions: introduce shared contracts based on real requirements and validate them with additional drivers.

## Overview

- **Current Milestone:** Phase 5 — Relational Database Expansion (PostgreSQL, MySQL, and MariaDB drivers verified against live servers; SQL Server & Oracle remain P2 planned targets)
- **Immediate Next Milestone:** Phase 6 — NoSQL & Alternative Query Experiences (plus live TLS CA verification tests & SQL Server/Oracle P2 drivers)
- **Known Technical Debt:**
  - `TextDocument.fromString` performs an $O(N)$ newline scan on `Dispatchers.Default` per edit; for multi-megabyte scripts, incremental line-offset splicing or a rope/piece-table will be needed.
  - `app/build.gradle.kts` targets Android 10+ (`minSdk = 29`, `targetSdk = 37`); on-device testing on API 29 hardware/emulator remains pending.
  - Soft-wrap preference/toggle is deferred; horizontal scrolling is currently used.
  - Current `SqlExecutor` / `QueryResult` contracts are SQL-oriented (`executeScript`, `Rows`/`Update`); generalizing them into engine-agnostic driver and capability contracts is tracked in Phase 2 before adding non-SQLite drivers.
  - Real-device Gboard/IME composition, HWUI profiling, and on-device `androidTest` execution (`SqlEditorTest`, `SqliteExecutorInstrumentedTest`) remain to be verified on physical hardware/emulator.
- **Explicitly Out of Scope:**
  - Porting or mixing the Rust/GTK desktop implementation.
  - Adopting third-party editor libraries (e.g. Aardink) instead of the owned `editor.core` + `BasicTextField` architecture.
  - Implementing additional database drivers before the Phase 2 platform contracts and SQLite reference driver are complete and verified.
  - Desktop-style permanently visible sidebars on phones.

---

## Phase 0 — Foundation & Reliability

| Item | Status | Priority | Dependencies | Acceptance Criteria | Milestone |
|---|---|---|---|---|---|
| Pure-Kotlin editor core (`editor.core`) | Done | P0 | None | Zero `android.*` / `androidx.*` imports; unit tests pass for document, selection, undo/redo, and commands | Phase 0 |
| Compose `BasicTextField` + `TextFieldState` spike & ADR | Done | P0 | Editor core | [ADR 0001](docs/adr/0001-editor-architecture.md) recorded; prototype builds and renders | Phase 0 |
| File-backed draft persistence & `EditorViewModel` | Done | P0 | Editor core | Active buffer text and selection saved atomically to `filesDir/drafts/` with a `Mutex`; zero document/undo data in Activity `Bundle`; [ADR 0002](docs/adr/0002-draft-persistence-and-background-lexing.md) recorded | Phase 0 |
| GitHub Actions CI pipeline | Done | P0 | Gradle wrapper | `.github/workflows/ci.yml` validates wrapper, unit tests, debug APK assembly, `androidTest` compilation, and `lintDebug` | Phase 0 |
| Build & architecture documentation | Done | P1 | None | `README.md`, `CONTRIBUTING.md`, `CODE_OF_CONDUCT.md`, `SECURITY.md`, and `docs/wiki/` present and accurate | Phase 0 |
| Android 10+ (`minSdk = 29`) compatibility audit | Done | P1 | Phase 0 CI | `minSdk` lowered to `29`; `assembleDebug`, `testDebugUnitTest`, `compileDebugAndroidTestKotlin`, and `lintDebug` pass | Phase 0 |

---

## Phase 1 — Editor Core

Keep the editor independent of any specific database engine, introducing language configuration and extension points without prematurely implementing database-specific intelligence.

| Item | Status | Priority | Dependencies | Acceptance Criteria | Milestone |
|---|---|---|---|---|---|
| Incremental line-stateful SQL lexer & viewport highlighting | Done | P0 | Phase 0 editor core | `IncrementalHighlighter` re-lexes only affected lines until state converges; verified on 1.7 MB (30k-line) SQL doc in unit tests | Phase 1 |
| Zero-allocation `LineNumberGutter` & current-line highlight | Done | P0 | `SqlEditor` | Pre-measured JetBrains Mono `0..9` digit glyphs drawn in `Canvas`; no per-frame `TextMeasurer.measure` calls | Phase 1 |
| Authoritative `TextFieldState` & restoration lock | Done | P0 | `EditorSession` / `DocumentDraftRepository` | Editing commands read `activeState.text` synchronously; `isRestoring` prevents user-edit overwrite during draft load | Phase 1 |
| Indentation-preserving `-- ` comment toggle & buffer ops | Done | P0 | `EditorBufferOps` | Preserves leading whitespace, handles blank lines and trailing newline selections, tested in `EditorBufferOpsTest` | Phase 1 |
| Find & Replace bar and `FindReplaceEngine` | Done | P0 | `EditorSession` / `SqlWorkspace` | Case-sensitive toggle, wrap-around next/prev, `replaceCurrent`, `replaceAll`, zero full-doc `String` copy in `findAll` | Phase 1 |
| Smart editing (`InputTransformation`) & preferences persistence | Done | P1 | `SmartEditHelper` / `DocumentDraftRepository` | Auto-indent on newline, context-aware bracket/quote pairing, skip-over, empty-pair backspace, persisted `EditorPreferences` | Phase 1 |
| Hardware keyboard shortcuts & IME-scoped editing toolbar | Done | P1 | `DefaultKeyBindings` / `SqlWorkspace` | `Undo`, `Redo`, `Tab`, `Shift-Tab`, `Comment`, `Line`, `Find`, `Replace`, `Duplicate` wired; toolbar visible only when IME is visible | Phase 1 |
| Pluggable language configuration & lexer extension points | Done | P1 | Phase 1 highlighter | `IncrementalHighlighter` accepts `LineLexer` interface; `SqlLexer` implements `LineLexer` cleanly | Phase 1 |
| On-device Gboard/IME & HWUI profiler verification | In Progress | P0 | Physical device or emulator | Verified continuous typing, rotation, app switch, force-stop recovery, and <16 ms frame times on device | Phase 1 |

---

## Phase 2 — Database Platform & SQLite Reference Driver

Establish a reusable multi-database platform with SQLite implemented through the shared contracts as the first complete reference driver.

| Item | Status | Priority | Dependencies | Acceptance Criteria | Milestone |
|---|---|---|---|---|---|
| SQLite reference driver (`SqliteExecutor`) & `.db`/`:memory:` connections | Done | P0 | Phase 1 editor | Opens/creates `.db` files and `:memory:` DBs on `Dispatchers.IO`; `DatabaseSelectorDialog` wired | Phase 2 |
| Statement splitting, cancellation, transactions & typed parameter binding | Done | P0 | `SqliteExecutor` | `SqlStatementSplitter` + `SqliteExecutor` handle comments, escaped quotes, `CancellationSignal`, explicit tx rollback, and `SqlParameterValue` | Phase 2 |
| Parameter input UI for parameterized queries | Done | P1 | `SqlStatementSplitter.bindParameters` | `SqlStatementSplitter.extractParameterNames` + `ParameterInputDialog` prompt for typed values / `NULL` before execution | Phase 2 |
| Query results table, multi-statement navigation, timing & error reporting | Done | P0 | `SqliteExecutor` | `QueryResultsPanel` navigates multi-statement results, renders distinct `NULL` values, shows duration and `statementStartOffset` | Phase 2 |
| Database engine registry, generic connection config & lifecycle | Done | P0 | `SqliteExecutor` baseline | `DatabaseEngine`, `ConnectionConfig`, and `DatabaseDriverRegistry` implemented and wired in `DatabaseViewModel` | Phase 2 |
| Driver/session interfaces & capability discovery | Done | P0 | Engine registry | `DatabaseDriver` & `DatabaseCapabilities` expose query languages, transactions, parameters, cancellation, and schema support | Phase 2 |
| Generic result, error & metadata/schema access contracts | Done | P0 | Driver interfaces | `DatabaseObject` & `DatabaseMetadataProvider` contracts implemented by `SqliteExecutor` (`sqlite_master` tables/views) | Phase 2 |
| On-device `SqliteExecutor` integration verification | In Progress | P0 | Connected device/emulator | `SqliteExecutorInstrumentedTest` written & compiled; execution on Android device/emulator still pending | Phase 2 |

---

## Phase 3 — Database Workspace

Build a mobile-first workspace around capability-driven drivers, without assuming every database has tables, schemas, rows, or relational CRUD semantics.

| Item | Status | Priority | Dependencies | Acceptance Criteria | Milestone |
|---|---|---|---|---|---|
| Multi-tab workspace & unsaved-change protection | Done | P1 | Phase 1 & Phase 2 | Create, rename, close tabs; unsaved indicators; session recovery across restarts | Phase 3 |
| Compact mobile-first navigation & connection management UX | Done | P1 | Phase 2 connection config | Connection selector and collapsible secondary panels on phones; editor retains majority of screen space | Phase 3 |
| Capability-driven schema/object explorer | Done | P1 | Phase 2 metadata contracts | Browse database objects (tables/views/indexes for SQL; collections/keys/buckets for NoSQL) without permanent phone sidebar | Phase 3 |
| Data browsing & engine-appropriate CRUD operations | Done | P2 | Object explorer | Inspect and edit records/documents/keys where supported, with distinct `NULL`/missing handling and destructive-action confirmation | Phase 3 |

---

## Phase 4 — Productivity & SQL Intelligence

| Item | Status | Priority | Dependencies | Acceptance Criteria | Milestone |
|---|---|---|---|---|---|
| Query history & saved queries | Done | P1 | Phase 2 & Phase 3 | Searchable query history and reusable saved query library per connection/engine | Phase 4 |
| CSV/JSON import & export where supported | Done | P1 | Phase 2 & Phase 3 | Export query results/objects to CSV/JSON and import data for engines that support it | Phase 4 |
| Pluggable language intelligence (completion, diagnostics, formatting) | Done | P1 | Phase 1 language extension points & Phase 2 metadata | Dialect-aware keyword/function/object autocomplete, bracket matching, diagnostics, and baseline formatting | Phase 4 |
| Index Explorer | Done | P1 | Phase 2 metadata contracts & Phase 3 Object explorer | Capability-gated index inspection (`DatabaseIndexProvider`, `PRAGMA index_list`/`index_info` in SQLite) listing indexes per parent table with indexed columns, uniqueness, origin/partial metadata, and `definitionSql` without assuming SQL indexes for NoSQL engines | Phase 4 |
| Index Management | Done | P1 | Phase 4 Index Explorer & `DatabaseCapabilities` | Capability-gated index creation and deletion (`DatabaseIndexManager`, `CREATE INDEX` / `DROP INDEX`) with configurable name, target table, ordered columns, uniqueness, and optional `WHERE` filter; validates inputs, requires confirmation before destructive drop, and refreshes schema/index metadata on success; disabled for engines without index management | Phase 4 |
| ER Diagrams (ERD) | Done | P2 | Phase 3 Object explorer & relationship metadata | Capability-gated visual schema diagrams (`DatabaseDiagramProvider`, `ErdDiagramSheet`, `PRAGMA foreign_key_list` in SQLite) showing tables, columns, primary/foreign keys, relationship lines & cardinality, tap navigation to schema objects, and schema-change refresh; omitted or adapted for non-relational/NoSQL engines | Phase 4 |
| SQL Beautify | Done | P1 | Phase 1 `editor.core` & Phase 4 language intelligence | Pure-Kotlin, dialect-aware token-based formatter (`SqlBeautifyOptions`, no regex replacements) with configurable indentation, line breaks, and keyword casing, preserving comments, string literals, and quoted identifiers; supports undo and selection-only formatting without mutating the query unless explicitly applied | Phase 4 |
| SQL Uglify / Minify | Done | P2 | Phase 4 language intelligence | Pure-Kotlin, dialect-aware token-based minifier (`SqlUglifyOptions`, no regex replacements) that removes unnecessary whitespace and line breaks while preserving string literals, quoted identifiers, and query semantics, with configurable comment handling (strip vs preserve); supports undo and selection-only formatting without mutating the query unless explicitly applied | Phase 4 |

---

## Phase 4.5 — SQLite Feature Completion

Complete SQLite as a production-grade reference implementation before expanding to additional relational drivers in Phase 5. Focus on first-class UI for common administration, diagnostics, maintenance, and reliable backup/restore while keeping full SQL access through the editor.

| Item | Status | Priority | Dependencies | Acceptance Criteria | Milestone |
|---|---|---|---|---|---|
| Foreign-key enforcement by default | Done | P0 | Phase 2 `SqliteExecutor` | `openOrCreateDatabase` and `openInMemory` enable foreign-key enforcement (`setForeignKeyConstraintsEnabled(true)` / `PRAGMA foreign_keys = ON`) by default; verified with constraint-violation regression tests without requiring manual `PRAGMA` | Phase 4.5 |
| Trigger explorer & discovery | Done | P1 | Phase 2 metadata & Phase 3 Object explorer | `DatabaseObjectKind.TRIGGER` exposed in `sqlite_master` discovery, displaying target table and `definitionSql` in `DatabaseExplorerSheet` | Phase 4.5 |
| Database integrity & foreign-key violation checker | Done | P1 | `SqliteExecutor` & FK enforcement | Dedicated diagnostics UI (`DatabaseToolsSheet`) running `PRAGMA integrity_check` and `PRAGMA foreign_key_check`, surfacing any corruptions or FK violations clearly | Phase 4.5 |
| Database backup, restore & external `.db` open/import | Done | P1 | `WelcomeScreen` & `DatabaseSelectorDialog` | Open/create/import external `.db`/`.sqlite` files via Android Storage Access Framework, export/backup active databases, and restore with confirmation | Phase 4.5 |
| Database maintenance & properties view | Done | P1 | `SqliteExecutor` | Dedicated UI (`DatabaseToolsSheet`) for `VACUUM`, `ANALYZE`, `REINDEX`, and database properties (SQLite version, page size, encoding, journal mode, `foreign_keys`, file size) | Phase 4.5 |
| Database attachment management (`ATTACH` / `DETACH`) | Done | P1 | `SqliteExecutor` | Capability-gated UI (`DatabaseToolsSheet`) for attaching and detaching secondary SQLite database files with alias management alongside SQL `ATTACH`/`DETACH` | Phase 4.5 |
| Extended schema inspection (`table_xinfo`, `index_xinfo`, constraints & views) | Done | P1 | Phase 4 Index Explorer | Inspect generated/hidden columns via `PRAGMA table_xinfo` (`[GEN]` badge) and expression/key index columns via `PRAGMA index_xinfo` | Phase 4.5 |
| End-to-end SQLite, Index & Phase 4 device regression | Done | P0 | Connected device/emulator | `ErdDiagramInstrumentedTest` and `SqlitePhase45InstrumentedTest` (FK enforcement, triggers, generated columns, index create/drop, integrity/FK checks, maintenance, attach/detach) verified on Pixel 9a | Phase 4.5 |

---

## Phase 5 — Relational Database Expansion

Validate that adding relational drivers requires no unnecessary modifications to the shared editor, workspace, or database platform.

| Item | Status | Priority | Dependencies | Acceptance Criteria | Milestone |
|---|---|---|---|---|---|
| PostgreSQL driver | Done | P1 | Phase 2 platform & Phase 3 workspace | Remote TLS/auth connection (including custom CA PEM), query execution, cancellation, multi-schema discovery, ERD, CRUD, indexes, JSONB/arrays, and dollar-quoting verified against PostgreSQL 17 | Phase 5 |
| MySQL & MariaDB drivers | Done | P1 | Phase 2 platform & PostgreSQL validation | Connection, TLS, execution, `DELIMITER` scripts, schema/trigger inspection, CRUD, indexes, and transactions verified against MySQL 8.1 and MariaDB 11 via MariaDB Connector/J | Phase 5 |
| SQL Server & Oracle drivers (later targets) | Planned | P2 | Phase 2 platform | Engine-specific auth, dialect, and execution integration via shared contracts | Phase 5 |

---

## Phase 6 — NoSQL & Alternative Query Experiences

Introduce dedicated, engine-appropriate query and browsing experiences without forcing NoSQL engines into SQL execution interfaces or relational result models.

| Item | Status | Priority | Dependencies | Acceptance Criteria | Milestone |
|---|---|---|---|---|---|
| Document database experience (MongoDB, CouchDB) | Planned | P1 | Phase 2 capabilities & Phase 3 workspace | Collection/document browsing, JSON/filter querying, and tree/JSON result views | Phase 6 |
| Key-value command experience (Redis, Valkey) | Planned | P1 | Phase 2 capabilities & Phase 3 workspace | Command-oriented REPL/editor, keyspace browsing, and value/TTL inspection | Phase 6 |
| Wide-column CQL experience (Cassandra, ScyllaDB) | Planned | P2 | Phase 2 capabilities & Phase 3 workspace | Keyspace/table inspection and CQL query execution | Phase 6 |

---

## Phase 7 — Quality, Adaptive UX & Release

Schedule additional analytical engines (such as DuckDB and ClickHouse) according to demand and feasibility.

| Item | Status | Priority | Dependencies | Acceptance Criteria | Milestone |
|---|---|---|---|---|---|
| Theme, font, syntax color & soft-wrap settings UI | Planned | P2 | Phase 1 & Phase 3 | User-configurable dark/light themes, font size, syntax colors, and soft-wrap toggle | Phase 7 |
| Tablet/foldable adaptive layouts & accessibility | Planned | P2 | Phase 3 workspace | Verified TalkBack labels, focus traversal, and multi-pane tablet/foldable layouts | Phase 7 |
| Performance/memory profiling & cross-engine reliability testing | Planned | P1 | Phases 2–6 | Verified memory, frame-time, and cancellation/error handling across supported engines | Phase 7 |
| Release packaging, signing & upgrade documentation | Planned | P1 | All prior phases | R8/ProGuard rules verified, release signing configured, and install/upgrade docs published | Phase 7 |
| Analytical engine targets (DuckDB, ClickHouse) | Planned | P2 | Phase 2 platform & demand validation | Evaluated and scheduled based on Android feasibility and user demand | Phase 7 |
