package com.mysteriouszero.mind.editor.core

/**
 * Diagnostics returned by [IncrementalHighlighter.update] to verify and profile
 * how many lines were re-lexed after an edit.
 */
data class HighlightUpdateStats(
    val linesRelexed: Int,
    val totalLines: Int,
)

/**
 * Maintains per-line cached [LexedLine] results for a [TextDocument].
 * On edits, re-lexes starting at [editedStartLine] and stops as soon as the
 * line's outgoing [LexerLineState] matches the previously cached state past
 * [editedEndLine].
 */
class IncrementalHighlighter {
    private val cachedLines = ArrayList<LexedLine>()
    private var lastDocumentText: String? = null

    val lineCount: Int get() = cachedLines.size

    fun tokensForLine(line: Int): List<SqlToken> {
        if (line !in cachedLines.indices) return emptyList()
        return cachedLines[line].tokens
    }

    fun update(document: TextDocument): HighlightUpdateStats {
        val prevText = lastDocumentText
        if (prevText == document.text) {
            return HighlightUpdateStats(linesRelexed = 0, totalLines = document.lineCount)
        }

        if (prevText == null || cachedLines.isEmpty()) {
            return rebuildAll(document)
        }

        // Compute minimal changed line span between prevText and document.text
        val oldDoc = TextDocument.fromString(prevText)
        val minLen = minOf(prevText.length, document.text.length)
        var prefix = 0
        while (prefix < minLen && prevText[prefix] == document.text[prefix]) {
            prefix++
        }

        var oldSuffix = prevText.length
        var newSuffix = document.text.length
        while (oldSuffix > prefix && newSuffix > prefix &&
            prevText[oldSuffix - 1] == document.text[newSuffix - 1]
        ) {
            oldSuffix--
            newSuffix--
        }

        val startLine = document.offsetToPosition(prefix).line
        val oldEndLine = oldDoc.offsetToPosition(oldSuffix).line
        val newEndLine = document.offsetToPosition(newSuffix).line

        return updateRange(
            document = document,
            startLine = startLine,
            oldEndLine = oldEndLine,
            newEndLine = newEndLine,
        )
    }

    fun updateRange(
        document: TextDocument,
        startLine: Int,
        oldEndLine: Int,
        newEndLine: Int,
    ): HighlightUpdateStats {
        val newLineCount = document.lineCount
        val lineDelta = newEndLine - oldEndLine

        // Adjust cachedLines size to match newLineCount around the edited region
        if (lineDelta > 0) {
            val insertAt = (oldEndLine + 1).coerceIn(0, cachedLines.size)
            val placeholders = List(lineDelta) {
                LexedLine(LexerLineState.NORMAL, LexerLineState.NORMAL, emptyList())
            }
            cachedLines.addAll(insertAt, placeholders)
        } else if (lineDelta < 0) {
            val removeStart = (newEndLine + 1).coerceIn(0, cachedLines.size)
            val removeEnd = (removeStart + (-lineDelta)).coerceIn(removeStart, cachedLines.size)
            if (removeEnd > removeStart) {
                cachedLines.subList(removeStart, removeEnd).clear()
            }
        }

        while (cachedLines.size < newLineCount) {
            cachedLines.add(LexedLine(LexerLineState.NORMAL, LexerLineState.NORMAL, emptyList()))
        }
        while (cachedLines.size > newLineCount) {
            cachedLines.removeAt(cachedLines.lastIndex)
        }

        var state = if (startLine > 0 && startLine - 1 < cachedLines.size) {
            cachedLines[startLine - 1].endState
        } else {
            LexerLineState.NORMAL
        }

        var linesRelexed = 0
        var line = startLine.coerceAtLeast(0)
        while (line < newLineCount) {
            val prevCached = cachedLines[line]
            val lexed = SqlLexer.lexLine(document.lineText(line), state)
            cachedLines[line] = lexed
            linesRelexed++

            val pastEditedRegion = line >= newEndLine
            if (pastEditedRegion && lexed.endState == prevCached.endState && line + 1 < newLineCount) {
                // Only stop if the next line's startState already matches lexed.endState
                if (cachedLines[line + 1].startState == lexed.endState) {
                    break
                }
            }
            state = lexed.endState
            line++
        }

        lastDocumentText = document.text
        return HighlightUpdateStats(linesRelexed = linesRelexed, totalLines = newLineCount)
    }

    /**
     * Returns document-relative [SqlToken]s for lines overlapping [startOffset, endOffset).
     */
    fun tokensInRange(
        document: TextDocument,
        startOffset: Int,
        endOffset: Int,
    ): List<SqlToken> {
        if (document.length == 0 || startOffset >= endOffset) return emptyList()
        val firstLine = document.offsetToPosition(startOffset).line
        val lastLine = document.offsetToPosition(endOffset.coerceAtMost(document.length)).line
        val result = ArrayList<SqlToken>()
        for (line in firstLine..lastLine) {
            if (line !in cachedLines.indices) continue
            val lineStart = document.lineStartOffset(line)
            for (token in cachedLines[line].tokens) {
                if (token.type == SqlTokenType.WHITESPACE) continue
                val absStart = lineStart + token.start
                val absEnd = lineStart + token.end
                if (absEnd > startOffset && absStart < endOffset) {
                    result.add(SqlToken(absStart, absEnd, token.type))
                }
            }
        }
        return result
    }

    private fun rebuildAll(document: TextDocument): HighlightUpdateStats {
        cachedLines.clear()
        cachedLines.ensureCapacity(document.lineCount)
        var state = LexerLineState.NORMAL
        for (line in 0 until document.lineCount) {
            val lexed = SqlLexer.lexLine(document.lineText(line), state)
            cachedLines.add(lexed)
            state = lexed.endState
        }
        lastDocumentText = document.text
        return HighlightUpdateStats(linesRelexed = document.lineCount, totalLines = document.lineCount)
    }
}
