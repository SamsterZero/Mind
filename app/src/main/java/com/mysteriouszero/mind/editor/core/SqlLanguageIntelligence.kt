package com.mysteriouszero.mind.editor.core

data class SqlDialectProfile(
    val id: String,
    val keywords: Set<String>,
    val functions: Set<String>,
    val supportsBracketIdentifiers: Boolean = true,
) {
    companion object {
        val SQLITE = SqlDialectProfile(
            id = "sqlite",
            keywords = setOf(
                "SELECT", "FROM", "WHERE", "AND", "OR", "NOT", "IN", "IS", "NULL",
                "AS", "DISTINCT", "ORDER", "BY", "ASC", "DESC", "GROUP", "HAVING",
                "LIMIT", "OFFSET", "JOIN", "INNER", "LEFT", "RIGHT", "CROSS", "ON",
                "UNION", "ALL", "EXCEPT", "INTERSECT", "INSERT", "INTO", "VALUES",
                "UPDATE", "SET", "DELETE", "CREATE", "TABLE", "VIEW", "INDEX",
                "TRIGGER", "IF", "EXISTS", "DROP", "ALTER", "ADD", "COLUMN",
                "RENAME", "TO", "PRIMARY", "KEY", "AUTOINCREMENT", "UNIQUE",
                "CHECK", "DEFAULT", "FOREIGN", "REFERENCES", "CASCADE", "CONFLICT",
                "RETURNING", "WITH", "RECURSIVE", "CASE", "WHEN", "THEN", "ELSE",
                "END", "CAST", "LIKE", "GLOB", "BETWEEN", "EXISTS", "BEGIN",
                "COMMIT", "ROLLBACK", "TRANSACTION", "PRAGMA", "EXPLAIN", "QUERY",
                "PLAN", "VACUUM", "ANALYZE", "ATTACH", "DETACH", "REPLACE",
            ),
            functions = setOf(
                "COUNT", "SUM", "AVG", "MIN", "MAX", "TOTAL", "GROUP_CONCAT",
                "COALESCE", "IFNULL", "NULLIF", "IIF", "TYPEOF", "LENGTH",
                "SUBSTR", "SUBSTRING", "TRIM", "LTRIM", "RTRIM", "UPPER", "LOWER",
                "REPLACE", "INSTR", "PRINTF", "FORMAT", "ABS", "ROUND", "RANDOM",
                "HEX", "UNHEX", "QUOTE", "UNICODE", "CHAR", "DATE", "TIME",
                "DATETIME", "JULIANDAY", "STRFTIME", "UNIXEPOCH", "JSON",
                "JSON_EXTRACT", "JSON_ARRAY", "JSON_OBJECT", "JSON_TYPE",
                "LAST_INSERT_ROWID", "CHANGES", "TOTAL_CHANGES", "SQLITE_VERSION",
            ),
        )

        val POSTGRESQL = SqlDialectProfile(
            id = "postgres",
            supportsBracketIdentifiers = false,
            keywords = setOf(
                "SELECT", "FROM", "WHERE", "AND", "OR", "NOT", "IN", "IS", "NULL",
                "AS", "DISTINCT", "ORDER", "BY", "ASC", "DESC", "NULLS", "FIRST",
                "LAST", "GROUP", "HAVING", "LIMIT", "OFFSET", "FETCH", "NEXT",
                "ROWS", "ONLY", "JOIN", "INNER", "LEFT", "RIGHT", "FULL", "OUTER",
                "CROSS", "LATERAL", "ON", "USING", "UNION", "ALL", "EXCEPT",
                "INTERSECT", "INSERT", "INTO", "VALUES", "UPDATE", "SET", "DELETE",
                "CREATE", "TABLE", "VIEW", "MATERIALIZED", "INDEX", "CONCURRENTLY",
                "TRIGGER", "FUNCTION", "PROCEDURE", "SCHEMA", "SEQUENCE", "TYPE",
                "IF", "EXISTS", "DROP", "ALTER", "ADD", "COLUMN", "RENAME", "TO",
                "PRIMARY", "KEY", "SERIAL", "BIGSERIAL", "GENERATED", "ALWAYS",
                "IDENTITY", "UNIQUE", "CHECK", "DEFAULT", "FOREIGN", "REFERENCES",
                "CASCADE", "RESTRICT", "ON", "CONFLICT", "DO", "NOTHING",
                "RETURNING", "WITH", "RECURSIVE", "CASE", "WHEN", "THEN", "ELSE",
                "END", "CAST", "LIKE", "ILIKE", "SIMILAR", "BETWEEN", "BEGIN",
                "COMMIT", "ROLLBACK", "TRANSACTION", "EXPLAIN", "ANALYZE",
                "VACUUM", "TRUNCATE", "GRANT", "REVOKE", "COMMENT",
            ),
            functions = setOf(
                "COUNT", "SUM", "AVG", "MIN", "MAX", "STRING_AGG", "ARRAY_AGG",
                "JSON_AGG", "JSONB_AGG", "COALESCE", "NULLIF", "GREATEST", "LEAST",
                "LENGTH", "CHAR_LENGTH", "SUBSTRING", "TRIM", "BTRIM", "LTRIM",
                "RTRIM", "UPPER", "LOWER", "INITCAP", "REPLACE", "SPLIT_PART",
                "REGEXP_REPLACE", "FORMAT", "CONCAT", "CONCAT_WS", "ABS", "ROUND",
                "CEIL", "FLOOR", "RANDOM", "NOW", "CURRENT_DATE", "CURRENT_TIMESTAMP",
                "DATE_TRUNC", "DATE_PART", "EXTRACT", "TO_CHAR", "TO_TIMESTAMP",
                "AGE", "JSON_BUILD_OBJECT", "JSONB_BUILD_OBJECT", "JSONB_EXTRACT_PATH_TEXT",
                "ROW_NUMBER", "RANK", "DENSE_RANK", "LAG", "LEAD", "VERSION",
            ),
        )

        val MYSQL = SqlDialectProfile(
            id = "mysql",
            supportsBracketIdentifiers = false,
            keywords = setOf(
                "SELECT", "FROM", "WHERE", "AND", "OR", "NOT", "IN", "IS", "NULL",
                "AS", "DISTINCT", "ORDER", "BY", "ASC", "DESC", "GROUP", "HAVING",
                "LIMIT", "OFFSET", "JOIN", "INNER", "LEFT", "RIGHT", "CROSS", "ON",
                "USING", "UNION", "ALL", "EXCEPT", "INTERSECT", "INSERT", "INTO",
                "VALUES", "UPDATE", "SET", "DELETE", "REPLACE", "CREATE", "TABLE",
                "VIEW", "INDEX", "TRIGGER", "PROCEDURE", "FUNCTION", "DATABASE",
                "IF", "EXISTS", "DROP", "ALTER", "ADD", "COLUMN", "MODIFY",
                "CHANGE", "RENAME", "TO", "PRIMARY", "KEY", "AUTO_INCREMENT",
                "UNIQUE", "CHECK", "DEFAULT", "FOREIGN", "REFERENCES", "CASCADE",
                "RESTRICT", "ON", "DUPLICATE", "WITH", "RECURSIVE", "CASE", "WHEN",
                "THEN", "ELSE", "END", "CAST", "CONVERT", "LIKE", "REGEXP",
                "BETWEEN", "BEGIN", "COMMIT", "ROLLBACK", "START", "TRANSACTION",
                "EXPLAIN", "ANALYZE", "OPTIMIZE", "SHOW", "DESCRIBE", "USE",
                "TRUNCATE", "ENGINE", "CHARSET", "COLLATE",
            ),
            functions = setOf(
                "COUNT", "SUM", "AVG", "MIN", "MAX", "GROUP_CONCAT", "JSON_ARRAYAGG",
                "JSON_OBJECTAGG", "COALESCE", "IFNULL", "NULLIF", "IF", "LENGTH",
                "CHAR_LENGTH", "SUBSTRING", "SUBSTR", "TRIM", "LTRIM", "RTRIM",
                "UPPER", "LOWER", "REPLACE", "INSTR", "CONCAT", "CONCAT_WS",
                "FORMAT", "ABS", "ROUND", "CEIL", "FLOOR", "RAND", "NOW",
                "CURDATE", "CURTIME", "CURRENT_TIMESTAMP", "DATE_FORMAT",
                "DATEDIFF", "DATE_ADD", "DATE_SUB", "EXTRACT", "JSON_EXTRACT",
                "JSON_UNQUOTE", "JSON_OBJECT", "JSON_ARRAY", "LAST_INSERT_ID",
                "ROW_COUNT", "VERSION", "DATABASE",
            ),
        )

        val MARIADB = MYSQL.copy(
            id = "mariadb",
            keywords = MYSQL.keywords + setOf("RETURNING", "SEQUENCE", "NEXT", "PREVIOUS"),
        )

        fun forEngine(engineId: String): SqlDialectProfile = when (engineId.lowercase()) {
            "postgres", "postgresql" -> POSTGRESQL
            "mysql" -> MYSQL
            "mariadb" -> MARIADB
            else -> SQLITE
        }
    }
}

