package com.mysteriouszero.mind.editor.core

/**
 * Pure-Kotlin, synchronous editing operations that compute [TextEdit] and [TextSelection]
 * directly from the authoritative [CharSequence] buffer, never from a lagging highlight snapshot.
 */
object EditorBufferOps {

    data class BufferEditResult(
        val edit: TextEdit?,
        val newSelection: TextSelection,
    )

    fun offsetToPosition(text: CharSequence, offset: Int): TextPosition {
        val clamped = offset.coerceIn(0, text.length)
        var line = 0
        var lineStart = 0
        for (i in 0 until clamped) {
            if (text[i] == '\n') {
                line++
                lineStart = i + 1
            }
        }
        return TextPosition(line = line, column = clamped - lineStart)
    }

    fun lineStartOffset(text: CharSequence, offset: Int): Int {
        var i = offset.coerceIn(0, text.length)
        while (i > 0 && text[i - 1] != '\n') {
            i--
        }
        return i
    }

    fun lineEndOffset(text: CharSequence, offset: Int, includeNewline: Boolean = false): Int {
        var i = offset.coerceIn(0, text.length)
        while (i < text.length && text[i] != '\n') {
            i++
        }
        if (includeNewline && i < text.length && text[i] == '\n') {
            i++
        }
        return i
    }

    /**
     * Returns the `[blockStart, blockEnd)` character range covering all lines touched by
     * `[selStart, selEnd)`. If a non-collapsed selection ends at column 0 of a subsequent
     * line, that trailing line is excluded.
     */
    fun affectedLinesBlockRange(text: CharSequence, selStart: Int, selEnd: Int): Pair<Int, Int> {
        val minOff = minOf(selStart, selEnd).coerceIn(0, text.length)
        val maxOff = maxOf(selStart, selEnd).coerceIn(0, text.length)
        val blockStart = lineStartOffset(text, minOff)
        val effectiveEnd = if (maxOff > minOff && maxOff > 0 && text[maxOff - 1] == '\n') {
            maxOff - 1
        } else {
            maxOff
        }
        val blockEnd = lineEndOffset(text, effectiveEnd, includeNewline = false)
        return blockStart to blockEnd
    }

    fun indent(
        text: CharSequence,
        selStart: Int,
        selEnd: Int,
        preferences: EditorPreferences = EditorPreferences(),
    ): BufferEditResult {
        val indent = preferences.indentUnit()
        val minOff = minOf(selStart, selEnd).coerceIn(0, text.length)
        val maxOff = maxOf(selStart, selEnd).coerceIn(0, text.length)
        if (minOff == maxOff) {
            return BufferEditResult(
                edit = TextEdit(minOff, maxOff, indent),
                newSelection = TextSelection(minOff + indent.length),
            )
        }
        val (blockStart, blockEnd) = affectedLinesBlockRange(text, minOff, maxOff)
        val block = text.subSequence(blockStart, blockEnd).toString()
        val lines = block.split('\n')
        val replacement = lines.joinToString("\n") { indent + it }
        return BufferEditResult(
            edit = TextEdit(blockStart, blockEnd, replacement),
            newSelection = TextSelection(blockStart, blockStart + replacement.length),
        )
    }

    fun outdent(
        text: CharSequence,
        selStart: Int,
        selEnd: Int,
        preferences: EditorPreferences = EditorPreferences(),
    ): BufferEditResult {
        val minOff = minOf(selStart, selEnd).coerceIn(0, text.length)
        val maxOff = maxOf(selStart, selEnd).coerceIn(0, text.length)
        val (blockStart, blockEnd) = affectedLinesBlockRange(text, minOff, maxOff)
        val block = text.subSequence(blockStart, blockEnd).toString()
        val lines = block.split('\n')
        val tabSize = preferences.tabSize.coerceAtLeast(1)

        var changed = false
        val updatedLines = lines.map { line ->
            val removeCount = when {
                line.startsWith("\t") -> 1
                else -> line.take(tabSize).takeWhile { it == ' ' }.length
            }
            if (removeCount > 0) {
                changed = true
                line.substring(removeCount)
            } else {
                line
            }
        }
        if (!changed) {
            return BufferEditResult(edit = null, newSelection = TextSelection(selStart, selEnd))
        }
        val replacement = updatedLines.joinToString("\n")
        return BufferEditResult(
            edit = TextEdit(blockStart, blockEnd, replacement),
            newSelection = TextSelection(blockStart, blockStart + replacement.length),
        )
    }

