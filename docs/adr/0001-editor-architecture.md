# ADR 0001: SQL Editor Architecture (Phase 0 Technical Spike)

- **Status:** Accepted
- **Date:** 2026-12-28
- **Scope:** Phase 0 — Editor architecture, Compose integration, and performance baseline

## Context

Mind is an editor-centric database client for Android. The SQL editor must deliver reliable Android IME behavior (Gboard composition, autocorrect/swipe, selection handles, cursor positioning, soft keyboard resizing) while supporting syntax highlighting, line numbers, undo/redo, hardware keyboard shortcuts, and responsive editing on large SQL scripts (thousands of lines) without external editor libraries.

## Decisions

### 1. Pure-Kotlin Editor Core (`com.mysteriouszero.mind.editor.core`)

All core editor responsibilities are implemented in pure Kotlin with zero `android.*` or `androidx.compose.*` imports:

- **`TextDocument` & `TextSelection`**: Immutable text snapshot with an `IntArray` line-start index for $O(\log L)$ offset-to-position lookup and $O(1)$ line-to-offset lookup.
- **`UndoManager`**: Bounded undo/redo stack with time- and adjacency-based coalescing for consecutive character inserts and backspaces.
- **`SqlLexer` & `IncrementalHighlighter`**: Single-pass, zero-regex, line-stateful SQL lexer (`NORMAL`, `IN_BLOCK_COMMENT`, `IN_SINGLE_QUOTE_STRING`, `IN_DOUBLE_QUOTE_IDENTIFIER`) with per-line caching. When an edit occurs, re-lexing starts at the edited line and stops as soon as a line's outgoing `LexerLineState` matches the previously cached state past the edited region.
- **`EditorCommand` & `DefaultKeyBindings`**: Framework-agnostic command enum and hardware keyboard chord mapping.
- **`EditorController`**: Coordinates document edits, selection, undo/redo, and incremental highlighting for non-UI tests and programmatic command execution.

### 2. Compose UI Surface (`BasicTextField` with `TextFieldState`)

We use Compose Foundation's state-based `BasicTextField(state = TextFieldState, ...)`:

- **Why not a custom `Canvas` + custom `InputConnection`?** Implementing a custom `InputConnection` on Android is a major source of Gboard/IME bugs (composing spans, batch edits, cursor updates, accessibility, selection handles). `BasicTextField(TextFieldState)` delegates IME and selection handling to Compose Foundation's tested platform integration.
- **Syntax Highlighting via Viewport-Scoped `OutputTransformation`**: `IncrementalHighlighter` maintains the cached tokens per line. Inside `OutputTransformation`, we read `TextLayoutResult` + vertical scroll offset to query `highlighter.tokensInRange(...)` only for the visible lines, avoiding whole-document `AnnotatedString` rebuilds and off-screen `SpanStyle` allocations on every keystroke.
- **Line Numbers (`LineNumberGutter`)**: Drawn in a `Canvas` using `TextLayoutResult` line baselines and `TextDocument.offsetToPosition`, skipping wrapped visual continuation lines and culling off-screen lines.

## Performance Baseline

Verified via JVM unit benchmark (`IncrementalHighlighterTest.benchmark10kLinesIncrementalEdit`):

- Initial full lex of a 10,000-line SQL document (~550 KB) vs. incremental single-line edit on line 1.
- Editing a normal SQL line in a 10,000-line document re-lexes **1 line** (`linesRelexed == 1`, `totalLines == 10001`), keeping per-keystroke lexing $O(1)$ in the common case.

## Known Limitations & Technical Risks

1. **Snapshot `TextDocument.fromString` allocation on edit**: Currently `SqlEditor` rebuilds `TextDocument.fromString(newText)` on each `TextFieldState.text` change ($O(N)$ newline scan). Acceptable for typical scripts (<100 KB), but for multi-megabyte files in Phase 1 we should splice `lineStarts` incrementally or use a rope/gap-buffer.
2. **IME-aware Undo vs. `EditorController` Undo**: `BasicTextField(TextFieldState)` owns `textFieldState.undoState` (which tracks IME composing transactions). Programmatic commands (`INDENT`, `OUTDENT`, `TOGGLE_LINE_COMMENT`) in Phase 1 must mutate `TextFieldState.edit { ... }` cleanly so `undoState` records them as single undoable steps.
3. **Horizontal scroll + current-line highlight**: When horizontal scrolling is enabled on `BasicTextField`, `drawBehind` on the `decorator` highlights the text layout width rather than the full viewport width if lines are shorter than the screen; Phase 1 will refine full-bleed current-line highlight and soft-wrap toggle.
4. **Auto-indent & bracket/quote pairing**: Deferred to Phase 1 via `InputTransformation` once Phase 0 IME baseline is verified on device.
