package com.mysteriouszero.mind.database.common

import com.mysteriouszero.mind.database.api.SqlParameterValue

enum class SqlDialect {
    SQLITE,
    POSTGRESQL,
    MYSQL,
    MARIADB,
    CLICKHOUSE,
    ;

    val isMysqlFamily: Boolean get() = this == MYSQL || this == MARIADB

    companion object {
        fun fromEngineId(engineId: String): SqlDialect = when (engineId.lowercase()) {
            "postgres", "postgresql" -> POSTGRESQL
            "mysql" -> MYSQL
            "mariadb" -> MARIADB
            "clickhouse" -> CLICKHOUSE
            else -> SQLITE
        }
    }
}

data class SqlStatement(
    val sql: String,
    val startOffset: Int,
    val endOffset: Int,
    val delimiter: String = ";",
) {
    fun toExecutableSql(dialect: SqlDialect): String =
        if (dialect.isMysqlFamily && delimiter != ";") "DELIMITER $delimiter\n$sql" else sql
}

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
 * Splits SQL scripts into individual statements while honoring dialect-specific syntax:
 * - **SQLite:** string literals, `[bracket]`/quoted identifiers, comments, and `CREATE TRIGGER ... BEGIN ... END`.
 * - **PostgreSQL:** `$$...$$` / `$tag$...$tag$` dollar-quoted strings, `E'...'` escape strings, `::` casts.
 * - **MySQL / MariaDB:** `DELIMITER <token>` directives, `#` line comments, `\'` string escapes,
 *   backtick identifiers, and `/*!...*/` executable comments.
 */
object SqlStatementSplitter {

