package com.mysteriouszero.mind.feature.editor.ui

enum class SqlDialect {
    SQLITE,
    POSTGRESQL
}

enum class SqlTokenType {
    KEYWORD,
    IDENTIFIER,
    STRING,
    NUMBER,
    COMMENT,
    PARAMETER,
    OPERATOR,
    PUNCTUATION
}

data class SqlToken(
    val type: SqlTokenType,
    val start: Int,
    val end: Int
)

object SqlLexer {

    private val keywords = setOf(
        "SELECT", "FROM", "WHERE", "INSERT", "INTO",
        "VALUES", "UPDATE", "SET", "DELETE",
        "CREATE", "ALTER", "DROP", "TABLE", "VIEW",
        "INDEX", "TRIGGER", "DATABASE", "SCHEMA",
        "PRIMARY", "KEY", "FOREIGN", "REFERENCES",
        "UNIQUE", "CHECK", "DEFAULT", "NOT", "NULL",
        "CONSTRAINT", "CASCADE",
        "JOIN", "INNER", "LEFT", "RIGHT", "FULL",
        "OUTER", "CROSS", "ON", "USING",
        "GROUP", "BY", "ORDER", "HAVING",
        "LIMIT", "OFFSET", "DISTINCT",
        "UNION", "ALL", "INTERSECT", "EXCEPT",
        "AS", "AND", "OR", "IN", "BETWEEN",
        "LIKE", "GLOB", "IS", "EXISTS",
        "CASE", "WHEN", "THEN", "ELSE", "END",
        "BEGIN", "COMMIT", "ROLLBACK", "TRANSACTION",
        "EXPLAIN", "ANALYZE",
        "ASC", "DESC",
        "RETURNING", "WITH", "RECURSIVE",
        "IF", "REPLACE", "CONFLICT",
        "DO", "NOTHING",
        "PRAGMA", "ATTACH", "DETACH",
        "VACUUM", "REINDEX",
        "TRUE", "FALSE"
    )

    private val operators = listOf(
        "->>", "#>>", "!~~*", "~~*",
        "::", "->", "#>", "!=", "<>",
        "<=", ">=", "||", "&&",
        ":=", "==", "<<", ">>",
        "!~", "~*", "!~*",
        "+", "-", "*", "/", "%",
        "=", "<", ">", "!", "~",
        "&", "|", "^", ":"
    ).sortedByDescending { it.length }

