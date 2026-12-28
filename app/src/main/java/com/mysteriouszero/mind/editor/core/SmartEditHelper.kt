package com.mysteriouszero.mind.editor.core

/**
 * Pure-Kotlin helpers for auto-indentation, bracket/quote pairing, and word/line selection.
 */
object SmartEditHelper {

    fun leadingIndentAt(text: CharSequence, offset: Int): String {
        if (text.isEmpty()) return ""
        val clamped = offset.coerceIn(0, text.length)
        var lineStart = clamped
        while (lineStart > 0 && text[lineStart - 1] != '\n') {
            lineStart--
        }
        var indentEnd = lineStart
        while (indentEnd < clamped && (text[indentEnd] == ' ' || text[indentEnd] == '\t')) {
            indentEnd++
        }
        return text.subSequence(lineStart, indentEnd).toString()
    }

    fun matchingCloseFor(open: Char): Char? = when (open) {
        '(' -> ')'
        '[' -> ']'
        '\'' -> '\''
        '"' -> '"'
        '`' -> '`'
        else -> null
    }

    fun isClosingDelimiter(ch: Char): Boolean =
        ch == ')' || ch == ']' || ch == '\'' || ch == '"' || ch == '`'

    fun isAutoPair(open: Char, close: Char): Boolean =
        matchingCloseFor(open) == close

    fun selectWordRange(text: CharSequence, offset: Int): TextSelection {
        if (text.isEmpty()) return TextSelection.Zero
        val pos = offset.coerceIn(0, text.length - 1)
        if (!text[pos].isWordChar()) {
            // If cursor is right after a word, select that word
            if (offset > 0 && text[offset - 1].isWordChar()) {
                return selectWordRange(text, offset - 1)
            }
            return TextSelection(pos, (pos + 1).coerceAtMost(text.length))
        }
        var start = pos
        while (start > 0 && text[start - 1].isWordChar()) start--
        var end = pos + 1
        while (end < text.length && text[end].isWordChar()) end++
        return TextSelection(start, end)
    }

    fun selectLineRange(document: TextDocument, offset: Int): TextSelection {
        val line = document.offsetToPosition(offset).line
        val start = document.lineStartOffset(line)
        val end = document.lineEndOffset(line, includeNewline = true)
        return TextSelection(start, end)
    }

    private fun Char.isWordChar(): Boolean = isLetterOrDigit() || this == '_' || this == '$'
}
