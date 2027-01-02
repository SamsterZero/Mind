package com.mysteriouszero.mind.editor.language.api

import com.mysteriouszero.mind.editor.core.TextDocument

enum class TokenType {
    KEYWORD,
    FUNCTION,
    TYPE,
    STRING,
    NUMBER,
    COMMENT,
    PARAMETER,
    IDENTIFIER,
    OPERATOR,
    PUNCTUATION,
    WHITESPACE,
    UNKNOWN,
}

data class LexToken(
    val start: Int,
    val end: Int,
    val type: TokenType,
)

enum class LexerLineState {
    NORMAL,
    IN_BLOCK_COMMENT,
    IN_SINGLE_QUOTE_STRING,
    IN_DOUBLE_QUOTE_IDENTIFIER,
}

data class LexedLine(
    val startState: LexerLineState,
    val endState: LexerLineState,
    val tokens: List<LexToken>,
)

/**
 * Diagnostics returned after incremental lexing to observe how many lines were re-lexed.
 */
data class HighlightUpdateStats(
    val linesRelexed: Int,
    val totalLines: Int,
)

/**
 * Immutable snapshot of lexed lines and document line offsets for safe,
 * lock-free reading on the UI thread while lexing runs on a background dispatcher.
 */
class HighlightSnapshot(
    val document: TextDocument,
    val lines: List<LexedLine>,
    val stats: HighlightUpdateStats,
    val revision: Long = 0L,
) {
    fun tokensInRange(startOffset: Int, endOffset: Int): List<LexToken> {
        if (document.length == 0 || startOffset >= endOffset || lines.isEmpty()) return emptyList()
        val firstLine = document.offsetToPosition(startOffset).line
        val lastLine = document.offsetToPosition(endOffset.coerceAtMost(document.length)).line
        val result = ArrayList<LexToken>()
        for (line in firstLine..lastLine) {
            if (line !in lines.indices) continue
            val lineStart = document.lineStartOffset(line)
            for (token in lines[line].tokens) {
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

    companion object {
        val Empty = HighlightSnapshot(
            document = TextDocument.Empty,
            lines = emptyList(),
            stats = HighlightUpdateStats(0, 1),
        )
    }
}
