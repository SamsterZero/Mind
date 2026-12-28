# Editor Architecture

Mind separates its SQL editor into three independent layers so that text logic, persistence, and UI can be tested and evolved independently.

## 1. Pure-Kotlin Editor Core (`com.mysteriouszero.mind.editor.core`)

Zero `android.*` or `androidx.compose.*` dependencies:

| Component | Responsibility |
|---|---|
| `TextDocument` / `TextSelection` | Immutable text snapshot with `lineStarts` index for $O(\log L)$ offset-to-line lookup |
| `UndoManager` | Bounded undo/redo stack with coalescing, barriers (`allowCoalesce = false`), and unrecorded-edit rebasing |
| `SqlLexer` | Single-pass, line-stateful SQLite-first tokenizer |
| `IncrementalHighlighter` | Per-line token cache with $O(\log L)$ diffing and early-exit state convergence |
| `FindReplaceEngine` | Case-sensitive/insensitive search on `CharSequence`, wrap-around next/prev, and replace-all |
| `SmartEditHelper` | Leading-indent extraction, context-aware bracket/quote pairing, word & line selection |
| `EditorBufferOps` | Synchronous indent, outdent, indentation-preserving `-- ` comment toggle, duplicate, and line selection |
| `EditorController` | Pure-Kotlin coordinator for commands, Unicode-aware backspace, and unit testing |

## 2. Draft & Preference Persistence (`com.mysteriouszero.mind.feature.editor.data`)

`DocumentDraftRepository` writes `active_query.sql`, `active_query.meta`, and `editor_prefs.meta` atomically to app-private storage on `Dispatchers.IO`. Large SQL buffers and undo histories are never stored in `SavedStateHandle` or Activity `Bundle`s.

## 3. Compose UI (`com.mysteriouszero.mind.feature.editor.ui`)

- **`EditorViewModel`**: Treats `TextFieldState` as the single authoritative source of truth for text and selection, runs `TextDocument` + `IncrementalHighlighter` on `Dispatchers.Default` with monotonic `HighlightSnapshot.revision` guards, manages Find & Replace state, and isolates the 5K-line benchmark buffer.
- **`SqlEditor`**: Wraps `BasicTextField(state)` with **JetBrains Mono** (`JetBrainsMonoFontFamily` in `EditorFont.kt`), smart `InputTransformation` (auto-indent, context-aware bracket/quote pairing), and viewport-scoped `OutputTransformation` (syntax colors + search highlights).
- **`LineNumberGutter`**: Pre-measures **JetBrains Mono** digits `0..9` once and renders visible line numbers in `Canvas` with zero per-frame `TextMeasurer` allocations.
- **`SqlWorkspace`**: Hosts the top bar (`query.sql` indicator, cursor/lex stats, Find & Run actions), collapsible `FindReplaceBar`, and horizontally scrollable editing toolbar.

## Deferred / Known Limitations

- **Soft-wrap toggle:** Currently uses horizontal scrolling; a user-facing soft-wrap preference/toggle is deferred.
- **On-device Gboard/IME & profiler verification:** Automated JVM/ViewModel tests cover buffer logic, preferences, and stale-highlight guards; real-device Gboard composition and HWUI profiling remain to be run on a connected device/emulator.
