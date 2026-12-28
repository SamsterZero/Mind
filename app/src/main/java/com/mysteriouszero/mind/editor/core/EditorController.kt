package com.mysteriouszero.mind.editor.core

/**
 * Pure-Kotlin editor state coordinator independent of Compose UI and Android APIs.
 * Manages [TextDocument], [TextSelection], [UndoManager], and [IncrementalHighlighter].
 */
class EditorController(
    initialText: String = "",
    private val tabSize: Int = 4,
    private val clockMs: () -> Long = System::currentTimeMillis,
) {
    var document: TextDocument = TextDocument.fromString(initialText)
        private set

    var selection: TextSelection = TextSelection.Zero
        private set

    val highlighter = IncrementalHighlighter()
    private val undoManager = UndoManager()

    var lastHighlightStats: HighlightUpdateStats = highlighter.update(document)
        private set

    val canUndo: Boolean get() = undoManager.canUndo
    val canRedo: Boolean get() = undoManager.canRedo

    fun setSelection(newSelection: TextSelection) {
        val clamped = newSelection.clamped(document.length)
        if (clamped != selection) {
            selection = clamped
            undoManager.breakCoalescing()
        }
    }

    fun replaceText(
        start: Int,
        end: Int,
        replacement: String,
        newSelection: TextSelection? = null,
        recordUndo: Boolean = true,
        allowCoalesce: Boolean = true,
    ) {
        val safeStart = start.coerceIn(0, document.length)
        val safeEnd = end.coerceIn(safeStart, document.length)
        val oldDoc = document
        val deletedText = oldDoc.text.substring(safeStart, safeEnd)
        if (deletedText == replacement) {
            val targetSelection = (newSelection ?: TextSelection(safeStart + replacement.length))
                .clamped(document.length)
            setSelection(targetSelection)
            return
        }

        val edit = TextEdit(safeStart, safeEnd, replacement)
        val inverse = TextEdit(safeStart, safeStart + replacement.length, deletedText)
        val selBefore = selection
        val selAfter = (newSelection ?: TextSelection(safeStart + replacement.length))
            .clamped(oldDoc.length - (safeEnd - safeStart) + replacement.length)

        val oldStartLine = oldDoc.offsetToPosition(safeStart).line
        val oldEndLine = oldDoc.offsetToPosition(safeEnd).line

        val newDoc = oldDoc.applyEdit(edit)
        val newEndLine = newDoc.offsetToPosition(safeStart + replacement.length).line

        document = newDoc
        selection = selAfter
        lastHighlightStats = highlighter.updateRange(
            document = newDoc,
            startLine = oldStartLine,
            oldEndLine = oldEndLine,
            newEndLine = newEndLine,
        )

        if (recordUndo) {
            undoManager.record(
                UndoEntry(
                    edit = edit,
                    inverseEdit = inverse,
                    selectionBefore = selBefore,
                    selectionAfter = selAfter,
                    timestampMs = clockMs(),
                ),
                allowCoalesce = allowCoalesce,
            )
        } else {
            undoManager.rebaseAfterUnrecordedEdit(edit)
        }
    }

    fun insertAtCursor(text: String) {
        replaceText(
            start = selection.start,
            end = selection.end,
            replacement = text,
        )
    }

    fun backspace() {
        if (!selection.isCollapsed) {
            replaceText(selection.start, selection.end, "")
            return
        }
        val pos = selection.start
        if (pos == 0) return
        val text = document.text
        val deleteStart = if (
            pos >= 2 &&
            text[pos - 1].isLowSurrogate() &&
            text[pos - 2].isHighSurrogate()
        ) {
            pos - 2
        } else {
            pos - 1
        }
        replaceText(deleteStart, pos, "")
    }

    fun undo(): Boolean {
        val entry = undoManager.undo() ?: return false
        applyInverseOrRedo(entry.inverseEdit, entry.selectionBefore)
        return true
    }

    fun redo(): Boolean {
        val entry = undoManager.redo() ?: return false
        applyInverseOrRedo(entry.edit, entry.selectionAfter)
        return true
    }

    fun execute(command: EditorCommand): Boolean = when (command) {
        EditorCommand.UNDO -> undo()
        EditorCommand.REDO -> redo()
        EditorCommand.SELECT_ALL -> {
            selection = TextSelection(0, document.length)
            undoManager.breakCoalescing()
            true
        }
        EditorCommand.SELECT_WORD -> {
            setSelection(SmartEditHelper.selectWordRange(document.text, selection.active))
            true
        }
        EditorCommand.SELECT_LINE -> {
            setSelection(SmartEditHelper.selectLineRange(document, selection.active))
            true
        }
        EditorCommand.INDENT -> indentSelectedLines()
        EditorCommand.OUTDENT -> outdentSelectedLines()
        EditorCommand.TOGGLE_LINE_COMMENT -> toggleLineComment()
        EditorCommand.DUPLICATE_LINE -> duplicateCurrentLine()
        EditorCommand.FIND, EditorCommand.REPLACE -> false
    }

    private fun applyInverseOrRedo(edit: TextEdit, targetSelection: TextSelection) {
        val oldDoc = document
        val oldStartLine = oldDoc.offsetToPosition(edit.start.coerceIn(0, oldDoc.length)).line
        val oldEndLine = oldDoc.offsetToPosition(edit.end.coerceIn(0, oldDoc.length)).line

        val newDoc = oldDoc.applyEdit(edit)
        val newEndLine = newDoc.offsetToPosition((edit.start + edit.replacement.length).coerceIn(0, newDoc.length)).line

        document = newDoc
        selection = targetSelection.clamped(newDoc.length)
        lastHighlightStats = highlighter.updateRange(
            document = newDoc,
            startLine = oldStartLine,
            oldEndLine = oldEndLine,
            newEndLine = newEndLine,
        )
    }

    private fun indentSelectedLines(): Boolean {
        val result = EditorBufferOps.indent(
            text = document.text,
            selStart = selection.start,
            selEnd = selection.end,
            preferences = EditorPreferences(tabSize = tabSize),
        )
        val edit = result.edit ?: return false
        replaceText(
            start = edit.start,
            end = edit.end,
            replacement = edit.replacement,
            newSelection = result.newSelection,
            allowCoalesce = false,
        )
        return true
    }

    private fun outdentSelectedLines(): Boolean {
        val result = EditorBufferOps.outdent(
            text = document.text,
            selStart = selection.start,
            selEnd = selection.end,
            preferences = EditorPreferences(tabSize = tabSize),
        )
        val edit = result.edit ?: return false
        replaceText(
            start = edit.start,
            end = edit.end,
            replacement = edit.replacement,
            newSelection = result.newSelection,
            allowCoalesce = false,
        )
        return true
    }

    private fun toggleLineComment(): Boolean {
        val result = EditorBufferOps.toggleLineComment(
            text = document.text,
            selStart = selection.start,
            selEnd = selection.end,
        )
        val edit = result.edit ?: return false
        replaceText(
            start = edit.start,
            end = edit.end,
            replacement = edit.replacement,
            newSelection = result.newSelection,
            allowCoalesce = false,
        )
        return true
    }

    private fun duplicateCurrentLine(): Boolean {
        val result = EditorBufferOps.duplicateLine(document.text, selection.active)
        val edit = result.edit ?: return false
        replaceText(
            start = edit.start,
            end = edit.end,
            replacement = edit.replacement,
            newSelection = result.newSelection,
            allowCoalesce = false,
        )
        return true
    }
}
