# Mind

An editor-centric native Android SQL client built with Kotlin and Jetpack Compose.

## Features (Phase 0 & Phase 1)

- **Custom SQL Editor (`BasicTextField` + `TextFieldState`)** with native Android IME / Gboard support
- **Incremental Line-Stateful SQL Lexer** (`Dispatchers.Default`) with viewport-scoped syntax highlighting
- **Zero-Allocation Line Number Gutter** using pre-measured digit glyphs
- **Find & Replace Bar** with case-sensitive toggle, match navigation, and replace-all
- **Smart Editing:** auto-indentation on newline, bracket/quote auto-pairing & skip-over, word/line selection, indent/outdent, line commenting, and line duplication
- **Hardware Keyboard Shortcuts** (`Ctrl/Cmd+Z`, `Ctrl/Cmd+Y`, `Ctrl/Cmd+F`, `Ctrl/Cmd+H`, `Ctrl/Cmd+L`, `Ctrl/Cmd+/`, `Ctrl/Cmd+D`, `Tab`, `Shift+Tab`)
- **Crash-Safe Draft Persistence:** file-backed recovery (`DocumentDraftRepository`) across rotation and process death without Activity `Bundle` bloat

## Tech Stack

- **Language:** Kotlin (`2.5.0`)
- **UI:** Jetpack Compose (Material 3, Compose BOM `2026.12.00`)
- **Architecture:** Pure-Kotlin `editor.core` + `AndroidViewModel` + `DocumentDraftRepository`
- **Build System:** Gradle Kotlin DSL (AGP `9.5.3`)
- **Target / Min SDK:** Android 37 (`compileSdk` 37.2, `minSdk` 37, `targetSdk` 37)
- **JVM Target:** Java 17

## Project Structure

```text
Mind/
├── .github/                              # CODEOWNERS, PR & issue templates
├── docs/
│   ├── adr/                              # Architecture Decision Records
│   └── wiki/                             # Developer & user documentation
├── app/
│   ├── build.gradle.kts                  # App module configuration & dependencies
│   └── src/main/java/com/mysteriouszero/mind/
│       ├── core/designsystem/            # Material 3 theme, colors, typography, shapes
│       ├── editor/core/                  # Pure-Kotlin editor engine (no Android/Compose)
│       └── feature/editor/
│           ├── data/                     # File-backed draft persistence
│           └── ui/                       # ViewModel, SqlWorkspace, SqlEditor, Gutter
├── gradle/
│   └── libs.versions.toml                # Version catalog
├── build.gradle.kts                      # Top-level Gradle configuration
└── settings.gradle.kts                   # Project settings and module includes
```

## Getting Started

### Prerequisites

- Android Studio (compatible with AGP `9.5.3` and JDK 17)
- Android SDK 37

### Build & Test

```bash
# Build debug APK
./gradlew assembleDebug

# Run unit tests (including 1.7 MB incremental lexing & draft persistence tests)
./gradlew testDebugUnitTest

# Compile Android instrumentation tests
./gradlew compileDebugAndroidTestKotlin
```

## Documentation

- [Wiki Home](docs/wiki/Home.md)
- [Editor Architecture](docs/wiki/Editor-Architecture.md)
- [Keyboard Shortcuts](docs/wiki/Keyboard-Shortcuts.md)
- [ADR 0001: Editor Architecture](docs/adr/0001-editor-architecture.md)
- [ADR 0002: Draft Persistence & Background Lexing](docs/adr/0002-draft-persistence-and-background-lexing.md)

## Contributing

Contributions are welcome! Please read [CONTRIBUTING.md](CONTRIBUTING.md) and our [Code of Conduct](CODE_OF_CONDUCT.md) before opening a pull request.

## Security

If you discover a security vulnerability, please see [SECURITY.md](SECURITY.md) for reporting instructions.
