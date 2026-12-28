# ADR 0002: File-Backed Draft Persistence & Background Lexing

- **Status:** Accepted
- **Date:** 2026-12-28
- **Scope:** Performance & stability hardening (Phase 0 -> Phase 1)

## Context

Testing large SQL documents (~1.7 MB / 30,000 lines) revealed two critical issues:

1. **`TransactionTooLargeException` (`data parcel size 1779356 bytes`):** `rememberTextFieldState` uses `rememberSaveable`, which serializes the entire text buffer and undo/redo history into the Activity `Bundle`.
2. **Main-thread frame drops & >4s HWUI stalls:** `TextDocument.fromString` and `IncrementalHighlighter.update` ran synchronously on `Dispatchers.Main`, `LineNumberGutter` called `textMeasurer.measure` per visible line on every frame, and `OutputTransformation` was recreated on every keystroke.

## Decisions

1. **Own `TextFieldState` in `EditorViewModel`:** Survives configuration changes in memory without `Bundle` serialization.
2. **Atomic File-Backed Persistence (`DocumentDraftRepository`):** Persists the active SQL text (`active_query.sql`) and lightweight cursor offsets (`active_query.meta`) to `filesDir/drafts/` on `Dispatchers.IO`, debounced on edits and flushed on `Lifecycle.Event.ON_STOP` and `onCleared()`.
3. **Background Lexing (`Dispatchers.Default`):** `EditorViewModel` computes `TextDocument` and `IncrementalHighlighter.update` off the main thread and publishes immutable `HighlightSnapshot`s.
4. **Isolated Benchmark Buffer:** The 5K-line benchmark uses a separate in-memory `TextFieldState` with empty undo history and is never written to `DocumentDraftRepository`.