    fun tokenize(
        source: String,
        dialect: SqlDialect = SqlDialect.SQLITE
    ): List<SqlToken> {
        val tokens = mutableListOf<SqlToken>()
        var index = 0

        fun add(type: SqlTokenType, start: Int) {
            tokens.add(SqlToken(type, start, index))
        }

        while (index < source.length) {
            val start = index
            val char = source[index]

            // Ignore whitespace.
            if (char.isWhitespace()) {
                index++
                continue
            }

            // Single-line comments.
            if (source.startsWith("--", index)) {
                index += 2

                while (
                    index < source.length &&
                    source[index] != '\n'
                ) {
                    index++
                }

                add(SqlTokenType.COMMENT, start)
                continue
            }

            // Block comments.
            if (source.startsWith("/*", index)) {
                index += 2
                var depth = 1

                while (index < source.length && depth > 0) {
                    when {
                        source.startsWith("/*", index) -> {
                            depth++
                            index += 2
                        }

                        source.startsWith("*/", index) -> {
                            depth--
                            index += 2
                        }

                        else -> index++
                    }
                }

                add(SqlTokenType.COMMENT, start)
                continue
            }

            // PostgreSQL dollar-quoted strings.
            if (
                dialect == SqlDialect.POSTGRESQL &&
                char == '$'
            ) {
                val delimiterEnd = source.indexOf('$', index + 1)

                if (delimiterEnd != -1) {
                    val tag = source.substring(index, delimiterEnd + 1)

                    if (
                        tag.drop(1).dropLast(1)
                            .all { it.isLetterOrDigit() || it == '_' }
                    ) {
                        val closing = source.indexOf(
                            tag,
                            delimiterEnd + 1
                        )

                        index = if (closing == -1) {
                            source.length
                        } else {
                            closing + tag.length
                        }

                        add(SqlTokenType.STRING, start)
                        continue
                    }
                }
            }

            // SQL strings.
            if (char == '\'') {
                index++

                while (index < source.length) {
                    when {
                        source[index] == '\'' &&
                                index + 1 < source.length &&
                                source[index + 1] == '\'' -> {
                            index += 2
                        }

                        source[index] == '\'' -> {
                            index++
                            break
                        }

                        dialect == SqlDialect.POSTGRESQL &&
                                source[index] == '\\' &&
                                index + 1 < source.length -> {
                            index += 2
                        }

                        else -> index++
                    }
                }

                add(SqlTokenType.STRING, start)
                continue
            }

            // Quoted identifiers.
            if (
                char == '"' ||
                char == '`' ||
                (char == '[' && dialect == SqlDialect.SQLITE)
            ) {
                val closingChar = when (char) {
                    '[' -> ']'
                    else -> char
                }

                index++

                while (index < source.length) {
                    if (source[index] == closingChar) {
                        if (
                            index + 1 < source.length &&
                            source[index + 1] == closingChar
                        ) {
                            index += 2
                        } else {
                            index++
                            break
                        }
                    } else {
                        index++
                    }
                }

                add(SqlTokenType.IDENTIFIER, start)
                continue
            }

            // Identifiers and keywords.
            if (char.isLetter() || char == '_') {
                index++

                while (
                    index < source.length &&
                    (
                            source[index].isLetterOrDigit() ||
                                    source[index] == '_' ||
                                    source[index] == '$'
                            )
                ) {
                    index++
                }

                val word = source.substring(start, index)
                    .uppercase()

                add(
                    if (word in keywords) {
                        SqlTokenType.KEYWORD
                    } else {
                        SqlTokenType.IDENTIFIER
                    },
                    start
                )
                continue
            }

            // Numbers, including decimals and exponents.
            if (char.isDigit() || (
                        char == '.' &&
                                index + 1 < source.length &&
                                source[index + 1].isDigit()
                        )
            ) {
                if (
                    source.startsWith("0x", index, ignoreCase = true)
                ) {
                    index += 2

                    while (
                        index < source.length &&
                        source[index].digitToIntOrNull(16) != null
                    ) {
                        index++
                    }
                } else {
                    if (char == '.') {
                        index++
                    }

                    while (
                        index < source.length &&
                        source[index].isDigit()
                    ) {
                        index++
                    }

                    if (
                        index < source.length &&
                        source[index] == '.'
                    ) {
                        index++

                        while (
                            index < source.length &&
                            source[index].isDigit()
                        ) {
                            index++
                        }
                    }

                    if (
                        index < source.length &&
                        source[index] in "eE"
                    ) {
                        val exponentStart = index
                        index++

                        if (
                            index < source.length &&
                            source[index] in "+-"
                        ) {
                            index++
                        }

                        val digitStart = index

                        while (
                            index < source.length &&
                            source[index].isDigit()
                        ) {
                            index++
                        }

                        if (digitStart == index) {
                            index = exponentStart
                        }
                    }
                }

                add(SqlTokenType.NUMBER, start)
                continue
            }

            // Bind parameters.
            if (
                char == '?' ||
                char == ':' ||
                char == '@' ||
                (char == '$' && dialect == SqlDialect.SQLITE)
            ) {
                index++

                while (
                    index < source.length &&
                    source[index].isDigit()
                ) {
                    index++
                }

                if (
                    index == start + 1 &&
                    index < source.length &&
                    (
                            source[index].isLetter() ||
                                    source[index] == '_'
                            )
                ) {
                    index++

                    while (
                        index < source.length &&
                        (
                                source[index].isLetterOrDigit() ||
                                        source[index] == '_'
                                )
                    ) {
                        index++
                    }
                }

                if (index > start + 1) {
                    add(SqlTokenType.PARAMETER, start)
                    continue
                }

                index = start
            }

            // Operators.
            val operator = operators.firstOrNull {
                source.startsWith(it, index)
            }

            if (operator != null) {
                index += operator.length
                add(SqlTokenType.OPERATOR, start)
                continue
            }

            // Punctuation.
            if (char in "(),;.") {
                index++
                add(SqlTokenType.PUNCTUATION, start)
                continue
            }

            // Skip unsupported characters for now.
            index++
        }

        return tokens
    }
}