/**
 * Pluggable SQL language intelligence providing dialect-aware completion,
 * syntax diagnostics (unclosed strings/comments, unmatched brackets), and
 * comment-preserving SQL formatting.
 */
class SqlLanguageIntelligence(
    private val dialect: SqlDialectProfile = SqlDialectProfile.SQLITE,
) : LanguageIntelligenceProvider {

    override val languageId: String = dialect.id

    override fun matchBracket(
        text: CharSequence,
        cursorOffset: Int,
    ): BracketMatch? = BracketMatcher.findMatch(
        text = text,
        cursorOffset = cursorOffset,
        supportsBracketIdentifiers = dialect.supportsBracketIdentifiers,
    )

    override fun extractCompletionContext(
        text: CharSequence,
        cursorOffset: Int,
    ): CompletionContext {
        val clamped = cursorOffset.coerceIn(0, text.length)
        var start = clamped
        while (start > 0 && isIdentifierChar(text[start - 1])) {
            start--
        }
        val prefix = text.subSequence(start, clamped).toString()

        var qualifier: String? = null
        if (start > 0 && text[start - 1] == '.') {
            var qStart = start - 1
            while (qStart > 0 && isIdentifierChar(text[qStart - 1])) {
                qStart--
            }
            if (qStart < start - 1) {
                qualifier = text.subSequence(qStart, start - 1).toString()
            }
        }

        val previousToken = if (qualifier == null) findPreviousWord(text, start) else null
        return CompletionContext(
            text = text,
            cursorOffset = clamped,
            prefix = prefix,
            prefixStartOffset = start,
            previousToken = previousToken,
            qualifier = qualifier,
        )
    }

    override fun complete(
        context: CompletionContext,
        schema: SchemaCompletionSource,
    ): List<CompletionItem> {
        val prefix = context.prefix
        val qualifier = context.qualifier
        if (qualifier == null && prefix.isEmpty()) {
            return emptyList()
        }

        val candidates = ArrayList<CompletionItem>()
        if (qualifier != null) {
            val matchedColumns = schema.columnsByObject.entries
                .firstOrNull { it.key.equals(qualifier, ignoreCase = true) }
                ?.value
                .orEmpty()
            matchedColumns.forEach { col ->
                candidates.add(
                    CompletionItem(
                        label = col,
                        kind = CompletionKind.COLUMN,
                        detail = qualifier,
                        sortPriority = 100,
                    ),
                )
            }
        } else {
            val prev = context.previousToken?.uppercase()
            val preferObjects = prev in OBJECT_PRECEDING_TOKENS
            val preferColumns = prev in COLUMN_PRECEDING_TOKENS

            schema.tables.forEach { table ->
                candidates.add(
                    CompletionItem(
                        label = table,
                        kind = CompletionKind.TABLE,
                        detail = "table",
                        sortPriority = if (preferObjects) 120 else 70,
                    ),
                )
            }
            schema.views.forEach { view ->
                candidates.add(
                    CompletionItem(
                        label = view,
                        kind = CompletionKind.VIEW,
                        detail = "view",
                        sortPriority = if (preferObjects) 115 else 65,
                    ),
                )
            }

            val seenColumns = HashSet<String>()
            for ((tableName, cols) in schema.columnsByObject) {
                for (col in cols) {
                    if (seenColumns.add("$tableName.$col")) {
                        candidates.add(
                            CompletionItem(
                                label = col,
                                kind = CompletionKind.COLUMN,
                                detail = tableName,
                                sortPriority = if (preferColumns) 110 else 55,
                            ),
                        )
                    }
                }
            }

            dialect.functions.forEach { fn ->
                candidates.add(
                    CompletionItem(
                        label = fn,
                        insertText = "$fn()",
                        kind = CompletionKind.FUNCTION,
                        detail = "function",
                        sortPriority = if (preferObjects) 20 else 50,
                    ),
                )
            }

            dialect.keywords.forEach { kw ->
                candidates.add(
                    CompletionItem(
                        label = kw,
                        kind = CompletionKind.KEYWORD,
                        detail = "keyword",
                        sortPriority = if (preferObjects) 15 else 45,
                    ),
                )
            }
        }

        val lowerPrefix = prefix.lowercase()
        return candidates
            .asSequence()
            .filter { item ->
                prefix.isEmpty() || item.label.lowercase().contains(lowerPrefix)
            }
            .distinctBy { "${it.kind}:${it.label.lowercase()}:${it.detail.orEmpty()}" }
            .sortedWith(
                compareByDescending<CompletionItem> {
                    when {
                        prefix.isEmpty() -> 1
                        it.label.equals(prefix, ignoreCase = true) -> 4
                        it.label.startsWith(prefix, ignoreCase = false) -> 3
                        it.label.startsWith(prefix, ignoreCase = true) -> 2
                        else -> 1
                    }
                }
                    .thenByDescending { it.sortPriority }
                    .thenBy { it.label.length }
                    .thenBy { it.label },
            )
            .take(25)
            .toList()
    }

    override fun diagnose(text: CharSequence): List<EditorDiagnostic> {
        if (text.isEmpty()) return emptyList()
        val diagnostics = ArrayList<EditorDiagnostic>()
        val openBrackets = ArrayDeque<Pair<Char, Int>>()

        var i = 0
        val len = text.length
        while (i < len) {
            val ch = text[i]
            when {
                ch == '\'' || ch == '"' || ch == '`' -> {
                    val quoteStart = i
                    val quote = ch
                    i++
                    var closed = false
                    while (i < len) {
                        if (text[i] == quote) {
                            if (i + 1 < len && text[i + 1] == quote) {
                                i += 2
                            } else {
                                closed = true
                                i++
                                break
                            }
                        } else {
                            i++
                        }
                    }
                    if (!closed) {
                        diagnostics.add(
                            EditorDiagnostic(
                                startOffset = quoteStart,
                                endOffset = len,
                                message = "Unclosed string or identifier literal ($quote)",
                                severity = DiagnosticSeverity.ERROR,
                            ),
                        )
                    }
                }
                dialect.supportsBracketIdentifiers && ch == '[' -> {
                    val bracketStart = i
                    i++
                    var closed = false
                    while (i < len) {
                        if (text[i] == ']') {
                            if (i + 1 < len && text[i + 1] == ']') {
                                i += 2
                            } else {
                                closed = true
                                i++
                                break
                            }
                        } else {
                            i++
                        }
                    }
                    if (!closed) {
                        diagnostics.add(
                            EditorDiagnostic(
                                startOffset = bracketStart,
                                endOffset = len,
                                message = "Unclosed bracket-quoted identifier ([...])",
                                severity = DiagnosticSeverity.ERROR,
                            ),
                        )
                    }
                }
                ch == '-' && i + 1 < len && text[i + 1] == '-' -> {
                    i += 2
                    while (i < len && text[i] != '\n') i++
                }
                ch == '/' && i + 1 < len && text[i + 1] == '*' -> {
                    val commentStart = i
                    i += 2
                    var closed = false
                    while (i + 1 < len) {
                        if (text[i] == '*' && text[i + 1] == '/') {
                            closed = true
                            i += 2
                            break
                        }
                        i++
                    }
                    if (!closed) {
                        diagnostics.add(
                            EditorDiagnostic(
                                startOffset = commentStart,
                                endOffset = len,
                                message = "Unclosed block comment (/* ... */)",
                                severity = DiagnosticSeverity.ERROR,
                            ),
                        )
                        i = len
                    }
                }
                ch == '(' || ch == '[' || ch == '{' -> {
                    openBrackets.addLast(ch to i)
                    i++
                }
                ch == ')' || ch == ']' || ch == '}' -> {
                    val expectedOpen = when (ch) {
                        ')' -> '('
                        ']' -> '['
                        else -> '{'
                    }
                    if (openBrackets.isEmpty()) {
                        diagnostics.add(
                            EditorDiagnostic(
                                startOffset = i,
                                endOffset = i + 1,
                                message = "Unmatched closing '$ch'",
                                severity = DiagnosticSeverity.ERROR,
                            ),
                        )
                    } else {
                        val (openCh, openPos) = openBrackets.removeLast()
                        if (openCh != expectedOpen) {
                            diagnostics.add(
                                EditorDiagnostic(
                                    startOffset = i,
                                    endOffset = i + 1,
                                    message = "Mismatched '$ch' for '$openCh' at offset $openPos",
                                    severity = DiagnosticSeverity.ERROR,
                                ),
                            )
                        }
                    }
                    i++
                }
                else -> i++
            }
        }

        while (openBrackets.isNotEmpty()) {
            val (openCh, openPos) = openBrackets.removeLast()
            diagnostics.add(
                EditorDiagnostic(
                    startOffset = openPos,
                    endOffset = openPos + 1,
                    message = "Unclosed '$openCh'",
                    severity = DiagnosticSeverity.ERROR,
                ),
            )
        }

        return diagnostics.sortedBy { it.startOffset }
    }

    override fun format(
        text: CharSequence,
        tabSize: Int,
        useSpaces: Boolean,
    ): String = beautify(
        text = text,
        options = SqlBeautifyOptions(tabSize = tabSize, useSpaces = useSpaces),
    )

    override fun beautify(
        text: CharSequence,
        options: SqlBeautifyOptions,
    ): String {
        val raw = text.toString()
        if (raw.isBlank()) return raw

        val indentUnit = if (options.useSpaces) " ".repeat(options.tabSize.coerceIn(1, 8)) else "\t"
        val tokens = tokenizeForFormatting(raw)
        if (tokens.isEmpty()) return raw

        val sb = StringBuilder()
        var indentLevel = 0
        var needSpace = false
        var prevToken: FormatToken? = null

        var i = 0
        while (i < tokens.size) {
            val tok = tokens[i]
            when (tok.type) {
                FormatTokenType.WORD -> {
                    val upper = tok.text.uppercase()
                    val twoWordClause = if (i + 1 < tokens.size && tokens[i + 1].type == FormatTokenType.WORD) {
                        "$upper ${tokens[i + 1].text.uppercase()}"
                    } else {
                        null
                    }
                    val formattedWord = applyKeywordCasing(tok.text, options.keywordCasing)

                    if (options.breakMajorClauses &&
                        twoWordClause != null &&
                        twoWordClause in MAJOR_TWO_WORD_CLAUSES
                    ) {
                        val casedFirst = applyKeywordCasing(tok.text, options.keywordCasing)
                        val casedSecond = applyKeywordCasing(tokens[i + 1].text, options.keywordCasing)
                        val casedTwoWord = "$casedFirst $casedSecond"
                        if (sb.isNotEmpty() && !endsWithNewline(sb)) {
                            sb.append('\n')
                            appendIndent(sb, indentUnit, indentLevel)
                        }
                        sb.append(casedTwoWord)
                        needSpace = true
                        prevToken = FormatToken(FormatTokenType.WORD, casedTwoWord)
                        i += 2
                        continue
                    }

                    if (options.breakMajorClauses &&
                        upper in MAJOR_CLAUSE_KEYWORDS &&
                        sb.isNotEmpty() &&
                        !endsWithNewline(sb)
                    ) {
                        sb.append('\n')
                        appendIndent(sb, indentUnit, indentLevel)
                        needSpace = false
                    } else if (needSpace && prevToken?.text != ".") {
                        sb.append(' ')
                    }

                    sb.append(formattedWord)
                    needSpace = true
                }
                FormatTokenType.STRING,
                FormatTokenType.NUMBER -> {
                    if (needSpace && prevToken?.text != ".") {
                        sb.append(' ')
                    }
                    sb.append(tok.text)
                    needSpace = true
                }
                FormatTokenType.LINE_COMMENT -> {
                    if (sb.isNotEmpty() && !endsWithNewline(sb)) {
                        sb.append(' ')
                    }
                    sb.append(tok.text.trimEnd())
                    sb.append('\n')
                    appendIndent(sb, indentUnit, indentLevel)
                    needSpace = false
                }
                FormatTokenType.BLOCK_COMMENT -> {
                    if (needSpace) sb.append(' ')
                    sb.append(tok.text)
                    needSpace = true
                }
                FormatTokenType.PUNCTUATION -> {
                    when (tok.text) {
                        "(" -> {
                            val isFunctionCall = prevToken?.type == FormatTokenType.WORD &&
                                prevToken.text.uppercase() in dialect.functions
                            if (needSpace && !isFunctionCall) sb.append(' ')
                            sb.append('(')
                            indentLevel++
                            needSpace = false
                        }
                        ")" -> {
                            indentLevel = (indentLevel - 1).coerceAtLeast(0)
                            if (endsWithNewline(sb)) {
                                trimTrailingIndent(sb)
                                appendIndent(sb, indentUnit, indentLevel)
                            }
                            sb.append(')')
                            needSpace = true
                        }
                        "," -> {
                            if (options.breakBeforeComma) {
                                sb.append('\n')
                                appendIndent(sb, indentUnit, indentLevel)
                                sb.append(", ")
                                needSpace = false
                            } else {
                                sb.append(',')
                                needSpace = true
                            }
                        }
                        ";" -> {
                            sb.append(';')
                            indentLevel = 0
                            if (i + 1 < tokens.size) {
                                sb.append("\n\n")
                            }
                            needSpace = false
                        }
                        "." -> {
                            sb.append('.')
                            needSpace = false
                        }
                        else -> {
                            if (needSpace) sb.append(' ')
                            sb.append(tok.text)
                            needSpace = true
                        }
                    }
                }
            }
            prevToken = tok
            i++
        }

        return sb.toString().trim()
    }

    override fun uglify(
        text: CharSequence,
        options: SqlUglifyOptions,
    ): String {
        val raw = text.toString()
        if (raw.isBlank()) return ""

        val tokens = tokenizeForFormatting(raw)
        if (tokens.isEmpty()) return ""

        val sb = StringBuilder(raw.length)
        var prevEmitted: FormatToken? = null
        var endedWithLineComment = false

        for (tok in tokens) {
            when (tok.type) {
                FormatTokenType.LINE_COMMENT -> {
                    if (!options.preserveComments) continue
                    if (sb.isNotEmpty() && !endedWithLineComment) {
                        sb.append(' ')
                    }
                    sb.append(tok.text.trimEnd())
                    sb.append('\n')
                    prevEmitted = tok
                    endedWithLineComment = true
                }
                FormatTokenType.BLOCK_COMMENT -> {
                    if (!options.preserveComments) continue
                    if (sb.isNotEmpty() && !endedWithLineComment && needsSeparatorBetween(prevEmitted, tok)) {
                        sb.append(' ')
                    }
                    sb.append(tok.text)
                    prevEmitted = tok
                    endedWithLineComment = false
                }
                else -> {
                    if (sb.isNotEmpty() && !endedWithLineComment && needsSeparatorBetween(prevEmitted, tok)) {
                        sb.append(' ')
                    }
                    sb.append(tok.text)
                    prevEmitted = tok
                    endedWithLineComment = false
                }
            }
        }
        return sb.toString().trim()
    }

    private fun applyKeywordCasing(word: String, casing: SqlKeywordCasing): String {
        val upper = word.uppercase()
        if (upper !in dialect.keywords && upper !in dialect.functions) {
            return word
        }
        return when (casing) {
            SqlKeywordCasing.UPPERCASE -> upper
            SqlKeywordCasing.LOWERCASE -> word.lowercase()
            SqlKeywordCasing.PRESERVE -> word
        }
    }

    private fun needsSeparatorBetween(prev: FormatToken?, next: FormatToken): Boolean {
        if (prev == null) return false
        if (prev.type == FormatTokenType.PUNCTUATION && next.type == FormatTokenType.PUNCTUATION) {
            return false
        }
        if (prev.type == FormatTokenType.PUNCTUATION || next.type == FormatTokenType.PUNCTUATION) {
            return false
        }
        return true
    }

    private fun findPreviousWord(text: CharSequence, offset: Int): String? {
        var i = offset - 1
        while (i >= 0 && text[i].isWhitespace()) i--
        if (i < 0) return null
        val end = i + 1
        while (i >= 0 && isIdentifierChar(text[i])) i--
        val start = i + 1
        return if (start < end) text.subSequence(start, end).toString() else null
    }

    private fun isIdentifierChar(ch: Char): Boolean = ch.isLetterOrDigit() || ch == '_' || ch == '$'

    private fun appendIndent(sb: StringBuilder, indentUnit: String, level: Int) {
        repeat(level) { sb.append(indentUnit) }
    }

    private fun endsWithNewline(sb: StringBuilder): Boolean {
        if (sb.isEmpty()) return false
        var idx = sb.length - 1
        while (idx >= 0 && (sb[idx] == ' ' || sb[idx] == '\t')) idx--
        return idx >= 0 && sb[idx] == '\n'
    }

    private fun trimTrailingIndent(sb: StringBuilder) {
        while (sb.isNotEmpty() && (sb.last() == ' ' || sb.last() == '\t')) {
            sb.setLength(sb.length - 1)
        }
    }

    private enum class FormatTokenType {
        WORD,
        STRING,
        NUMBER,
        LINE_COMMENT,
        BLOCK_COMMENT,
        PUNCTUATION,
    }

    private data class FormatToken(
        val type: FormatTokenType,
        val text: String,
    )

    private fun tokenizeForFormatting(input: String): List<FormatToken> {
        val tokens = ArrayList<FormatToken>()
        var i = 0
        val len = input.length
        while (i < len) {
            val ch = input[i]
            when {
                ch.isWhitespace() -> i++
                ch == '-' && i + 1 < len && input[i + 1] == '-' -> {
                    val start = i
                    i += 2
                    while (i < len && input[i] != '\n') i++
                    tokens.add(FormatToken(FormatTokenType.LINE_COMMENT, input.substring(start, i)))
                }
                ch == '/' && i + 1 < len && input[i + 1] == '*' -> {
                    val start = i
                    i += 2
                    while (i + 1 < len && !(input[i] == '*' && input[i + 1] == '/')) i++
                    i = if (i + 1 < len) i + 2 else len
                    tokens.add(FormatToken(FormatTokenType.BLOCK_COMMENT, input.substring(start, i)))
                }
                ch == '\'' || ch == '"' || ch == '`' -> {
                    val start = i
                    val quote = ch
                    i++
                    while (i < len) {
                        if (input[i] == quote) {
                            if (i + 1 < len && input[i + 1] == quote) {
                                i += 2
                            } else {
                                i++
                                break
                            }
                        } else {
                            i++
                        }
                    }
                    tokens.add(FormatToken(FormatTokenType.STRING, input.substring(start, i)))
                }
                dialect.supportsBracketIdentifiers && ch == '[' -> {
                    val start = i
                    i++
                    while (i < len) {
                        if (input[i] == ']') {
                            if (i + 1 < len && input[i + 1] == ']') {
                                i += 2
                            } else {
                                i++
                                break
                            }
                        } else {
                            i++
                        }
                    }
                    tokens.add(FormatToken(FormatTokenType.STRING, input.substring(start, i)))
                }
                ch.isDigit() -> {
                    val start = i
                    while (i < len && (input[i].isDigit() || input[i] == '.')) i++
                    tokens.add(FormatToken(FormatTokenType.NUMBER, input.substring(start, i)))
                }
                ch.isLetter() || ch == '_' -> {
                    val start = i
                    while (i < len && isIdentifierChar(input[i])) i++
                    tokens.add(FormatToken(FormatTokenType.WORD, input.substring(start, i)))
                }
                i + 1 < len && input.substring(i, i + 2) in TWO_CHAR_OPERATORS -> {
                    tokens.add(FormatToken(FormatTokenType.PUNCTUATION, input.substring(i, i + 2)))
                    i += 2
                }
                else -> {
                    tokens.add(FormatToken(FormatTokenType.PUNCTUATION, ch.toString()))
                    i++
                }
            }
        }
        return tokens
    }

    private companion object {
        val OBJECT_PRECEDING_TOKENS = setOf("FROM", "JOIN", "INTO", "UPDATE", "TABLE", "VIEW", "DESCRIBE")
        val COLUMN_PRECEDING_TOKENS = setOf("SELECT", "WHERE", "ON", "SET", "AND", "OR", "BY", "HAVING")
        val MAJOR_CLAUSE_KEYWORDS = setOf(
            "SELECT", "FROM", "WHERE", "HAVING", "LIMIT", "OFFSET",
            "UNION", "EXCEPT", "INTERSECT", "VALUES", "SET", "RETURNING",
        )
        val MAJOR_TWO_WORD_CLAUSES = setOf(
            "ORDER BY", "GROUP BY", "LEFT JOIN", "INNER JOIN", "RIGHT JOIN",
            "CROSS JOIN", "INSERT INTO", "DELETE FROM", "ON CONFLICT",
        )
        val TWO_CHAR_OPERATORS = setOf("!=", "<>", "<=", ">=", "||")
    }
}
