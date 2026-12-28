package com.mysteriouszero.mind.feature.database.domain

data class SqlStatement(
    val sql: String,
    val startOffset: Int,
    val endOffset: Int,
)

data class BoundSql(
    val sql: String,
    val bindArgs: Array<String>,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is BoundSql) return false
        return sql == other.sql && bindArgs.contentEquals(other.bindArgs)
    }

    override fun hashCode(): Int = 31 * sql.hashCode() + bindArgs.contentHashCode()
}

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
     * Converts named (`:name`, `@name`, `$name`) and positional (`?`, `?1`, `?2`) bind parameters
     * into `?` placeholders with an ordered argument array for SQLite execution, skipping
     * strings, quoted identifiers, line comments, and block comments.
     */
    fun bindParameters(sql: String, parameters: Map<String, String>): BoundSql {
        if (parameters.isEmpty()) return BoundSql(sql, emptyArray())
        val out = StringBuilder(sql.length)
        val args = ArrayList<String>()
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
                    out.append('?')
                    args.add(parameters[key] ?: parameters["?$key"] ?: "")
                }
                (c == ':' || c == '@' || c == '$') && i + 1 < len && (sql[i + 1].isLetter() || sql[i + 1] == '_') -> {
                    val prefix = c
                    i++
                    val nameStart = i
                    while (i < len && (sql[i].isLetterOrDigit() || sql[i] == '_')) i++
                    val name = sql.substring(nameStart, i)
                    out.append('?')
                    args.add(parameters["$prefix$name"] ?: parameters[name] ?: "")
                }
                else -> {
                    out.append(c)
                    i++
                }
            }
        }
        return BoundSql(out.toString(), args.toTypedArray())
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

    private fun isCommentOnly(sql: String): Boolean {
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
                else -> return false
            }
        }
        return true
    }
}