    fun split(
        source: CharSequence,
        dialect: SqlDialect = SqlDialect.SQLITE,
        noBackslashEscapes: Boolean = false,
        applySessionModeChanges: Boolean = true,
    ): List<SqlStatement> {
        val result = ArrayList<SqlStatement>()
        val len = source.length
        var i = 0
        var stmtStart = 0
        var activeDelimiter = ";"
        var effectiveNoBackslashEscapes = noBackslashEscapes

        // SQLite trigger body tracking for the current statement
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

        fun emitStatement(rawEnd: Int, delimiterLength: Int) {
            var s = stmtStart
            var e = rawEnd
            while (s < e && source[s].isWhitespace()) s++
            while (e > s && source[e - 1].isWhitespace()) e--
            if (e > s) {
                val sql = source.subSequence(s, e).toString()
                if (!isCommentOnly(sql, dialect)) {
                    result.add(SqlStatement(sql = sql, startOffset = s, endOffset = e, delimiter = activeDelimiter))
                    if (dialect.isMysqlFamily && applySessionModeChanges) {
                        parseMysqlSessionMode(sql)?.noBackslashEscapes?.let { effectiveNoBackslashEscapes = it }
                    }
                }
            }
            stmtStart = rawEnd + delimiterLength
            resetStatementTracking()
        }

        while (i < len) {
            if (dialect.isMysqlFamily && isAtLineStart(source, i, stmtStart)) {
                val directive = matchDelimiterDirective(source, i)
                if (directive != null) {
                    emitStatement(i, 0)
                    activeDelimiter = directive.first
                    i = directive.second
                    stmtStart = i
                    continue
                }
            }

            if (activeDelimiter != ";" && matchesAt(source, i, activeDelimiter)) {
                emitStatement(i, activeDelimiter.length)
                i += activeDelimiter.length
                continue
            }

            val c = source[i]
            when {
                c == '-' && i + 1 < len && source[i + 1] == '-' && (
                    !dialect.isMysqlFamily ||
                        i + 2 >= len ||
                        source[i + 2].isWhitespace() ||
                        source[i + 2].isISOControl()
                    ) -> {
                    i += 2
                    while (i < len && source[i] != '\n') i++
                }
                dialect.isMysqlFamily && c == '#' -> {
                    i++
                    while (i < len && source[i] != '\n') i++
                }
                c == '/' && i + 1 < len && source[i + 1] == '*' -> {
                    i = skipBlockComment(source, i, nested = dialect == SqlDialect.POSTGRESQL)
                }
                dialect == SqlDialect.POSTGRESQL && (c == 'E' || c == 'e') && i + 1 < len && source[i + 1] == '\'' -> {
                    i = skipQuoted(source, i + 1, '\'', allowBackslashEscape = true)
                }
                dialect == SqlDialect.POSTGRESQL && c == '$' -> {
                    val tagEnd = matchDollarTag(source, i)
                    if (tagEnd != -1) {
                        i = skipDollarQuoted(source, i, tagEnd)
                    } else {
                        i++
                    }
                }
                c == '\'' || c == '"' || c == '`' -> {
                    val allowBackslash = dialect.isMysqlFamily && !effectiveNoBackslashEscapes && (c == '\'' || c == '"')
                    i = skipQuoted(source, i, c, allowBackslashEscape = allowBackslash)
                }
                dialect == SqlDialect.SQLITE && c == '[' -> {
                    i++
                    while (i < len && source[i] != ']') i++
                    if (i < len) i++
                }
                activeDelimiter == ";" && c == ';' -> {
                    if (dialect != SqlDialect.SQLITE || triggerBlockDepth == 0) {
                        emitStatement(i, 1)
                    }
                    i++
                }
                c.isLetter() || c == '_' -> {
                    val wordStart = i
                    i++
                    while (i < len && (source[i].isLetterOrDigit() || source[i] == '_')) i++
                    if (dialect == SqlDialect.SQLITE) {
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
                }
                else -> i++
            }
        }

        if (stmtStart < len) {
            emitStatement(len, 0)
        }
        return result
    }

    private fun isAtLineStart(source: CharSequence, index: Int, stmtStart: Int): Boolean {
        var j = index - 1
        while (j >= stmtStart) {
            val ch = source[j]
            if (ch == '\n') return true
            if (!ch.isWhitespace()) return false
            j--
        }
        return index == stmtStart || j < 0 || source[j] == '\n'
    }

    /**
     * Matches `DELIMITER <token>` at [start] (with optional leading horizontal whitespace).
     * Returns `(newDelimiter, nextIndexAfterLine)` or `null`.
     */
    private fun matchDelimiterDirective(source: CharSequence, start: Int): Pair<String, Int>? {
        val len = source.length
        var i = start
        while (i < len && (source[i] == ' ' || source[i] == '\t')) i++
        val kwEnd = i + 9
        if (kwEnd > len) return null
        if (!source.subSequence(i, kwEnd).toString().equals("DELIMITER", ignoreCase = true)) return null
        if (kwEnd >= len || (source[kwEnd] != ' ' && source[kwEnd] != '\t')) return null

        var tokStart = kwEnd
        while (tokStart < len && (source[tokStart] == ' ' || source[tokStart] == '\t')) tokStart++
        if (tokStart >= len || source[tokStart] == '\n' || source[tokStart] == '\r') return null

        var tokEnd = tokStart
        while (tokEnd < len && !source[tokEnd].isWhitespace()) tokEnd++
        val token = source.subSequence(tokStart, tokEnd).toString()

        var lineEnd = tokEnd
        while (lineEnd < len && source[lineEnd] != '\n') lineEnd++
        if (lineEnd < len && source[lineEnd] == '\n') lineEnd++
        return token to lineEnd
    }

    private fun matchesAt(source: CharSequence, index: Int, token: String): Boolean {
        if (index + token.length > source.length) return false
        for (k in token.indices) {
            if (source[index + k] != token[k]) return false
        }
        return true
    }

    /**
     * If [start] begins a valid PostgreSQL dollar-quote tag (`$$` or `$tag$`), returns
     * the index immediately after the closing `$` of the opening tag; otherwise `-1`.
     */
    private fun matchDollarTag(source: CharSequence, start: Int): Int {
        val len = source.length
        if (start >= len || source[start] != '$') return -1
        var i = start + 1
        if (i < len && source[i] == '$') return i + 1
        if (i >= len || !(source[i].isLetter() || source[i] == '_')) return -1
        i++
        while (i < len && (source[i].isLetterOrDigit() || source[i] == '_')) i++
        return if (i < len && source[i] == '$') i + 1 else -1
    }

    private fun skipDollarQuoted(source: CharSequence, tagStart: Int, afterOpenTag: Int): Int {
        val tag = source.subSequence(tagStart, afterOpenTag).toString()
        var i = afterOpenTag
        val len = source.length
        while (i <= len - tag.length) {
            if (matchesAt(source, i, tag)) {
                return i + tag.length
            }
            i++
        }
        return len
    }

    private fun skipBlockComment(source: CharSequence, start: Int, nested: Boolean = false): Int {
        val len = source.length
        var i = start + 2
        var depth = 1
        while (i < len && depth > 0) {
            if (nested && source[i] == '/' && i + 1 < len && source[i + 1] == '*') {
                depth++
                i += 2
            } else if (source[i] == '*' && i + 1 < len && source[i + 1] == '/') {
                depth--
                i += 2
            } else {
                i++
            }
        }
        return i
    }

    private fun startsWithCreateTrigger(source: CharSequence, createStart: Int): Boolean {
        val i = createStart + 6 // after "CREATE"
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
                    i = skipBlockComment(source, i)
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
        if (first == "SELECT" || first == "PRAGMA" || first == "EXPLAIN" || first == "VALUES" ||
            first == "SHOW" || first == "DESCRIBE" || first == "DESC"
        ) {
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
            kw == "SAVEPOINT" || kw == "RELEASE" || kw == "START"
    }

    /**
     * Script statements that may change the SQLite file, including DML with RETURNING.
     * Treat unfamiliar statements conservatively.
     */
    fun mayWriteSqliteFile(sql: CharSequence): Boolean {
        val words = topLevelKeywords(sql)
        val first = words.firstOrNull() ?: return false
        return when (first) {
            "SELECT", "VALUES", "EXPLAIN", "ATTACH", "DETACH" -> false
            "WITH" -> words.drop(1).firstOrNull {
                it in setOf("SELECT", "VALUES", "INSERT", "REPLACE", "UPDATE", "DELETE")
            } !in setOf("SELECT", "VALUES")
            "PRAGMA" -> '=' in sql || ('(' in sql && words.lastOrNull() !in sqliteReadOnlyPragmas) ||
                words.any { it in setOf("INCREMENTAL_VACUUM", "OPTIMIZE", "WAL_CHECKPOINT", "SHRINK_MEMORY") }
            else -> !isTransactionControl(sql)
        }
    }

    private val sqliteReadOnlyPragmas = setOf(
        "TABLE_INFO", "TABLE_XINFO", "INDEX_LIST", "INDEX_INFO", "INDEX_XINFO",
        "FOREIGN_KEY_LIST", "FOREIGN_KEY_CHECK", "INTEGRITY_CHECK", "QUICK_CHECK",
    )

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
                    i = skipBlockComment(sql, i)
                }
                c == '\'' || c == '"' || c == '`' -> i = skipQuoted(sql, i, c, allowBackslashEscape = false)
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
     * identifiers, dollar-quoted strings, PostgreSQL `::` casts, and comments.
     *
     * Throws [IllegalArgumentException] if a referenced parameter is missing from [parameters].
     */
    fun bindParameters(
        sql: String,
        parameters: Map<String, SqlParameterValue>,
        dialect: SqlDialect = SqlDialect.SQLITE,
    ): BoundSql {
        val out = StringBuilder(sql.length)
        val args = ArrayList<SqlParameterValue>()
        var positionalIndex = 1
        var i = 0
        val len = sql.length

        while (i < len) {
            val c = sql[i]
            when {
                dialect == SqlDialect.POSTGRESQL && (c == 'E' || c == 'e') && i + 1 < len && sql[i + 1] == '\'' -> {
                    val end = skipQuoted(sql, i + 1, '\'', allowBackslashEscape = true)
                    out.append(sql, i, end)
                    i = end
                }
                dialect == SqlDialect.POSTGRESQL && c == '$' -> {
                    val tagEnd = matchDollarTag(sql, i)
                    if (tagEnd != -1) {
                        val end = skipDollarQuoted(sql, i, tagEnd)
                        out.append(sql, i, end)
                        i = end
                    } else if (i + 1 < len && (sql[i + 1].isLetter() || sql[i + 1] == '_')) {
                        i++
                        val nameStart = i
                        while (i < len && (sql[i].isLetterOrDigit() || sql[i] == '_')) i++
                        val name = sql.substring(nameStart, i)
                        val fullName = "\$$name"
                        val value = parameters[fullName] ?: parameters[name]
                            ?: throw IllegalArgumentException("Missing bind parameter: $fullName")
                        out.append('?')
                        args.add(value)
                    } else {
                        out.append(c)
                        i++
                    }
                }
                c == '\'' || c == '"' || c == '`' -> {
                    val allowBackslash = dialect.isMysqlFamily && (c == '\'' || c == '"')
                    val end = skipQuoted(sql, i, c, allowBackslashEscape = allowBackslash)
                    out.append(sql, i, end)
                    i = end
                }
                dialect == SqlDialect.SQLITE && c == '[' -> {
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
                dialect.isMysqlFamily && c == '#' -> {
                    val start = i
                    while (i < len && sql[i] != '\n') i++
                    out.append(sql, start, i)
                }
                c == '/' && i + 1 < len && sql[i + 1] == '*' -> {
                    val end = skipBlockComment(sql, i, nested = dialect == SqlDialect.POSTGRESQL)
                    out.append(sql, i, end)
                    i = end
                }
                c == ':' && i + 1 < len && sql[i + 1] == ':' -> {
                    // PostgreSQL type cast operator (e.g. value::jsonb)
                    out.append("::")
                    i += 2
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
     * from [sql], skipping strings, quoted/bracketed identifiers, dollar-quoted strings,
     * PostgreSQL `::` casts, and comments.
     */
    fun extractParameterNames(
        sql: CharSequence,
        dialect: SqlDialect = SqlDialect.SQLITE,
    ): List<String> {
        val names = LinkedHashSet<String>()
        var positionalIndex = 1
        var i = 0
        val len = sql.length

        while (i < len) {
            val c = sql[i]
            when {
                dialect == SqlDialect.POSTGRESQL && (c == 'E' || c == 'e') && i + 1 < len && sql[i + 1] == '\'' -> {
                    i = skipQuoted(sql, i + 1, '\'', allowBackslashEscape = true)
                }
                dialect == SqlDialect.POSTGRESQL && c == '$' -> {
                    val tagEnd = matchDollarTag(sql, i)
                    if (tagEnd != -1) {
                        i = skipDollarQuoted(sql, i, tagEnd)
                    } else if (i + 1 < len && (sql[i + 1].isLetter() || sql[i + 1] == '_')) {
                        i++
                        val nameStart = i
                        while (i < len && (sql[i].isLetterOrDigit() || sql[i] == '_')) i++
                        names.add("\$${sql.subSequence(nameStart, i)}")
                    } else {
                        i++
                    }
                }
                c == '\'' || c == '"' || c == '`' -> {
                    val allowBackslash = dialect.isMysqlFamily && (c == '\'' || c == '"')
                    i = skipQuoted(sql, i, c, allowBackslashEscape = allowBackslash)
                }
                dialect == SqlDialect.SQLITE && c == '[' -> {
                    i++
                    while (i < len && sql[i] != ']') i++
                    if (i < len) i++
                }
                c == '-' && i + 1 < len && sql[i + 1] == '-' && (
                    !dialect.isMysqlFamily ||
                        i + 2 >= len ||
                        sql[i + 2].isWhitespace() ||
                        sql[i + 2].isISOControl()
                    ) -> {
                    i += 2
                    while (i < len && sql[i] != '\n') i++
                }
                dialect.isMysqlFamily && c == '#' -> {
                    i++
                    while (i < len && sql[i] != '\n') i++
                }
                c == '/' && i + 1 < len && sql[i + 1] == '*' -> {
                    i = skipBlockComment(sql, i, nested = dialect == SqlDialect.POSTGRESQL)
                }
                c == ':' && i + 1 < len && sql[i + 1] == ':' -> {
                    i += 2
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

    private fun skipQuoted(
        source: CharSequence,
        startIndex: Int,
        quote: Char,
        allowBackslashEscape: Boolean,
    ): Int {
        val len = source.length
        var i = startIndex + 1
        while (i < len) {
            val ch = source[i]
            if (allowBackslashEscape && ch == '\\' && i + 1 < len) {
                i += 2
            } else if (ch == quote) {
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

    private fun isCommentOnly(sql: String, dialect: SqlDialect): Boolean {
        var i = 0
        val len = sql.length
        while (i < len) {
            val c = sql[i]
            when {
                c.isWhitespace() -> i++
                c == '-' && i + 1 < len && sql[i + 1] == '-' && (
                    !dialect.isMysqlFamily ||
                        i + 2 >= len ||
                        sql[i + 2].isWhitespace() ||
                        sql[i + 2].isISOControl()
                    ) -> {
                    i += 2
                    while (i < len && sql[i] != '\n') i++
                }
                dialect.isMysqlFamily && c == '#' -> {
                    i++
                    while (i < len && sql[i] != '\n') i++
                }
                c == '/' && i + 1 < len && sql[i + 1] == '*' -> {
                    // MySQL/MariaDB executable comments /*! ... */ contain SQL and are NOT comment-only.
                    if (dialect.isMysqlFamily && i + 2 < len && sql[i + 2] == '!') {
                        return false
                    }
                    i = skipBlockComment(sql, i, nested = dialect == SqlDialect.POSTGRESQL)
                }
                else -> return false
            }
        }
        return true
    }

    /**
     * Resolves the single SQL statement containing [cursorOffset], ignoring any active selection.
     * When the cursor sits immediately after a delimiter on the same line or in trailing whitespace,
     * the adjacent statement is selected; otherwise the nearest statement is returned.
     */
    fun statementAtCursor(
        source: CharSequence,
        cursorOffset: Int,
        dialect: SqlDialect = SqlDialect.SQLITE,
        noBackslashEscapes: Boolean = false,
    ): SqlStatement? {
        val statements = split(
            source,
            dialect,
            noBackslashEscapes = noBackslashEscapes,
            applySessionModeChanges = false,
        )
        if (statements.isEmpty()) return null
        val pos = cursorOffset.coerceIn(0, source.length)

        statements.firstOrNull { pos in it.startOffset..it.endOffset }?.let { return it }

        for (i in statements.indices) {
            val current = statements[i]
            val next = statements.getOrNull(i + 1)
            if (pos > current.endOffset && (next == null || pos < next.startOffset)) {
                val gap = source.subSequence(current.endOffset, pos)
                val hasNewlineBeforeCursor = gap.any { it == '\n' }
                return if (!hasNewlineBeforeCursor || next == null) current else next
            }
        }

        return statements.first()
    }

    private val destructiveKeywords = setOf("DROP", "TRUNCATE", "DELETE", "UPDATE")

    /**
     * Returns any destructive SQL keywords (`DROP`, `TRUNCATE`, `DELETE`, `UPDATE`) appearing
     * outside comments, string literals, and quoted identifiers across [source].
     */
    fun findDestructiveKeywords(
        source: CharSequence,
        dialect: SqlDialect = SqlDialect.SQLITE,
    ): Set<String> {
        val found = LinkedHashSet<String>()
        for (stmt in split(source, dialect)) {
            for ((word, _) in tokenizeTopLevelWords(stmt.sql, dialect)) {
                if (word in destructiveKeywords) {
                    found.add(word)
                }
            }
        }
        return found
    }

    /**
     * Returns human-readable confirmation reasons for statements in [source] that are
     * destructive: `DROP`, `TRUNCATE`, or `DELETE` / `UPDATE` without a top-level `WHERE` clause.
     */
    fun findDestructiveReasons(
        source: CharSequence,
        dialect: SqlDialect = SqlDialect.SQLITE,
        noBackslashEscapes: Boolean = false,
    ): Set<String> {
        data class BodyState(val kind: String, var hasWhere: Boolean = false)

        val reasons = LinkedHashSet<String>()
        var effectiveNoBackslashEscapes = noBackslashEscapes
        for (stmt in split(source, dialect, noBackslashEscapes = noBackslashEscapes)) {
            val words = tokenizeTopLevelWords(stmt.sql, dialect, effectiveNoBackslashEscapes)
            if (dialect.isMysqlFamily) {
                val mode = parseMysqlSessionMode(stmt.sql)
                if (mode == MysqlSessionMode.UNKNOWN) {
                    reasons.add("an unverified session sql_mode change")
                    // After an unknown change, neither quote interpretation is reliable.
                    break
                }
                mode?.noBackslashEscapes?.let { effectiveNoBackslashEscapes = it }
            }
            if (words.isEmpty()) continue
            val activeBodies = HashMap<Int, BodyState>()
            val prevWordByDepth = HashMap<Int, String>()
            val prevPrevWordByDepth = HashMap<Int, String>()
            val insertDepths = HashSet<Int>()
            val conflictDepths = HashSet<Int>()
            var prevDepth = 0

            fun flushAllBodies() {
                for (body in activeBodies.values) {
                    if (!body.hasWhere) {
                        reasons.add("${body.kind} without WHERE")
                    }
                }
                activeBodies.clear()
                insertDepths.clear()
                conflictDepths.clear()
                prevWordByDepth.clear()
                prevPrevWordByDepth.clear()
            }

            fun flushDepthAbove(targetDepth: Int) {
                val closed = activeBodies.keys.filter { it > targetDepth }
                for (depth in closed) {
                    val body = activeBodies.remove(depth) ?: continue
                    if (!body.hasWhere) {
                        reasons.add("${body.kind} without WHERE")
                    }
                }
                insertDepths.removeAll { it > targetDepth }
                conflictDepths.removeAll { it > targetDepth }
                prevWordByDepth.keys.removeAll { it > targetDepth }
                prevPrevWordByDepth.keys.removeAll { it > targetDepth }
            }

            for ((word, parenDepth) in words) {
                if (word == ";") {
                    flushAllBodies()
                    prevDepth = parenDepth
                    continue
                }
                if (parenDepth < prevDepth) {
                    flushDepthAbove(parenDepth)
                }
                prevDepth = parenDepth
                val prevInBody = prevWordByDepth[parenDepth]
                val prevPrevInBody = prevPrevWordByDepth[parenDepth]
                when (word) {
                    "INSERT" -> insertDepths.add(parenDepth)
                    "CONFLICT" -> {
                        if (!dialect.isMysqlFamily && prevInBody == "ON" && parenDepth in insertDepths) {
                            conflictDepths.add(parenDepth)
                        }
                    }
                    "DROP" -> reasons.add("DROP")
                    "TRUNCATE" -> {
                        if (prevInBody == null && parenDepth == 0) {
                            reasons.add("TRUNCATE")
                        }
                    }
                    "DELETE" -> {
                        if (prevInBody != "ON") {
                            val previous = activeBodies.put(parenDepth, BodyState(word))
                            if (previous != null && !previous.hasWhere) {
                                reasons.add("${previous.kind} without WHERE")
                            }
                        }
                    }
                    "UPDATE" -> {
                        val isQualifier = prevInBody == "ON" ||
                            (prevInBody == "DO" && parenDepth in conflictDepths) ||
                            prevInBody == "FOR" ||
                            (prevInBody == "KEY" && prevPrevInBody == "DUPLICATE")
                        if (!isQualifier) {
                            val previous = activeBodies.put(parenDepth, BodyState(word))
                            if (previous != null && !previous.hasWhere) {
                                reasons.add("${previous.kind} without WHERE")
                            }
                        }
                    }
                    "WHERE" -> {
                        activeBodies[parenDepth]?.hasWhere = true
                    }
                }
                if (prevInBody != null) {
                    prevPrevWordByDepth[parenDepth] = prevInBody
                }
                prevWordByDepth[parenDepth] = word
            }
            for (body in activeBodies.values) {
                if (!body.hasWhere) {
                    reasons.add("${body.kind} without WHERE")
                }
            }
        }
        return reasons
    }

    private enum class MysqlSessionMode(val noBackslashEscapes: Boolean?) {
        BACKSLASH_ESCAPES(false),
        NO_BACKSLASH_ESCAPES(true),
        UNKNOWN(null),
    }

    private val mysqlSessionModeAssignment = Regex(
        """^\s*(?:(?:SESSION|LOCAL)\s+|@@(?:(?:SESSION|LOCAL)\.)?)?sql_mode\s*:?=\s*(.*)$""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
    private val plainMysqlModeList = Regex("""['"][a-zA-Z0-9_,\s]*['"]""")

    private fun parseMysqlSessionMode(stmtSql: String): MysqlSessionMode? {
        val (keyword, end) = nextWordUpper(stmtSql, 0) ?: return null
        if (keyword != "SET") return null
        val rhs = mysqlSessionModeAssignment.matchEntire(stmtSql.substring(end).trimEnd())
            ?.groupValues?.get(1) ?: return null
        if (!plainMysqlModeList.matches(rhs) || rhs.first() != rhs.last()) return MysqlSessionMode.UNKNOWN
        val modes = rhs.substring(1, rhs.lastIndex).split(',')
        return if (modes.any { it.trim().equals("NO_BACKSLASH_ESCAPES", ignoreCase = true) }) {
            MysqlSessionMode.NO_BACKSLASH_ESCAPES
        } else {
            MysqlSessionMode.BACKSLASH_ESCAPES
        }
    }

    private fun tokenizeTopLevelWords(
        sql: String,
        dialect: SqlDialect,
        noBackslashEscapes: Boolean = false,
    ): List<Pair<String, Int>> {
        val words = ArrayList<Pair<String, Int>>()
        val len = sql.length
        var i = 0
        var parenDepth = 0
        while (i < len) {
            val c = sql[i]
            when {
                c.isWhitespace() -> i++
                c == '(' -> {
                    parenDepth++
                    i++
                }
                c == ')' -> {
                    if (parenDepth > 0) parenDepth--
                    i++
                }
                c == '-' && i + 1 < len && sql[i + 1] == '-' && (
                    !dialect.isMysqlFamily ||
                        i + 2 >= len ||
                        sql[i + 2].isWhitespace() ||
                        sql[i + 2].isISOControl()
                    ) -> {
                    i += 2
                    while (i < len && sql[i] != '\n') i++
                }
                dialect.isMysqlFamily && c == '#' -> {
                    i++
                    while (i < len && sql[i] != '\n') i++
                }
                c == '/' && i + 1 < len && sql[i + 1] == '*' -> {
                    if (dialect.isMysqlFamily && i + 2 < len && sql[i + 2] == '!') {
                        val closeIdx = sql.indexOf("*/", i + 3)
                        val contentEnd = if (closeIdx >= 0) closeIdx else len
                        words.add(";" to parenDepth)
                        words.addAll(
                            tokenizeTopLevelWords(
                                sql = sql.substring(i + 3, contentEnd),
                                dialect = dialect,
                                noBackslashEscapes = noBackslashEscapes,
                            ),
                        )
                        words.add(";" to parenDepth)
                        i = if (closeIdx >= 0) closeIdx + 2 else len
                    } else {
                        i = skipBlockComment(sql, i, nested = dialect == SqlDialect.POSTGRESQL)
                    }
                }
                c == '\'' || c == '"' || (c == '`' && dialect != SqlDialect.POSTGRESQL) -> {
                    i = skipQuoted(
                        source = sql,
                        startIndex = i,
                        quote = c,
                        allowBackslashEscape = (dialect.isMysqlFamily && !noBackslashEscapes && (c == '\'' || c == '"')) ||
                            (dialect == SqlDialect.POSTGRESQL && c == '\'' && i > 0 && (sql[i - 1] == 'E' || sql[i - 1] == 'e')),
                    )
                }
                dialect == SqlDialect.SQLITE && c == '[' -> {
                    i++
                    while (i < len && sql[i] != ']') i++
                    if (i < len) i++
                }
                dialect == SqlDialect.POSTGRESQL && c == '$' -> {
                    val tagEnd = matchDollarTag(sql, i)
                    if (tagEnd != -1) {
                        i = skipDollarQuoted(sql, i, tagEnd)
                    } else {
                        i++
                        if (i < len && (sql[i].isLetterOrDigit() || sql[i] == '_')) {
                            while (i < len && (sql[i].isLetterOrDigit() || sql[i] == '_')) i++
                        }
                    }
                }
                (c == ':' || c == '@' || (c == '$' && dialect == SqlDialect.SQLITE)) &&
                    !(c == ':' && i + 1 < len && sql[i + 1] == ':') &&
                    i + 1 < len &&
                    (sql[i + 1].isLetter() || sql[i + 1] == '_') -> {
                    i += 2
                    while (i < len && (sql[i].isLetterOrDigit() || sql[i] == '_')) i++
                }
                c.isLetter() || c == '_' || (c.code >= 0x80 && !c.isWhitespace() && !c.isISOControl()) -> {
                    val start = i
                    i++
                    while (
                        i < len &&
                        (
                            sql[i].isLetterOrDigit() ||
                                sql[i] == '_' ||
                                sql[i] == '$' ||
                                (sql[i].code >= 0x80 && !sql[i].isWhitespace() && !sql[i].isISOControl())
                            )
                    ) {
                        i++
                    }
                    words.add(sql.subSequence(start, i).toString().uppercase() to parenDepth)
                }
                c == ';' -> {
                    words.add(";" to parenDepth)
                    i++
                }
                else -> i++
            }
        }
        return words
    }
}
