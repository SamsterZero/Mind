package com.mysteriouszero.mind.editor.core

enum class SqlTokenType {
    KEYWORD,
    FUNCTION,
    TYPE,
    STRING,
    NUMBER,
    COMMENT,
    PARAMETER,
    IDENTIFIER,
    OPERATOR,
    PUNCTUATION,
    WHITESPACE,
    UNKNOWN,
}

data class SqlToken(
    val start: Int,
    val end: Int,
    val type: SqlTokenType,
)

enum class LexerLineState {
    NORMAL,
    IN_BLOCK_COMMENT,
    IN_SINGLE_QUOTE_STRING,
    IN_DOUBLE_QUOTE_IDENTIFIER,
}

data class LexedLine(
    val startState: LexerLineState,
    val endState: LexerLineState,
    val tokens: List<SqlToken>,
)

/**
 * Single-pass, line-stateful SQL lexer (SQLite-first) with zero regex allocations.
 * Produces line-relative [SqlToken]s and the outgoing [LexerLineState] so an
 * incremental highlighter can stop re-lexing as soon as line state converges.
 */
object SqlLexer : LineLexer {

    override val languageId: String = "sql-sqlite"

    private val keywords: Set<String> = hashSetOf(
        "ABORT", "ACTION", "ADD", "AFTER", "ALL", "ALTER", "ALWAYS", "ANALYZE", "AND", "AS",
        "ASC", "ATTACH", "AUTOINCREMENT", "BEFORE", "BEGIN", "BETWEEN", "BY", "CASCADE", "CASE",
        "CAST", "CHECK", "COLLATE", "COLUMN", "COMMIT", "CONFLICT", "CONSTRAINT", "CREATE",
        "CROSS", "CURRENT", "CURRENT_DATE", "CURRENT_TIME", "CURRENT_TIMESTAMP", "DATABASE",
        "DEFAULT", "DEFERRABLE", "DEFERRED", "DELETE", "DESC", "DETACH", "DISTINCT", "DO",
        "DROP", "EACH", "ELSE", "END", "ESCAPE", "EXCEPT", "EXCLUDE", "EXCLUSIVE", "EXISTS",
        "EXPLAIN", "FAIL", "FALSE", "FILTER", "FIRST", "FOLLOWING", "FOR", "FOREIGN", "FROM",
        "FULL", "GENERATED", "GLOB", "GROUP", "GROUPS", "HAVING", "IF", "IGNORE", "IMMEDIATE",
        "IN", "INDEX", "INDEXED", "INITIALLY", "INNER", "INSERT", "INSTEAD", "INTERSECT",
        "INTO", "IS", "ISNULL", "JOIN", "KEY", "LAST", "LEFT", "LIKE", "LIMIT", "MATCH",
        "MATERIALIZED", "NATURAL", "NO", "NOT", "NOTHING", "NOTNULL", "NULL", "NULLS", "OF",
        "OFFSET", "ON", "OR", "ORDER", "OTHERS", "OUTER", "OVER", "PARTITION", "PLAN",
        "PRAGMA", "PRECEDING", "PRIMARY", "QUERY", "RAISE", "RANGE", "RECURSIVE", "REFERENCES",
        "REGEXP", "REINDEX", "RELEASE", "RENAME", "REPLACE", "RESTRICT", "RETURNING", "RIGHT",
        "ROLLBACK", "ROW", "ROWS", "SAVEPOINT", "SELECT", "SET", "STRICT", "TABLE", "TEMP",
        "TEMPORARY", "THEN", "TIES", "TO", "TRANSACTION", "TRIGGER", "TRUE", "UNBOUNDED",
        "UNION", "UNIQUE", "UPDATE", "USING", "VACUUM", "VALUES", "VIEW", "VIRTUAL", "WHEN",
        "WHERE", "WINDOW", "WITH", "WITHOUT",
    )

    private val functions: Set<String> = hashSetOf(
        "ABS", "AVG", "CHANGES", "CHAR", "COALESCE", "COUNT", "DATE", "DATETIME", "FORMAT",
        "GLOB", "GROUP_CONCAT", "HEX", "IFNULL", "IIF", "INSTR", "JSON", "JSON_ARRAY",
        "JSON_EXTRACT", "JSON_OBJECT", "JSON_TYPE", "JULIANDAY", "LAG", "LAST_INSERT_ROWID",
        "LEAD", "LENGTH", "LIKELIHOOD", "LIKELY", "LOWER", "LTRIM", "MAX", "MIN", "NULLIF",
        "PRINTF", "QUOTE", "RANDOM", "RANDOMBLOB", "REPLACE", "ROUND", "ROW_NUMBER", "RTRIM",
        "SIGN", "SQLITE_VERSION", "STRFTIME", "SUBSTR", "SUBSTRING", "SUM", "TIME", "TOTAL",
        "TOTAL_CHANGES", "TRIM", "TYPEOF", "UNICODE", "UNLIKELY", "UPPER", "ZEROBLOB",
    )

    private val types: Set<String> = hashSetOf(
        "ANY", "BIGINT", "BLOB", "BOOLEAN", "CHAR", "CHARACTER", "CLOB", "DATE", "DATETIME",
        "DECIMAL", "DOUBLE", "FLOAT", "INT", "INT2", "INT8", "INTEGER", "MEDIUMINT", "NCHAR",
        "NUMERIC", "NVARCHAR", "REAL", "SMALLINT", "TEXT", "TINYINT", "VARCHAR",
    )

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
                        if (line[i] == '\'') {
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
                        if (line[i] == '"') {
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

                        c == '-' && i + 1 < len && line[i + 1] == '-' -> {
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
                                if (line[i] == '\'') {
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
                                if (line[i] == '"') {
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

                        c == '`' || c == '[' -> {
                            val closing = if (c == '[') ']' else '`'
                            val start = i
                            i++
                            while (i < len && line[i] != closing) i++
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

    private const val OPERATORS = "=<>!+-*/%&|~^"
    private const val PUNCTUATION = "(),.;[]"
}
