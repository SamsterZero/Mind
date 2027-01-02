package com.mysteriouszero.mind.editor.language.runtime

import com.mysteriouszero.mind.editor.core.TextDocument
import com.mysteriouszero.mind.editor.language.api.HighlightSnapshot
import com.mysteriouszero.mind.editor.language.api.HighlightUpdateStats
import com.mysteriouszero.mind.editor.language.api.LexToken
import com.mysteriouszero.mind.editor.language.api.LexedLine
import com.mysteriouszero.mind.editor.language.api.LexerLineState
import com.mysteriouszero.mind.editor.language.api.LineLexer
import com.mysteriouszero.mind.editor.language.api.TokenType

/**
 * Maintains per-line cached [LexedLine] results for a [TextDocument].
 * Supports plain-text mode when [lexer] is `null`.
 */
class IncrementalHighlighter(
    private var lexer: LineLexer? = null,
) {
    private val cachedLines = ArrayList<LexedLine>()
    private var lastDocument: TextDocument? = null

    val lineCount: Int get() = cachedLines.size

    fun setLexer(newLexer: LineLexer?, document: TextDocument? = null): HighlightUpdateStats? {
        if (lexer?.languageId == newLexer?.languageId && (lexer == null) == (newLexer == null)) {
            return null
        }
        lexer = newLexer
        cachedLines.clear()
        lastDocument = null
        return document?.let { rebuildAll(it) }
    }

    fun tokensForLine(line: Int): List<LexToken> {
        if (line !in cachedLines.indices) return emptyList()
        return cachedLines[line].tokens
    }

    fun snapshot(
        document: TextDocument,
        stats: HighlightUpdateStats,
        revision: Long = 0L,
    ): HighlightSnapshot =
        HighlightSnapshot(
            document = document,
            lines = if (lexer == null) emptyList() else cachedLines.toList(),
            stats = stats,
            revision = revision,
        )

    fun update(document: TextDocument): HighlightUpdateStats {
        if (lexer == null) {
            cachedLines.clear()
            lastDocument = document
            return HighlightUpdateStats(linesRelexed = 0, totalLines = document.lineCount)
        }

        val prevDoc = lastDocument
        if (prevDoc != null && prevDoc.text == document.text) {
            return HighlightUpdateStats(linesRelexed = 0, totalLines = document.lineCount)
        }

        if (prevDoc == null || cachedLines.isEmpty()) {
            return rebuildAll(document)
        }

        val prevText = prevDoc.text
        val newText = document.text
        val minLen = minOf(prevText.length, newText.length)
        var prefix = 0
        while (prefix < minLen && prevText[prefix] == newText[prefix]) {
            prefix++
        }

        var oldSuffix = prevText.length
        var newSuffix = newText.length
        while (oldSuffix > prefix && newSuffix > prefix &&
            prevText[oldSuffix - 1] == newText[newSuffix - 1]
        ) {
            oldSuffix--
            newSuffix--
        }

        val startLine = document.offsetToPosition(prefix).line
        val oldEndLine = prevDoc.offsetToPosition(oldSuffix).line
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
        val activeLexer = lexer
        if (activeLexer == null) {
            cachedLines.clear()
            lastDocument = document
            return HighlightUpdateStats(linesRelexed = 0, totalLines = document.lineCount)
        }

        val newLineCount = document.lineCount
        val lineDelta = newEndLine - oldEndLine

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
            val lexed = activeLexer.lexLine(document.lineText(line), state)
            cachedLines[line] = lexed
            linesRelexed++

            val pastEditedRegion = line >= newEndLine
            if (pastEditedRegion && lexed.endState == prevCached.endState && line + 1 < newLineCount) {
                if (cachedLines[line + 1].startState == lexed.endState) {
                    break
                }
            }
            state = lexed.endState
            line++
        }

        lastDocument = document
        return HighlightUpdateStats(linesRelexed = linesRelexed, totalLines = newLineCount)
    }

    fun tokensInRange(
        document: TextDocument,
        startOffset: Int,
        endOffset: Int,
    ): List<LexToken> {
        if (lexer == null || document.length == 0 || startOffset >= endOffset) return emptyList()
        val firstLine = document.offsetToPosition(startOffset).line
        val lastLine = document.offsetToPosition(endOffset.coerceAtMost(document.length)).line
        val result = ArrayList<LexToken>()
        for (line in firstLine..lastLine) {
            if (line !in cachedLines.indices) continue
            val lineStart = document.lineStartOffset(line)
            for (token in cachedLines[line].tokens) {
                if (token.type == TokenType.WHITESPACE) continue
                val absStart = lineStart + token.start
                val absEnd = lineStart + token.end
                if (absEnd > startOffset && absStart < endOffset) {
                    result.add(LexToken(absStart, absEnd, token.type))
                }
            }
        }
        return result
    }

    private fun rebuildAll(document: TextDocument): HighlightUpdateStats {
        val activeLexer = lexer
        if (activeLexer == null) {
            cachedLines.clear()
            lastDocument = document
            return HighlightUpdateStats(linesRelexed = 0, totalLines = document.lineCount)
        }
        cachedLines.clear()
        cachedLines.ensureCapacity(document.lineCount)
        var state = LexerLineState.NORMAL
        for (line in 0 until document.lineCount) {
            val lexed = activeLexer.lexLine(document.lineText(line), state)
            cachedLines.add(lexed)
            state = lexed.endState
        }
        lastDocument = document
        return HighlightUpdateStats(linesRelexed = document.lineCount, totalLines = document.lineCount)
    }
}
