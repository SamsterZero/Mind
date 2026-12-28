# Mind

An editor-centric native Android SQL client built with Kotlin and Jetpack Compose.

**Current Status:** Phase 2 — SQL Execution (SQLite connectivity, statement splitting, and results table). See [ROADMAP.md](ROADMAP.md) for milestones, dependencies, and upcoming work.

## Implemented Capabilities

- **Custom SQL Editor (`BasicTextField` + `TextFieldState`)** with **JetBrains Mono** query typography, native Android IME / Gboard support, and explicit restoration lock (`isRestoring`)
- **Incremental Line-Stateful SQL Lexer** (`Dispatchers.Default`) with monotonic revision guards and viewport-scoped syntax highlighting
- **Zero-Allocation Line Number Gutter** using pre-measured digit glyphs
- **Find & Replace Bar** with case-sensitive toggle, wrap-around match navigation, `replaceCurrent`, and `replaceAll`
- **Smart Editing:** auto-indentation on newline, context-aware bracket/quote auto-pairing & skip-over, word/line selection, indent/outdent, indentation-preserving `-- ` line commenting, and line duplication
- **Hardware Keyboard Shortcuts** (`Ctrl/Cmd+Z`, `Ctrl/Cmd+Y`, `Ctrl/Cmd+F`, `Ctrl/Cmd+H`, `Ctrl/Cmd+L`, `Ctrl/Cmd+/`, `Ctrl/Cmd+D`, `Tab`, `Shift+Tab`)
- **Thread-Safe File-Backed Persistence:** `Mutex`-serialized draft, cursor selection, and `EditorPreferences` recovery across rotation and process death without Activity `Bundle` bloat
- **SQLite Execution & Results:** `SqlExecutor` / `SqliteExecutor` with `CancellationSignal`, multi-statement transaction wrapping & rollback, `SqlStatementSplitter` (comments, escaped quotes, `[brackets]`, `?1`/`:name` params), `DatabaseSelectorDialog` (`.db` files & `:memory:`), and collapsible `QueryResultsPanel` with multi-statement navigation, distinct `NULL` rendering, timing, and statement-offset errors

## Tech Stack

- **Language:** Kotlin (`2.5.0`)
- **UI:** Jetpack Compose (Material 3, Compose BOM `2026.12.00`)
- **Architecture:** Pure-Kotlin `editor.core` + `EditorSession` / `AndroidViewModel` + `DocumentDraftRepository`
- **Build System:** Gradle Kotlin DSL (AGP `9.5.3`)
- **SDK Configuration:** `compileSdk` 37.2, `minSdk` 37, `targetSdk` 37 (JVM target 17; daemon toolchain 25)

## Build, Test & Lint

```bash
# Build debug APK
./gradlew assembleDebug

# Run JVM unit tests (includes 1.7 MB incremental lexing, concurrency & ViewModel session tests)
./gradlew testDebugUnitTest

# Compile Android instrumentation tests
./gradlew compileDebugAndroidTestKotlin

# Run Android Lint
./gradlew lintDebug
```

## Continuous Integration

Pull requests to `main` and pushes to `main` / `feat/**` are validated by [Android CI](.github/workflows/ci.yml) across five checks:

1. **Gradle Wrapper Validation** (`gradle/actions/wrapper-validation`)
2. **Kotlin Compile & Unit Tests** (`compileDebugKotlin testDebugUnitTest`)
3. **Assemble Debug APK** (`assembleDebug`)
4. **Compile Instrumentation Tests** (`compileDebugAndroidTestKotlin`)
5. **Android Lint** (`lintDebug`)

## Documentation

- [Development Roadmap](ROADMAP.md)
- [Wiki Home](docs/wiki/Home.md)
- [Editor Architecture](docs/wiki/Editor-Architecture.md)
- [Database Execution](docs/wiki/Database-Execution.md)
- [Keyboard Shortcuts](docs/wiki/Keyboard-Shortcuts.md)
- [ADR 0001: Editor Architecture](docs/adr/0001-editor-architecture.md)
- [ADR 0002: Draft Persistence & Background Lexing](docs/adr/0002-draft-persistence-and-background-lexing.md)

## Contributing

Contributions are welcome! Please read [CONTRIBUTING.md](CONTRIBUTING.md) and our [Code of Conduct](CODE_OF_CONDUCT.md) before opening a pull request.

## Security

If you discover a security vulnerability, please see [SECURITY.md](SECURITY.md) for reporting instructions.
