package com.mysteriouszero.mind.editor.language.api

import com.mysteriouszero.mind.editor.core.BracketMatch
import com.mysteriouszero.mind.editor.core.BracketMatcher

enum class CompletionKind {
    KEYWORD,
    FUNCTION,
    TABLE,
    VIEW,
    COLUMN,
    SNIPPET,
    OTHER,
}

data class CompletionItem(
    val label: String,
    val insertText: String = label,
    val kind: CompletionKind,
    val detail: String? = null,
    val sortPriority: Int = 0,
)

data class CompletionContext(
    val text: CharSequence,
    val cursorOffset: Int,
    val prefix: String,
    val prefixStartOffset: Int,
    val previousToken: String? = null,
    val qualifier: String? = null,
)

data class SchemaCompletionSource(
    val tables: List<String> = emptyList(),
    val views: List<String> = emptyList(),
    val columnsByObject: Map<String, List<String>> = emptyMap(),
)

enum class DiagnosticSeverity {
    ERROR,
    WARNING,
    INFO,
}

data class EditorDiagnostic(
    val startOffset: Int,
    val endOffset: Int,
    val message: String,
    val severity: DiagnosticSeverity = DiagnosticSeverity.WARNING,
)

/**
 * Pure-Kotlin extension point for editor language intelligence (completion,
 * diagnostics, formatting, and bracket matching).
 */
interface LanguageIntelligenceProvider {
    val languageId: String

    fun extractCompletionContext(
        text: CharSequence,
        cursorOffset: Int,
    ): CompletionContext

    fun complete(
        context: CompletionContext,
        schema: SchemaCompletionSource = SchemaCompletionSource(),
    ): List<CompletionItem>

    fun diagnose(text: CharSequence): List<EditorDiagnostic>

    fun format(
        text: CharSequence,
        tabSize: Int = 4,
        useSpaces: Boolean = true,
    ): String

    fun matchBracket(
        text: CharSequence,
        cursorOffset: Int,
    ): BracketMatch? = BracketMatcher.findMatch(text, cursorOffset)
}

/**
 * Language bundle combining an optional [LineLexer] and [LanguageIntelligenceProvider]
 * for a given [languageId].
 */
interface LanguageProvider {
    val languageId: String
    val lexer: LineLexer? get() = null
    val intelligence: LanguageIntelligenceProvider? get() = null
}
