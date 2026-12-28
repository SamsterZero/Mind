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

enum class StatementExecutionKind {
    QUERY_WITH_ROWS,
    DML_INSERT,
    DML_UPDATE_OR_DELETE,
    OTHER,
}

/**
 * Splits SQL scripts into individual statements while ignoring semicolons inside
 * string literals, quoted identifiers (including escaped quotes), comments, and
 * `CREATE TRIGGER ... BEGIN ... END` bodies. Also classifies statements and extracts/binds parameters.
 */
object SqlStatementSplitter {

    fun split(source: CharSequence): List<SqlStatement> {
        val result = ArrayList<SqlStatement>()
        val len = source.length
        var i = 0
        var stmtStart = 0

        // Trigger body tracking for the current statement
        var isTriggerHeaderCheckDone = false
        var isCreateTrigger = false
        var triggerBlockDepth = 0
        var triggerCaseDepth = 0

        fun resetStatementTracking() {
            isTriggerHeaderCheckDone = false
            isCreateTrigger = false
            triggerBlockDepth = 0
            triggerCaseDepth = 0
        }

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
            resetStatementTracking()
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
                    if (triggerBlockDepth == 0) {
                        emitStatement(i)
                    }
                    i++
                }
                c.isLetter() || c == '_' -> {
                    val wordStart = i
                    i++
                    while (i < len && (source[i].isLetterOrDigit() || source[i] == '_')) i++
                    val word = source.subSequence(wordStart, i).toString().uppercase()

                    if (!isTriggerHeaderCheckDone) {
                        isTriggerHeaderCheckDone = true
                        isCreateTrigger = word == "CREATE" && startsWithCreateTrigger(source, wordStart)
                    }

                    if (isCreateTrigger) {
                        when (word) {
                            "BEGIN" -> triggerBlockDepth++
                            "CASE" -> if (triggerBlockDepth > 0) triggerCaseDepth++
                            "END" -> {
                                if (triggerCaseDepth > 0) {
                                    triggerCaseDepth--
                                } else if (triggerBlockDepth > 0) {
                                    triggerBlockDepth--
                                }
                            }
                        }
                    }
                }
                else -> i++
            }
        }

        if (stmtStart < len) {
            emitStatement(len)
        }
        return result
    }

    private fun startsWithCreateTrigger(source: CharSequence, createStart: Int): Boolean {
        val len = source.length
        var i = createStart + 6 // after "CREATE"
        val second = nextWordUpper(source, i) ?: return false
        if (second.first == "TRIGGER") return true
        if (second.first == "TEMP" || second.first == "TEMPORARY") {
            val third = nextWordUpper(source, second.second) ?: return false
            return third.first == "TRIGGER"
        }
        return false
    }

    private fun nextWordUpper(source: CharSequence, startIndex: Int): Pair<String, Int>? {
        val len = source.length
        var i = startIndex
        while (i < len) {
            val c = source[i]
            when {
                c.isWhitespace() -> i++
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
                c.isLetter() || c == '_' -> {
                    val start = i
                    i++
                    while (i < len && (source[i].isLetterOrDigit() || source[i] == '_')) i++
                    return source.subSequence(start, i).toString().uppercase() to i
                }
                else -> return null
            }
        }
        return null
    }

    fun statementAtOffset(statements: List<SqlStatement>, offset: Int): SqlStatement? =
        statements.firstOrNull { offset in it.startOffset..it.endOffset }

    /**
     * Returns the first SQL keyword in [sql] in uppercase, skipping leading whitespace,
     * `--` line comments, and `/* ... */` block comments.
     */
    fun firstKeywordUpper(sql: CharSequence): String =
        nextWordUpper(sql, 0)?.first.orEmpty()

    /**
     * Classifies a single SQL statement for execution, handling `WITH ... SELECT/INSERT/UPDATE/DELETE`
     * CTEs and `INSERT/UPDATE/DELETE ... RETURNING` clauses.
     */
    fun classifyExecution(sql: CharSequence): StatementExecutionKind {
        val tokens = topLevelKeywords(sql)
        if (tokens.isEmpty()) return StatementExecutionKind.OTHER

        val first = tokens.first()
        if (first == "SELECT" || first == "PRAGMA" || first == "EXPLAIN" || first == "VALUES") {
            return StatementExecutionKind.QUERY_WITH_ROWS
        }

        val mainVerb = if (first == "WITH") {
            tokens.drop(1).firstOrNull {
                it == "SELECT" || it == "INSERT" || it == "REPLACE" || it == "UPDATE" || it == "DELETE"
            } ?: "SELECT"
        } else {
            first
        }

        if (mainVerb == "SELECT" || mainVerb == "VALUES") {
            return StatementExecutionKind.QUERY_WITH_ROWS
        }

        val hasReturning = "RETURNING" in tokens
        if (hasReturning && (mainVerb == "INSERT" || mainVerb == "REPLACE" || mainVerb == "UPDATE" || mainVerb == "DELETE")) {
            return StatementExecutionKind.QUERY_WITH_ROWS
        }

        return when (mainVerb) {
            "INSERT", "REPLACE" -> StatementExecutionKind.DML_INSERT
            "UPDATE", "DELETE" -> StatementExecutionKind.DML_UPDATE_OR_DELETE
            else -> StatementExecutionKind.OTHER
        }
    }

    /**
     * Returns true if [sql] must execute outside an implicit transaction (e.g. `VACUUM`,
     * `PRAGMA`, `ATTACH`, `DETACH`).
     */
    fun requiresAutocommit(sql: CharSequence): Boolean {
        val kw = firstKeywordUpper(sql)
        return kw == "VACUUM" || kw == "PRAGMA" || kw == "ATTACH" || kw == "DETACH"
    }

    fun isTransactionControl(sql: CharSequence): Boolean {
        val kw = firstKeywordUpper(sql)
        return kw == "BEGIN" || kw == "COMMIT" || kw == "END" || kw == "ROLLBACK" ||
            kw == "SAVEPOINT" || kw == "RELEASE"
    }

    private fun topLevelKeywords(sql: CharSequence): List<String> {
        val result = ArrayList<String>()
        val len = sql.length
        var i = 0
        var parenDepth = 0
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
                c == '\'' || c == '"' || c == '`' -> i = skipQuoted(sql, i, c)
                c == '[' -> {
                    i++
                    while (i < len && sql[i] != ']') i++
                    if (i < len) i++
                }
                c == '(' -> {
                    parenDepth++
                    i++
                }
                c == ')' -> {
                    if (parenDepth > 0) parenDepth--
                    i++
                }
                c.isLetter() || c == '_' -> {
                    val start = i
                    i++
                    while (i < len && (sql[i].isLetterOrDigit() || sql[i] == '_')) i++
                    if (parenDepth == 0) {
                        result.add(sql.subSequence(start, i).toString().uppercase())
                    }
                }
                else -> i++
            }
        }
        return result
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