    /**
     * Toggles `-- ` SQL line comments while preserving each line's leading whitespace.
     * Blank lines inside a multi-line selection are left untouched when other non-blank
     * lines exist; if all selected lines are blank, `-- ` is inserted after leading whitespace.
     */
    fun toggleLineComment(
        text: CharSequence,
        selStart: Int,
        selEnd: Int,
    ): BufferEditResult {
        val minOff = minOf(selStart, selEnd).coerceIn(0, text.length)
        val maxOff = maxOf(selStart, selEnd).coerceIn(0, text.length)
        val (blockStart, blockEnd) = affectedLinesBlockRange(text, minOff, maxOff)
        val block = text.subSequence(blockStart, blockEnd).toString()
        val lines = block.split('\n')
        val nonBlankLines = lines.filter { it.isNotBlank() }

        val shouldUncomment = if (nonBlankLines.isNotEmpty()) {
            nonBlankLines.all { it.trimStart().startsWith("--") }
        } else {
            false
        }

        val updated = if (shouldUncomment) {
            lines.map { line ->
                if (line.isBlank()) {
                    line
                } else {
                    val indentLen = line.indexOfFirst { !it.isWhitespace() }.let { if (it < 0) line.length else it }
                    if (line.startsWith("--", startIndex = indentLen)) {
                        val afterMarker = if (indentLen + 2 < line.length && line[indentLen + 2] == ' ') {
                            indentLen + 3
                        } else {
                            indentLen + 2
                        }
                        line.removeRange(indentLen, afterMarker)
                    } else {
                        line
                    }
                }
            }
        } else {
            val commentOnlyNonBlank = nonBlankLines.isNotEmpty()
            lines.map { line ->
                if (commentOnlyNonBlank && line.isBlank()) {
                    line
                } else {
                    val indentLen = line.indexOfFirst { !it.isWhitespace() }.let { if (it < 0) line.length else it }
                    buildString(line.length + 3) {
                        append(line, 0, indentLen)
                        append("-- ")
                        append(line, indentLen, line.length)
                    }
                }
            }
        }

        val replacement = updated.joinToString("\n")
        val newSel = if (minOff == maxOff && lines.size == 1) {
            val delta = replacement.length - block.length
            TextSelection((minOff + delta).coerceIn(blockStart, blockStart + replacement.length))
        } else {
            TextSelection(blockStart, blockStart + replacement.length)
        }
        return BufferEditResult(
            edit = TextEdit(blockStart, blockEnd, replacement),
            newSelection = newSel,
        )
    }

    fun duplicateLine(text: CharSequence, cursorOffset: Int): BufferEditResult {
        val clamped = cursorOffset.coerceIn(0, text.length)
        val lineStart = lineStartOffset(text, clamped)
        val lineEnd = lineEndOffset(text, clamped, includeNewline = false)
        val lineText = text.subSequence(lineStart, lineEnd).toString()
        val insertion = "\n$lineText"
        return BufferEditResult(
            edit = TextEdit(lineEnd, lineEnd, insertion),
            newSelection = TextSelection(lineEnd + insertion.length),
        )
    }

    fun selectLine(text: CharSequence, cursorOffset: Int): TextSelection {
        val clamped = cursorOffset.coerceIn(0, text.length)
        val start = lineStartOffset(text, clamped)
        val end = lineEndOffset(text, clamped, includeNewline = true)
        return TextSelection(start, end)
    }
}
