package com.mysteriouszero.mind.feature.editor.language

import com.mysteriouszero.mind.editor.language.api.LexToken
import com.mysteriouszero.mind.editor.language.api.LexedLine
import com.mysteriouszero.mind.editor.language.api.LexerLineState
import com.mysteriouszero.mind.editor.language.api.LineLexer
import com.mysteriouszero.mind.editor.language.api.TokenType

typealias SqlTokenType = TokenType
typealias SqlToken = LexToken

/**
 * Single-pass, line-stateful SQL lexer parameterized by [SqlDialectProfile] so each
 * database dialect uses only its own keywords, functions, types, and lexical rules.
 *
 * [SqlLexer] itself remains the default SQLite [LineLexer] for callers that do not
 * specify a dialect, while [forDialect] returns the dialect-isolated lexer instance.
 */
object SqlLexer : LineLexer {

    private val sqliteLexer = DialectSqlLexer(SqlDialectProfile.SQLITE)
    private val postgresLexer = DialectSqlLexer(SqlDialectProfile.POSTGRESQL)
    private val mysqlLexer = DialectSqlLexer(SqlDialectProfile.MYSQL)
    private val mariadbLexer = DialectSqlLexer(SqlDialectProfile.MARIADB)
    private val clickhouseLexer = DialectSqlLexer(SqlDialectProfile.CLICKHOUSE)

    override val languageId: String = sqliteLexer.languageId

    override fun lexLine(line: CharSequence, initialState: LexerLineState): LexedLine =
        sqliteLexer.lexLine(line, initialState)

    fun forDialect(profile: SqlDialectProfile): LineLexer = when (profile) {
        SqlDialectProfile.SQLITE -> this
        SqlDialectProfile.POSTGRESQL -> postgresLexer
        SqlDialectProfile.MYSQL -> mysqlLexer
        SqlDialectProfile.MARIADB -> mariadbLexer
        SqlDialectProfile.CLICKHOUSE -> clickhouseLexer
        else -> DialectSqlLexer(profile)
    }
}

