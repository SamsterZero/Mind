# Android Mind — Development Roadmap

Mind is an editor-centric native Android SQL client built with Kotlin and Jetpack Compose. This document is the single source of truth for project milestones, dependencies, and priorities.

## Overview

- **Current Milestone:** Phase 2 — SQL Execution (SQLite connectivity & query runner)
- **Immediate Next Milestone:** Phase 3 — Database Workspace (multi-tab editor & schema explorer)
- **Known Technical Debt:**
  - `TextDocument.fromString` performs an $O(N)$ newline scan on `Dispatchers.Default` per edit; for multi-megabyte scripts, incremental line-offset splicing or a rope/piece-table will be needed.
  - `app/build.gradle.kts` currently sets `minSdk = 37` (from initial commit `2f128a2`); `editor.core` and `SqlEditor` do not require API 37-only APIs, so lowering `minSdk` to API 29 (Android 10+) should be evaluated explicitly in a dedicated compatibility PR.
  - Soft-wrap preference/toggle is deferred; horizontal scrolling is currently used.
  - Real-device Gboard/IME composition, HWUI profiling, and on-device `androidTest` execution remain to be verified on physical hardware/emulator.
- **Explicitly Out of Scope:**
  - Porting or mixing the Rust/GTK desktop implementation.
  - Adopting third-party editor libraries (e.g. Aardink) instead of the owned `editor.core` + `BasicTextField` architecture.
  - Additional database engines (PostgreSQL, MySQL, etc.) before the SQLite workflow is complete and dependable.
  - Desktop-style permanently visible sidebars on phones.

---

## Phase 0 — Foundation & Reliability

| Item | Status | Priority | Dependencies | Acceptance Criteria | Milestone |
|---|---|---|---|---|---|
| Pure-Kotlin editor core (`editor.core`) | Done | P0 | None | Zero `android.*` / `androidx.*` imports; unit tests pass for document, selection, undo/redo, and commands | Phase 0 |
| Compose `BasicTextField` + `TextFieldState` spike & ADR | Done | P0 | Editor core | [ADR 0001](docs/adr/0001-editor-architecture.md) recorded; prototype builds and renders | Phase 0 |
| File-backed draft persistence & `EditorViewModel` | Done | P0 | Editor core | Active SQL text and selection saved atomically to `filesDir/drafts/` with a `Mutex`; zero document/undo data in Activity `Bundle`; [ADR 0002](docs/adr/0002-draft-persistence-and-background-lexing.md) recorded | Phase 0 |
| GitHub Actions CI pipeline | Done | P0 | Gradle wrapper | `.github/workflows/ci.yml` validates wrapper, unit tests, debug APK assembly, `androidTest` compilation, and `lintDebug` | Phase 0 |
| Build & architecture documentation | Done | P1 | None | `README.md`, `CONTRIBUTING.md`, `CODE_OF_CONDUCT.md`, `SECURITY.md`, and `docs/wiki/` present and accurate | Phase 0 |
| Android 10+ (`minSdk = 29`) compatibility audit | Planned | P1 | Phase 0 CI | Explicit decision and verification of `minSdk` without breaking Compose/SDK compatibility | Phase 0 |

---

## Phase 1 — SQL Editor

| Item | Status | Priority | Dependencies | Acceptance Criteria | Milestone |
|---|---|---|---|---|---|
| Incremental line-stateful SQL lexer & viewport highlighting | Done | P0 | Phase 0 editor core | `IncrementalHighlighter` re-lexes only affected lines until state converges; verified on 1.7 MB (30k-line) SQL doc in unit tests | Phase 1 |
| Zero-allocation `LineNumberGutter` & current-line highlight | Done | P0 | `SqlEditor` | Pre-measured `0..9` digit glyphs drawn in `Canvas`; no per-frame `TextMeasurer.measure` calls | Phase 1 |
| Authoritative `TextFieldState` & restoration lock | Done | P0 | `EditorSession` / `DocumentDraftRepository` | Editing commands read `activeState.text` synchronously; `isRestoring` prevents user-edit overwrite during draft load | Phase 1 |
| Indentation-preserving `-- ` comment toggle & buffer ops | Done | P0 | `EditorBufferOps` | Preserves leading whitespace, handles blank lines and trailing newline selections, tested in `EditorBufferOpsTest` | Phase 1 |
| Find & Replace bar and `FindReplaceEngine` | Done | P0 | `EditorSession` / `SqlWorkspace` | Case-sensitive toggle, wrap-around next/prev, `replaceCurrent`, `replaceAll`, zero full-doc `String` copy in `findAll` | Phase 1 |
| Smart editing (`InputTransformation`) & preferences persistence | Done | P1 | `SmartEditHelper` / `DocumentDraftRepository` | Auto-indent on newline, context-aware bracket/quote pairing, skip-over, empty-pair backspace, persisted `EditorPreferences` | Phase 1 |
| Hardware keyboard shortcuts & compact editing toolbar | Done | P1 | `DefaultKeyBindings` / `SqlWorkspace` | `Undo`, `Redo`, `Tab`, `Shift-Tab`, `Comment`, `Line`, `Find`, `Replace`, `Duplicate` wired | Phase 1 |
| On-device Gboard/IME & HWUI profiler verification | In Progress | P0 | Physical device or emulator | Verified continuous typing, rotation, app switch, force-stop recovery, and <16 ms frame times on device | Phase 1 |

