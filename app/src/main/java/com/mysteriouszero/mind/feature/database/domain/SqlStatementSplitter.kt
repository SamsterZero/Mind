package com.mysteriouszero.mind.feature.database.domain

data class SqlStatement(
    val sql: String,
    val startOffset: Int,
    val endOffset: Int,
)

data class BoundSql(
    val sql: String,
    val bindArgs: List<SqlParameterValue>,
)

/**
 * Splits SQL scripts into individual statements while ignoring semicolons inside
 * string literals, quoted identifiers (including escaped quotes), and comments.
 * Also extracts and binds SQLite positional (`?`, `?1`) and named (`:name`, `@name`, `$name`) parameters.
 */
object SqlStatementSplitter {

    fun split(source: CharSequence): List<SqlStatement> {
        val result = ArrayList<SqlStatement>()
        val len = source.length
        var i = 0
        var stmtStart = 0

        fun emitStatement(rawEnd: Int) {
            var s = stmtStart
            var e = rawEnd
            while (s < e && source[s].isWhitespace()) s++
            while (e > s && source[e - 1].isWhitespace()) e--
            if (e > s) {
                val sql = source.subSequence(s, e).toString()
                if (!isCommentOnly(sql)) {
                    result.add(SqlStatement(sql = sql, startOffset = s, endOffset = e))
                }
            }
            stmtStart = rawEnd + 1
        }

        while (i < len) {
            val c = source[i]
            when {
                c == '-' && i + 1 < len && source[i + 1] == '-' -> {
                    i += 2
                    while (i < len && source[i] != '\n') i++
                }
                c == '/' && i + 1 < len && source[i + 1] == '*' -> {
                    i += 2
                    while (i < len) {
                        if (source[i] == '*' && i + 1 < len && source[i + 1] == '/') {
                            i += 2
                            break
                        }
                        i++
                    }
                }
                c == '\'' || c == '"' || c == '`' -> {
                    i = skipQuoted(source, i, c)
                }
                c == '[' -> {
                    i++
                    while (i < len && source[i] != ']') i++
                    if (i < len) i++
                }
                c == ';' -> {
                    emitStatement(i)
                    i++
                }
                else -> i++
            }
        }

        if (stmtStart < len) {
            emitStatement(len)
        }
        return result
    }

    fun statementAtOffset(statements: List<SqlStatement>, offset: Int): SqlStatement? =
        statements.firstOrNull { offset in it.startOffset..it.endOffset }