private class DialectSqlLexer(
    private val profile: SqlDialectProfile,
) : LineLexer {

    override val languageId: String = "sql-${profile.id}"

    private val keywords: Set<String> = profile.keywords
    private val functions: Set<String> = profile.functions
    private val types: Set<String> = profile.types

    override fun lexLine(line: CharSequence, initialState: LexerLineState): LexedLine {
        val len = line.length
        if (len == 0) {
            return LexedLine(initialState, initialState, emptyList())
        }

        val tokens = ArrayList<SqlToken>(maxOf(4, len / 6))
        var i = 0
        var state = initialState

        while (i < len) {
            when (state) {
                LexerLineState.IN_BLOCK_COMMENT -> {
                    val start = i
                    var closed = false
                    while (i < len) {
                        if (line[i] == '*' && i + 1 < len && line[i + 1] == '/') {
                            i += 2
                            closed = true
                            break
                        }
                        i++
                    }
                    tokens.add(SqlToken(start, i, SqlTokenType.COMMENT))
                    if (closed) state = LexerLineState.NORMAL
                }

                LexerLineState.IN_SINGLE_QUOTE_STRING -> {
                    val start = i
                    var closed = false
                    while (i < len) {
                        val ch = line[i]
                        if (profile.allowBackslashEscapes && ch == '\\') {
                            i = if (i + 1 < len) i + 2 else i + 1
                        } else if (ch == '\'') {
                            if (i + 1 < len && line[i + 1] == '\'') {
                                i += 2
                            } else {
                                i++
                                closed = true
                                break
                            }
                        } else {
                            i++
                        }
                    }
                    tokens.add(SqlToken(start, i, SqlTokenType.STRING))
                    if (closed) state = LexerLineState.NORMAL
                }

                LexerLineState.IN_DOUBLE_QUOTE_IDENTIFIER -> {
                    val start = i
                    var closed = false
                    while (i < len) {
                        val ch = line[i]
                        if (profile.allowBackslashEscapes && ch == '\\') {
                            i = if (i + 1 < len) i + 2 else i + 1
                        } else if (ch == '"') {
                            if (i + 1 < len && line[i + 1] == '"') {
                                i += 2
                            } else {
                                i++
                                closed = true
                                break
                            }
                        } else {
                            i++
                        }
                    }
                    tokens.add(SqlToken(start, i, SqlTokenType.IDENTIFIER))
                    if (closed) state = LexerLineState.NORMAL
                }

                LexerLineState.NORMAL -> {
                    val c = line[i]
                    when {
                        c.isWhitespace() -> {
                            val start = i
                            while (i < len && line[i].isWhitespace()) i++
                            tokens.add(SqlToken(start, i, SqlTokenType.WHITESPACE))
                        }

                        c == '-' && i + 1 < len && line[i + 1] == '-' &&
                            (!profile.requiresWhitespaceAfterDashComment || i + 2 >= len || line[i + 2].isWhitespace() || line[i + 2].isISOControl()) -> {
                            tokens.add(SqlToken(i, len, SqlTokenType.COMMENT))
                            i = len
                        }

                        profile.supportsHashLineComments && c == '#' -> {
                            tokens.add(SqlToken(i, len, SqlTokenType.COMMENT))
                            i = len
                        }

                        c == '/' && i + 1 < len && line[i + 1] == '*' -> {
                            val start = i
                            i += 2
                            var closed = false
                            while (i < len) {
                                if (line[i] == '*' && i + 1 < len && line[i + 1] == '/') {
                                    i += 2
                                    closed = true
                                    break
                                }
                                i++
                            }
                            tokens.add(SqlToken(start, i, SqlTokenType.COMMENT))
                            if (!closed) state = LexerLineState.IN_BLOCK_COMMENT
                        }

                        c == '\'' -> {
                            val start = i
                            i++
                            var closed = false
                            while (i < len) {
                                val ch = line[i]
                                if (profile.allowBackslashEscapes && ch == '\\') {
                                    i = if (i + 1 < len) i + 2 else i + 1
                                } else if (ch == '\'') {
                                    if (i + 1 < len && line[i + 1] == '\'') {
                                        i += 2
                                    } else {
                                        i++
                                        closed = true
                                        break
                                    }
                                } else {
                                    i++
                                }
                            }
                            tokens.add(SqlToken(start, i, SqlTokenType.STRING))
                            if (!closed) state = LexerLineState.IN_SINGLE_QUOTE_STRING
                        }

                        c == '"' -> {
                            val start = i
                            i++
                            var closed = false
                            while (i < len) {
                                val ch = line[i]
                                if (profile.allowBackslashEscapes && ch == '\\') {
                                    i = if (i + 1 < len) i + 2 else i + 1
                                } else if (ch == '"') {
                                    if (i + 1 < len && line[i + 1] == '"') {
                                        i += 2
                                    } else {
                                        i++
                                        closed = true
                                        break
                                    }
                                } else {
                                    i++
                                }
                            }
                            tokens.add(SqlToken(start, i, SqlTokenType.IDENTIFIER))
                            if (!closed) state = LexerLineState.IN_DOUBLE_QUOTE_IDENTIFIER
                        }

                        c == '`' && profile.supportsBacktickIdentifiers -> {
                            val start = i
                            i++
                            while (i < len && line[i] != '`') i++
                            if (i < len) i++
                            tokens.add(SqlToken(start, i, SqlTokenType.IDENTIFIER))
                        }

                        c == '[' && profile.supportsBracketIdentifiers -> {
                            val start = i
                            i++
                            while (i < len && line[i] != ']') i++
                            if (i < len) i++
                            tokens.add(SqlToken(start, i, SqlTokenType.IDENTIFIER))
                        }

                        c.isDigit() -> {
                            val start = i
                            if (c == '0' && i + 1 < len && (line[i + 1] == 'x' || line[i + 1] == 'X')) {
                                i += 2
                                while (i < len && line[i].isHexDigit()) i++
                            } else {
                                while (i < len && line[i].isDigit()) i++
                                if (i < len && line[i] == '.') {
                                    i++
                                    while (i < len && line[i].isDigit()) i++
                                }
                                if (i < len && (line[i] == 'e' || line[i] == 'E')) {
                                    i++
                                    if (i < len && (line[i] == '+' || line[i] == '-')) i++
                                    while (i < len && line[i].isDigit()) i++
                                }
                            }
                            tokens.add(SqlToken(start, i, SqlTokenType.NUMBER))
                        }

                        c == '$' && profile.supportsDollarQuotedStrings -> {
                            val dollarEnd = matchDollarTagEnd(line, i)
                            if (dollarEnd > i) {
                                val tag = line.subSequence(i, dollarEnd).toString()
                                val closeIdx = line.indexOf(tag, startIndex = dollarEnd)
                                if (closeIdx >= 0) {
                                    tokens.add(SqlToken(i, closeIdx + tag.length, SqlTokenType.STRING))
                                    i = closeIdx + tag.length
                                } else {
                                    tokens.add(SqlToken(i, len, SqlTokenType.STRING))
                                    i = len
                                }
                            } else {
                                val start = i
                                i++
                                if (i < len && (line[i].isLetterOrDigit() || line[i] == '_')) {
                                    while (i < len && (line[i].isLetterOrDigit() || line[i] == '_')) i++
                                    tokens.add(SqlToken(start, i, SqlTokenType.PARAMETER))
                                } else {
                                    tokens.add(SqlToken(start, i, SqlTokenType.OPERATOR))
                                }
                            }
                        }

                        c == '?' || c == ':' || c == '@' || c == '$' -> {
                            val start = i
                            i++
                            if (c == '?') {
                                while (i < len && line[i].isDigit()) i++
                                tokens.add(SqlToken(start, i, SqlTokenType.PARAMETER))
                            } else if (i < len && (line[i].isLetterOrDigit() || line[i] == '_')) {
                                while (i < len && (line[i].isLetterOrDigit() || line[i] == '_')) i++
                                tokens.add(SqlToken(start, i, SqlTokenType.PARAMETER))
                            } else {
                                tokens.add(SqlToken(start, i, SqlTokenType.OPERATOR))
                            }
                        }

                        c.isIdentifierStart() -> {
                            val start = i
                            i++
                            while (i < len && line[i].isIdentifierPart()) i++
                            val upper = line.subSequence(start, i).toString().uppercase()
                            val type = when {
                                upper in keywords -> SqlTokenType.KEYWORD
                                upper in functions -> SqlTokenType.FUNCTION
                                upper in types -> SqlTokenType.TYPE
                                else -> SqlTokenType.IDENTIFIER
                            }
                            tokens.add(SqlToken(start, i, type))
                        }

                        c in OPERATORS -> {
                            val start = i
                            i++
                            if (i < len && isTwoCharOperator(c, line[i])) i++
                            tokens.add(SqlToken(start, i, SqlTokenType.OPERATOR))
                        }

                        c in PUNCTUATION -> {
                            tokens.add(SqlToken(i, i + 1, SqlTokenType.PUNCTUATION))
                            i++
                        }

                        else -> {
                            tokens.add(SqlToken(i, i + 1, SqlTokenType.UNKNOWN))
                            i++
                        }
                    }
                }
            }
        }

        return LexedLine(initialState, state, tokens)
    }

    private fun matchDollarTagEnd(line: CharSequence, start: Int): Int {
        val len = line.length
        if (start + 1 >= len || line[start] != '$') return -1
        var j = start + 1
        if (line[j] == '$') return j + 1
        if (!line[j].isIdentifierStart()) return -1
        j++
        while (j < len && (line[j].isLetterOrDigit() || line[j] == '_')) j++
        return if (j < len && line[j] == '$') j + 1 else -1
    }

    private fun Char.isIdentifierStart(): Boolean = isLetter() || this == '_'
    private fun Char.isIdentifierPart(): Boolean = isLetterOrDigit() || this == '_' || this == '$'
    private fun Char.isHexDigit(): Boolean = isDigit() || this in 'a'..'f' || this in 'A'..'F'

    private fun isTwoCharOperator(first: Char, second: Char): Boolean = when (first) {
        '<' -> second == '=' || second == '>' || second == '<'
        '>' -> second == '=' || second == '>'
        '!' -> second == '='
        '|' -> second == '|'
        '=' -> second == '='
        else -> false
    }

    private companion object {
        const val OPERATORS = "=<>!+-*/%&|~^"
        const val PUNCTUATION = "(),.;[]"
    }
}
