package com.mysteriouszero.mind.editor.core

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

data class BracketMatch(
    val openOffset: Int,
    val closeOffset: Int,
    val isMatched: Boolean,
)

enum class SqlKeywordCasing {
    UPPERCASE,
    LOWERCASE,
    PRESERVE,
}

data class SqlBeautifyOptions(
    val tabSize: Int = 4,
    val useSpaces: Boolean = true,
    val keywordCasing: SqlKeywordCasing = SqlKeywordCasing.UPPERCASE,
    val breakMajorClauses: Boolean = true,
    val breakBeforeComma: Boolean = false,
)

data class SqlUglifyOptions(
    val preserveComments: Boolean = false,
)

/**
 * Pure-Kotlin extension point for editor language intelligence (completion,
 * diagnostics, formatting, and bracket matching) decoupled from database drivers.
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

    fun beautify(
        text: CharSequence,
        options: SqlBeautifyOptions = SqlBeautifyOptions(),
    ): String = format(text, options.tabSize, options.useSpaces)

    fun uglify(
        text: CharSequence,
        options: SqlUglifyOptions = SqlUglifyOptions(),
    ): String = text.toString()

    fun minify(
        text: CharSequence,
        options: SqlUglifyOptions = SqlUglifyOptions(),
    ): String = uglify(text, options)

    fun matchBracket(
        text: CharSequence,
        cursorOffset: Int,
    ): BracketMatch? = BracketMatcher.findMatch(text, cursorOffset)
}