---

## Phase 2 — SQL Execution

| Item | Status | Priority | Dependencies | Acceptance Criteria | Milestone |
|---|---|---|---|---|---|
| SQLite database file open/create & connection interface | Done | P0 | Phase 1 editor | `SqlExecutor` interface + `SqliteExecutor` open/create `.db` files and `:memory:` DBs; `DatabaseSelectorDialog` wired | Phase 2 |
| Statement execution, cancellation & transaction handling | Done | P0 | SQLite integration | `SqlStatementSplitter` + `SqliteExecutor` execute scripts on `Dispatchers.IO` with `CancellationSignal` and explicit transactions | Phase 2 |
| Parameterized query support | In Progress | P1 | SQLite integration | `SqlStatementSplitter.bindParameters` tested for `?`, `?1`, `:name`, `@name`, `$name`; UI parameter input dialog deferred | Phase 2 |
| Query results table, execution timing & error reporting | Done | P0 | Statement execution | `QueryResultsPanel` navigates multi-statement results, shows distinct `NULL` styling, execution duration, and statement start offset | Phase 2 |
| On-device `SqliteExecutor` integration verification | In Progress | P0 | Connected device/emulator | `SqliteExecutorInstrumentedTest` written & compiled; execution on Android device/emulator still pending | Phase 2 |

---

## Phase 3 — Database Workspace

| Item | Status | Priority | Dependencies | Acceptance Criteria | Milestone |
|---|---|---|---|---|---|
| Multi-tab SQL workspace & unsaved-change protection | Planned | P1 | Phase 1 & Phase 2 | Create, rename, close tabs; unsaved indicators; session recovery across restarts | Phase 3 |
| Compact mobile-first navigation & connection selector | Planned | P1 | Multi-tab workspace | Collapsible secondary panels on phones; editor retains majority of screen space | Phase 3 |
| Schema explorer (tables, views, columns, indexes, constraints) | Planned | P1 | Phase 2 SQLite | Browse database objects and inspect table schemas/data without permanent phone sidebar | Phase 3 |
| Row-level CRUD operations & `NULL` handling | Planned | P2 | Schema explorer | Insert, edit, and delete rows with distinct `NULL` vs empty-string representation and confirmation on destructive actions | Phase 3 |

---

## Phase 4 — Import, Export & Productivity

| Item | Status | Priority | Dependencies | Acceptance Criteria | Milestone |
|---|---|---|---|---|---|
| CSV import & CSV/JSON export | Planned | P1 | Phase 2 & Phase 3 | Export query results/tables to CSV/JSON and import CSV into SQLite tables | Phase 4 |
| Query history & saved queries | Planned | P1 | Phase 2 execution | Searchable query history and reusable saved query library | Phase 4 |
| SQL language intelligence (SQLite completion, diagnostics, formatting) | Planned | P1 | Phase 1 lexer | Keyword/function/table/column completion, bracket matching, basic diagnostics, and formatting | Phase 4 |

---

## Phase 5 — Quality & Release

| Item | Status | Priority | Dependencies | Acceptance Criteria | Milestone |
|---|---|---|---|---|---|
| Theme, font, syntax color & soft-wrap settings UI | Planned | P2 | Phase 1 & Phase 3 | User-configurable dark/light themes, font size, syntax colors, and soft-wrap toggle | Phase 5 |
| Tablet/foldable adaptive layouts & accessibility | Planned | P2 | Phase 3 workspace | Verified TalkBack labels, focus traversal, and multi-pane tablet layouts | Phase 5 |
| Performance/memory profiling & release packaging | Planned | P1 | All prior phases | R8/ProGuard rules verified, release signing configured, and upgrade/install docs published | Phase 5 |