    /**
     * Returns the first SQL keyword in [sql] in uppercase, skipping leading whitespace,
     * `--` line comments, and `/* ... */` block comments.
     */
    fun firstKeywordUpper(sql: CharSequence): String {
        var i = 0
        val len = sql.length
        while (i < len) {
            val c = sql[i]
            when {
                c.isWhitespace() -> i++
                c == '-' && i + 1 < len && sql[i + 1] == '-' -> {
                    i += 2
                    while (i < len && sql[i] != '\n') i++
                }
                c == '/' && i + 1 < len && sql[i + 1] == '*' -> {
                    i += 2
                    while (i < len) {
                        if (sql[i] == '*' && i + 1 < len && sql[i + 1] == '/') {
                            i += 2
                            break
                        }
                        i++
                    }
                }
                else -> break
            }
        }
        val start = i
        while (i < len && sql[i].isLetter()) i++
        return sql.subSequence(start, i).toString().uppercase()
    }

    /**
     * Converts named (`:name`, `@name`, `$name`) and positional (`?`, `?1`, `?2`) bind parameters
     * into `?` placeholders with an ordered [SqlParameterValue] list, skipping strings, quoted
     * identifiers, line comments, and block comments.
     *
     * Throws [IllegalArgumentException] if a referenced parameter is missing from [parameters].
     */
    fun bindParameters(sql: String, parameters: Map<String, SqlParameterValue>): BoundSql {
        val out = StringBuilder(sql.length)
        val args = ArrayList<SqlParameterValue>()
        var positionalIndex = 1
        var i = 0
        val len = sql.length

        while (i < len) {
            val c = sql[i]
            when {
                c == '\'' || c == '"' || c == '`' -> {
                    val end = skipQuoted(sql, i, c)
                    out.append(sql, i, end)
                    i = end
                }
                c == '[' -> {
                    val start = i
                    i++
                    while (i < len && sql[i] != ']') i++
                    if (i < len) i++
                    out.append(sql, start, i)
                }
                c == '-' && i + 1 < len && sql[i + 1] == '-' -> {
                    val start = i
                    while (i < len && sql[i] != '\n') i++
                    out.append(sql, start, i)
                }
                c == '/' && i + 1 < len && sql[i + 1] == '*' -> {
                    val start = i
                    i += 2
                    while (i < len) {
                        if (sql[i] == '*' && i + 1 < len && sql[i + 1] == '/') {
                            i += 2
                            break
                        }
                        i++
                    }
                    out.append(sql, start, i)
                }
                c == '?' -> {
                    i++
                    val numStart = i
                    while (i < len && sql[i].isDigit()) i++
                    val idx = if (i > numStart) {
                        val parsed = sql.substring(numStart, i).toIntOrNull() ?: positionalIndex
                        if (parsed >= positionalIndex) {
                            positionalIndex = parsed + 1
                        }
                        parsed
                    } else {
                        positionalIndex++
                    }
                    val key = idx.toString()
                    val value = parameters[key] ?: parameters["?$key"]
                        ?: throw IllegalArgumentException("Missing bind parameter: ?$key")
                    out.append('?')
                    args.add(value)
                }
                (c == ':' || c == '@' || c == '$') && i + 1 < len && (sql[i + 1].isLetter() || sql[i + 1] == '_') -> {
                    val prefix = c
                    i++
                    val nameStart = i
                    while (i < len && (sql[i].isLetterOrDigit() || sql[i] == '_')) i++
                    val name = sql.substring(nameStart, i)
                    val fullName = "$prefix$name"
                    val value = parameters[fullName] ?: parameters[name]
                        ?: throw IllegalArgumentException("Missing bind parameter: $fullName")
                    out.append('?')
                    args.add(value)
                }
                else -> {
                    out.append(c)
                    i++
                }
            }
        }
        return BoundSql(out.toString(), args)
    }

    /**
     * Extracts ordered, distinct bind parameter keys (`?1`, `:name`, `@name`, `$name`)
     * from [sql], skipping strings, quoted/bracketed identifiers, and comments.
     */
    fun extractParameterNames(sql: CharSequence): List<String> {
        val names = LinkedHashSet<String>()
        var positionalIndex = 1
        var i = 0
        val len = sql.length

        while (i < len) {
            val c = sql[i]
            when {
                c == '\'' || c == '"' || c == '`' -> i = skipQuoted(sql, i, c)
                c == '[' -> {
                    i++
                    while (i < len && sql[i] != ']') i++
                    if (i < len) i++
                }
                c == '-' && i + 1 < len && sql[i + 1] == '-' -> {
                    i += 2
                    while (i < len && sql[i] != '\n') i++
                }
                c == '/' && i + 1 < len && sql[i + 1] == '*' -> {
                    i += 2
                    while (i < len) {
                        if (sql[i] == '*' && i + 1 < len && sql[i + 1] == '/') {
                            i += 2
                            break
                        }
                        i++
                    }
                }
                c == '?' -> {
                    i++
                    val numStart = i
                    while (i < len && sql[i].isDigit()) i++
                    val idx = if (i > numStart) {
                        val parsed = sql.subSequence(numStart, i).toString().toIntOrNull() ?: positionalIndex
                        if (parsed >= positionalIndex) positionalIndex = parsed + 1
                        parsed
                    } else {
                        positionalIndex++
                    }
                    names.add("?$idx")
                }
                (c == ':' || c == '@' || c == '$') && i + 1 < len && (sql[i + 1].isLetter() || sql[i + 1] == '_') -> {
                    val prefix = c
                    i++
                    val nameStart = i
                    while (i < len && (sql[i].isLetterOrDigit() || sql[i] == '_')) i++
                    names.add("$prefix${sql.subSequence(nameStart, i)}")
                }
                else -> i++
            }
        }
        return names.toList()
    }

    private fun skipQuoted(source: CharSequence, startIndex: Int, quote: Char): Int {
        val len = source.length
        var i = startIndex + 1
        while (i < len) {
            if (source[i] == quote) {
                if (i + 1 < len && source[i + 1] == quote) {
                    i += 2
                } else {
                    i++
                    break
                }
            } else {
                i++
            }
        }
        return i
    }

    private fun isCommentOnly(sql: String): Boolean = firstKeywordUpper(sql).isEmpty() && run {
        // Also check for non-letter tokens like numbers/operators/punctuation after comments
        var i = 0
        val len = sql.length
        while (i < len) {
            val c = sql[i]
            when {
                c.isWhitespace() -> i++
                c == '-' && i + 1 < len && sql[i + 1] == '-' -> {
                    i += 2
                    while (i < len && sql[i] != '\n') i++
                }
                c == '/' && i + 1 < len && sql[i + 1] == '*' -> {
                    i += 2
                    while (i < len) {
                        if (sql[i] == '*' && i + 1 < len && sql[i + 1] == '/') {
                            i += 2
                            break
                        }
                        i++
                    }
                }
                else -> return@run false
            }
        }
        true
    }
}
