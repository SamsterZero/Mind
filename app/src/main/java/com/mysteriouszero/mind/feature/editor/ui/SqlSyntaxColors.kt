package com.mysteriouszero.mind.feature.editor.ui

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.mysteriouszero.mind.core.designsystem.MindExtendedColors
import com.mysteriouszero.mind.editor.core.SqlTokenType
import com.mysteriouszero.mind.feature.theme.presets.BundledThemePresets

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
        fun fromMindColors(c: MindExtendedColors): SqlSyntaxPalette = SqlSyntaxPalette(
            currentLineHighlight = c.currentLine,
            keyword = c.keyword,
            function = c.function,
            type = c.type,
            string = c.string,
            number = c.number,
            comment = c.comment,
            parameter = c.parameter,
            operator = c.operator,
            punctuation = c.punctuation,
        )

        val Dark: SqlSyntaxPalette = fromMindColors(
            MindExtendedColors.fromThemeColors(BundledThemePresets.Adwaita.dark!!.colors),
        )

        val Light: SqlSyntaxPalette = fromMindColors(
            MindExtendedColors.fromThemeColors(BundledThemePresets.Adwaita.light!!.colors),
        )
    }
}
