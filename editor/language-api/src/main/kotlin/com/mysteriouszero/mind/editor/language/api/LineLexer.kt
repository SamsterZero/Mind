package com.mysteriouszero.mind.editor.language.api

/**
 * Pluggable line-stateful tokenizer contract for incremental highlighting.
 */
interface LineLexer {
    val languageId: String
    fun lexLine(line: CharSequence, initialState: LexerLineState = LexerLineState.NORMAL): LexedLine
}
