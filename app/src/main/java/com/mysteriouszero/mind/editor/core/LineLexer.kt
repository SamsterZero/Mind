package com.mysteriouszero.mind.editor.core

/**
 * Pluggable line-stateful tokenizer contract so [IncrementalHighlighter] can support
 * multiple SQL dialects and non-SQL query languages without coupling to [SqlLexer].
 */
interface LineLexer {
    val languageId: String
    fun lexLine(line: CharSequence, initialState: LexerLineState = LexerLineState.NORMAL): LexedLine
}
