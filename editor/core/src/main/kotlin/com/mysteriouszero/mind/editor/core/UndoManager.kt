package com.mysteriouszero.mind.editor.core

/**
 * Single reversible edit record for undo/redo history.
 */
data class UndoEntry(
    val edit: TextEdit,
    val inverseEdit: TextEdit,
    val selectionBefore: TextSelection,
    val selectionAfter: TextSelection,
    val timestampMs: Long,
)

/**
 * Bounded undo/redo stack with time- and adjacency-based coalescing for typing and deletion.
 * Independent of Compose UI and Android framework classes.
 */
class UndoManager(
    private val maxEntries: Int = 200,
    private val coalesceWindowMs: Long = 800L,
) {
    private val undoStack = ArrayDeque<UndoEntry>()
    private val redoStack = ArrayDeque<UndoEntry>()
    private var coalescingBroken = false

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()
    val undoCount: Int get() = undoStack.size
    val redoCount: Int get() = redoStack.size

    fun breakCoalescing() {
        coalescingBroken = true
    }

    fun record(entry: UndoEntry, allowCoalesce: Boolean = true) {
        redoStack.clear()

        val previous = undoStack.lastOrNull()
        if (allowCoalesce && !coalescingBroken && previous != null && canCoalesce(previous, entry)) {
            undoStack.removeLast()
            undoStack.addLast(merge(previous, entry))
        } else {
            if (undoStack.size >= maxEntries) {
                undoStack.removeFirst()
            }
            undoStack.addLast(entry)
        }
        coalescingBroken = !allowCoalesce
    }

    /**
     * Rebases or invalidates undo/redo entries after an unrecorded [TextEdit] so that
     * subsequent undo/redo operations do not use stale offsets or overwrite unrecorded changes.
     */
    fun rebaseAfterUnrecordedEdit(edit: TextEdit) {
        val delta = edit.insertedLength - edit.deletedLength
        coalescingBroken = true

        rebaseStack(undoStack, delta, edit.start, edit.end, useInverseRange = true)
        rebaseStack(redoStack, delta, edit.start, edit.end, useInverseRange = false)
    }

    private fun rebaseStack(
        stack: ArrayDeque<UndoEntry>,
        delta: Int,
        editStart: Int,
        editEnd: Int,
        useInverseRange: Boolean,
    ) {
        if (stack.isEmpty()) return
        val updated = ArrayList<UndoEntry>(stack.size)
        for (entry in stack) {
            val activeRange = if (useInverseRange) entry.inverseEdit else entry.edit
            when {
                editEnd <= activeRange.start -> {
                    updated.add(entry.shiftBy(delta))
                }
                editStart >= activeRange.end -> {
                    updated.add(entry)
                }
                else -> {
                    // Unrecorded edit overlaps this entry's range; drop it to preserve the unrecorded change.
                }
            }
        }
        stack.clear()
        for (entry in updated) {
            stack.addLast(entry)
        }
    }

    private fun UndoEntry.shiftBy(delta: Int): UndoEntry = UndoEntry(
        edit = edit.copy(start = edit.start + delta, end = edit.end + delta),
        inverseEdit = inverseEdit.copy(start = inverseEdit.start + delta, end = inverseEdit.end + delta),
        selectionBefore = TextSelection(
            anchor = selectionBefore.anchor + delta,
            active = selectionBefore.active + delta,
        ),
        selectionAfter = TextSelection(
            anchor = selectionAfter.anchor + delta,
            active = selectionAfter.active + delta,
        ),
        timestampMs = timestampMs,
    )

    fun undo(): UndoEntry? {
        val entry = undoStack.removeLastOrNull() ?: return null
        redoStack.addLast(entry)
        coalescingBroken = true
        return entry
    }

    fun redo(): UndoEntry? {
        val entry = redoStack.removeLastOrNull() ?: return null
        undoStack.addLast(entry)
        coalescingBroken = true
        return entry
    }

    fun clear() {
        undoStack.clear()
        redoStack.clear()
        coalescingBroken = false
    }

    private fun canCoalesce(prev: UndoEntry, next: UndoEntry): Boolean {
        if (next.timestampMs - prev.timestampMs > coalesceWindowMs) return false

        // Coalesce consecutive single-character inserts at the end of the previous insert
        val prevIsInsert = prev.edit.deletedLength == 0 && prev.edit.insertedLength >= 1
        val nextIsSingleInsert = next.edit.deletedLength == 0 && next.edit.insertedLength == 1
        if (prevIsInsert && nextIsSingleInsert) {
            val prevEnd = prev.edit.start + prev.edit.insertedLength
            val prevChar = prev.edit.replacement.last()
            val nextChar = next.edit.replacement[0]
            if (next.edit.start == prevEnd && !prevChar.isWhitespace() && !nextChar.isWhitespace()) {
                return true
            }
        }

        // Coalesce consecutive single-character backspaces
        val prevIsDelete = prev.edit.insertedLength == 0 && prev.edit.deletedLength >= 1
        val nextIsSingleDelete = next.edit.insertedLength == 0 && next.edit.deletedLength == 1
        if (prevIsDelete && nextIsSingleDelete) {
            if (next.edit.end == prev.edit.start) {
                return true
            }
        }

        return false
    }

    private fun merge(prev: UndoEntry, next: UndoEntry): UndoEntry {
        val isInsert = prev.edit.deletedLength == 0 && next.edit.deletedLength == 0
        return if (isInsert) {
            val mergedText = prev.edit.replacement + next.edit.replacement
            val mergedEdit = TextEdit(prev.edit.start, prev.edit.end, mergedText)
            val mergedInverse = TextEdit(
                start = prev.edit.start,
                end = prev.edit.start + mergedText.length,
                replacement = "",
            )
            UndoEntry(
                edit = mergedEdit,
                inverseEdit = mergedInverse,
                selectionBefore = prev.selectionBefore,
                selectionAfter = next.selectionAfter,
                timestampMs = next.timestampMs,
            )
        } else {
            // Consecutive backspaces: next.edit.end == prev.edit.start
            val mergedDeleted = next.inverseEdit.replacement + prev.inverseEdit.replacement
            val mergedEdit = TextEdit(next.edit.start, prev.edit.end, "")
            val mergedInverse = TextEdit(next.edit.start, next.edit.start, mergedDeleted)
            UndoEntry(
                edit = mergedEdit,
                inverseEdit = mergedInverse,
                selectionBefore = prev.selectionBefore,
                selectionAfter = next.selectionAfter,
                timestampMs = next.timestampMs,
            )
        }
    }
}
