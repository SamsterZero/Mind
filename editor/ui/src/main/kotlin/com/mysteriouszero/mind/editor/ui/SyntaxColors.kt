package com.mysteriouszero.mind.editor.ui

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import com.mysteriouszero.mind.editor.language.api.TokenType

@Immutable
data class SyntaxPalette(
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
    fun colorFor(type: TokenType, defaultColor: Color): Color = when (type) {
        TokenType.KEYWORD -> keyword
        TokenType.FUNCTION -> function
        TokenType.TYPE -> this.type
        TokenType.STRING -> string
        TokenType.NUMBER -> number
        TokenType.COMMENT -> comment
        TokenType.PARAMETER -> parameter
        TokenType.OPERATOR -> operator
        TokenType.PUNCTUATION -> punctuation
        TokenType.IDENTIFIER,
        TokenType.WHITESPACE,
        TokenType.UNKNOWN -> defaultColor
    }

    companion object {
        val Dark: SyntaxPalette = SyntaxPalette(
            currentLineHighlight = Color(0xFF28282C),
            keyword = Color(0xFF99C1F1),
            function = Color(0xFF62A0EA),
            type = Color(0xFF8FF0A4),
            string = Color(0xFFF9F06B),
            number = Color(0xFFDC8ADD),
            comment = Color(0xFF77767B),
            parameter = Color(0xFFFFBE6F),
            operator = Color(0xFFC0BFBC),
            punctuation = Color(0xFF9A9996),
        )

        val Light: SyntaxPalette = SyntaxPalette(
            currentLineHighlight = Color(0xFFF0F0F2),
            keyword = Color(0xFF1C71D8),
            function = Color(0xFF3584E4),
            type = Color(0xFF26A269),
            string = Color(0xFFE5A50A),
            number = Color(0xFF813D9C),
            comment = Color(0xFF77767B),
            parameter = Color(0xFFC64600),
            operator = Color(0xFF5E5C64),
            punctuation = Color(0xFF5E5C64),
        )
    }
}

@Immutable
data class EditorThemeColors(
    val editorBackground: Color,
    val editorForeground: Color,
    val cursor: Color,
    val selection: Color,
    val lineNumbers: Color,
    val primary: Color,
    val warningDiagnostic: Color,
    val errorDiagnostic: Color,
    val information: Color,
    val syntax: SyntaxPalette,
) {
    companion object {
        val Light: EditorThemeColors = EditorThemeColors(
            editorBackground = Color(0xFFFFFFFF),
            editorForeground = Color(0xFF1E1E1E),
            cursor = Color(0xFF3584E4),
            selection = Color(0x4D3584E4),
            lineNumbers = Color(0xFF9A9996),
            primary = Color(0xFF3584E4),
            warningDiagnostic = Color(0xFFE5A50A),
            errorDiagnostic = Color(0xFFE01B24),
            information = Color(0xFF3584E4),
            syntax = SyntaxPalette.Light,
        )

        val Dark: EditorThemeColors = EditorThemeColors(
            editorBackground = Color(0xFF1E1E1E),
            editorForeground = Color(0xFFFFFFFF),
            cursor = Color(0xFF3584E4),
            selection = Color(0x4D3584E4),
            lineNumbers = Color(0xFF77767B),
            primary = Color(0xFF62A0EA),
            warningDiagnostic = Color(0xFFF6D32D),
            errorDiagnostic = Color(0xFFED333B),
            information = Color(0xFF62A0EA),
            syntax = SyntaxPalette.Dark,
        )
    }
}

val LocalEditorThemeColors = compositionLocalOf { EditorThemeColors.Light }
