package com.mysteriouszero.mind.editor.language.runtime

import com.mysteriouszero.mind.editor.core.TextDocument
import com.mysteriouszero.mind.editor.language.api.HighlightSnapshot
import com.mysteriouszero.mind.editor.language.api.HighlightUpdateStats
import com.mysteriouszero.mind.editor.language.api.LanguageIntelligenceProvider
import com.mysteriouszero.mind.editor.language.api.LanguageProvider
import com.mysteriouszero.mind.editor.language.api.LineLexer

/**
 * Coordinates the active [LanguageProvider] and [IncrementalHighlighter] for an editor buffer.
 * Safely operates in plain-text mode when [languageId] is `null` or unregistered.
 */
class LanguageSession(
    private val registry: LanguageRegistry = LanguageRegistry(),
    initialLanguageId: String? = null,
) {
    var activeLanguageId: String? = initialLanguageId
        private set

    var activeProvider: LanguageProvider? = registry.resolve(initialLanguageId)
        private set

    val highlighter: IncrementalHighlighter = IncrementalHighlighter(activeProvider?.lexer)

    val lexer: LineLexer? get() = activeProvider?.lexer
    val intelligence: LanguageIntelligenceProvider? get() = activeProvider?.intelligence

    fun setLanguage(languageId: String?, document: TextDocument? = null): HighlightUpdateStats? {
        val resolved = registry.resolve(languageId)
        activeLanguageId = languageId
        activeProvider = resolved
        return highlighter.setLexer(resolved?.lexer, document)
    }

    fun refresh(document: TextDocument, revision: Long = 0L): HighlightSnapshot {
        val stats = highlighter.update(document)
        return highlighter.snapshot(document, stats, revision)
    }
}
