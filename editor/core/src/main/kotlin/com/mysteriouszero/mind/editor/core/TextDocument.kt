package com.mysteriouszero.mind.editor.core

/**
 * Represents a contiguous replacement in a [TextDocument].
 */
data class TextEdit(
    val start: Int,
    val end: Int,
    val replacement: String,
) {
    val deletedLength: Int get() = end - start
    val insertedLength: Int get() = replacement.length
}

/**
 * Immutable text document with an indexed line-start offset table for O(log L)
 * offset-to-line lookup and O(1) line-to-offset lookup.
 */
class TextDocument private constructor(
    val text: String,
    private val lineStarts: IntArray,
) {
    val length: Int get() = text.length
    val lineCount: Int get() = lineStarts.size

    fun lineStartOffset(line: Int): Int {
        require(line in 0 until lineCount) { "Line $line out of bounds (0..${lineCount - 1})" }
        return lineStarts[line]
    }

    fun lineEndOffset(line: Int, includeNewline: Boolean = false): Int {
        require(line in 0 until lineCount) { "Line $line out of bounds (0..${lineCount - 1})" }
        val nextStart = if (line + 1 < lineCount) lineStarts[line + 1] else text.length
        if (includeNewline || line + 1 >= lineCount) return nextStart
        return if (nextStart > lineStarts[line] && text[nextStart - 1] == '\n') {
            nextStart - 1
        } else {
            nextStart
        }
    }

    fun lineText(line: Int): String {
        val start = lineStartOffset(line)
        val end = lineEndOffset(line, includeNewline = false)
        return text.substring(start, end)
    }

    fun offsetToPosition(offset: Int): TextPosition {
        val clamped = offset.coerceIn(0, text.length)
        var low = 0
        var high = lineStarts.size - 1
        while (low <= high) {
            val mid = (low + high) ushr 1
            val start = lineStarts[mid]
            if (start <= clamped) {
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        val line = high.coerceAtLeast(0)
        return TextPosition(line = line, column = clamped - lineStarts[line])
    }

    fun positionToOffset(line: Int, column: Int): Int {
        if (lineCount == 0) return 0
        val clampedLine = line.coerceIn(0, lineCount - 1)
        val start = lineStartOffset(clampedLine)
        val end = lineEndOffset(clampedLine, includeNewline = false)
        return (start + column.coerceAtLeast(0)).coerceAtMost(end)
    }

    fun applyEdit(edit: TextEdit): TextDocument {
        val safeStart = edit.start.coerceIn(0, text.length)
        val safeEnd = edit.end.coerceIn(safeStart, text.length)
        val updated = buildString(text.length - (safeEnd - safeStart) + edit.replacement.length) {
            append(text, 0, safeStart)
            append(edit.replacement)
            append(text, safeEnd, text.length)
        }
        return fromString(updated)
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TextDocument) return false
        return text == other.text
    }

    override fun hashCode(): Int = text.hashCode()

    companion object {
        val Empty = TextDocument("", intArrayOf(0))

        fun fromString(text: String): TextDocument {
            if (text.isEmpty()) return Empty
            val starts = ArrayList<Int>(maxOf(16, text.length / 32))
            starts.add(0)
            for (i in text.indices) {
                if (text[i] == '\n') {
                    starts.add(i + 1)
                }
            }
            return TextDocument(text, starts.toIntArray())
        }
    }
}
