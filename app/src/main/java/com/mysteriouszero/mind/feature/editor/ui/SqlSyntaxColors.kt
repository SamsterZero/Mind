package com.mysteriouszero.mind.feature.editor.ui

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.mysteriouszero.mind.editor.core.SqlTokenType

@Immutable
data class SqlSyntaxPalette(
    val currentLineHighlight: Color,
    val keyword: Color,
    val function: Color,
    val type: Color,
    val string: Color,
    val number: Color,
    val comment: Color,
    val parameter: Color,
    val operator: Color,
    val punctuation: Color,
) {
    fun colorFor(type: SqlTokenType, defaultColor: Color): Color = when (type) {
        SqlTokenType.KEYWORD -> keyword
        SqlTokenType.FUNCTION -> function
        SqlTokenType.TYPE -> this.type
        SqlTokenType.STRING -> string
        SqlTokenType.NUMBER -> number
        SqlTokenType.COMMENT -> comment
        SqlTokenType.PARAMETER -> parameter
        SqlTokenType.OPERATOR -> operator
        SqlTokenType.PUNCTUATION -> punctuation
        SqlTokenType.IDENTIFIER,
        SqlTokenType.WHITESPACE,
        SqlTokenType.UNKNOWN -> defaultColor
    }

    companion object {
        val Dark = SqlSyntaxPalette(
            currentLineHighlight = Color(0xFF1F242D),
            keyword = Color(0xFFC084FC),
            function = Color(0xFF60A5FA),
            type = Color(0xFF2DD4BF),
            string = Color(0xFF86EFAC),
            number = Color(0xFFFBBF24),
            comment = Color(0xFF6B7280),
            parameter = Color(0xFFFB7185),
            operator = Color(0xFFF472B6),
            punctuation = Color(0xFF9CA3AF),
        )

        val Light = SqlSyntaxPalette(
            currentLineHighlight = Color(0xFFEDF2FF),
            keyword = Color(0xFF7C3AED),
            function = Color(0xFF2563EB),
            type = Color(0xFF0D9488),
            string = Color(0xFF15803D),
            number = Color(0xFFD97706),
            comment = Color(0xFF6B7280),
            parameter = Color(0xFFE11D48),
            operator = Color(0xFFDB2777),
            punctuation = Color(0xFF4B5563),
        )
    }
}
