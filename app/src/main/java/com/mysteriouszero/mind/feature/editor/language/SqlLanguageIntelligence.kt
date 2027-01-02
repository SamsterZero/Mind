package com.mysteriouszero.mind.feature.editor.language

import com.mysteriouszero.mind.editor.core.BracketMatch
import com.mysteriouszero.mind.editor.core.BracketMatcher
import com.mysteriouszero.mind.editor.core.EditorBufferOps
import com.mysteriouszero.mind.editor.language.api.CompletionContext
import com.mysteriouszero.mind.editor.language.api.CompletionItem
import com.mysteriouszero.mind.editor.language.api.CompletionKind
import com.mysteriouszero.mind.editor.language.api.DiagnosticSeverity
import com.mysteriouszero.mind.editor.language.api.EditorDiagnostic
import com.mysteriouszero.mind.editor.language.api.LanguageIntelligenceProvider
import com.mysteriouszero.mind.editor.language.api.LanguageProvider
import com.mysteriouszero.mind.editor.language.api.LineLexer
import com.mysteriouszero.mind.editor.language.api.SchemaCompletionSource

enum class SqlKeywordCasing {
    UPPERCASE,
    LOWERCASE,
    PRESERVE,
}

data class SqlBeautifyOptions(
    val tabSize: Int = 4,
    val useSpaces: Boolean = true,
    val keywordCasing: SqlKeywordCasing = SqlKeywordCasing.UPPERCASE,
    val breakMajorClauses: Boolean = true,
    val breakBeforeComma: Boolean = false,
)

data class SqlUglifyOptions(
    val preserveComments: Boolean = false,
)

class SqlLanguageProvider(
    profile: SqlDialectProfile = SqlDialectProfile.SQLITE,
) : LanguageProvider {
    private val sqlIntelligence = SqlLanguageIntelligence(profile)
    override val languageId: String = sqlIntelligence.languageId
    override val lexer: LineLexer = SqlLexer.forDialect(profile)
    override val intelligence: LanguageIntelligenceProvider = sqlIntelligence
}

data class SqlDialectProfile(
    val id: String,
    val keywords: Set<String>,
    val functions: Set<String>,
    val types: Set<String> = emptySet(),
    val supportsBracketIdentifiers: Boolean = true,
    val allowBackslashEscapes: Boolean = false,
    val supportsBacktickIdentifiers: Boolean = true,
    val supportsHashLineComments: Boolean = false,
    val supportsDollarQuotedStrings: Boolean = false,
    val requiresWhitespaceAfterDashComment: Boolean = false,
) {
    companion object {
        val SQLITE = SqlDialectProfile(
            id = "sqlite",
            keywords = setOf(
                "ABORT", "ACTION", "ADD", "AFTER", "ALL", "ALTER", "ALWAYS", "ANALYZE",
                "AND", "AS", "ASC", "ATTACH", "AUTOINCREMENT", "BEFORE", "BEGIN",
                "BETWEEN", "BY", "CASCADE", "CASE", "CAST", "CHECK", "COLLATE",
                "COLUMN", "COMMIT", "CONFLICT", "CONSTRAINT", "CREATE", "CROSS",
                "CURRENT", "CURRENT_DATE", "CURRENT_TIME", "CURRENT_TIMESTAMP",
                "DATABASE", "DEFAULT", "DEFERRABLE", "DEFERRED", "DELETE", "DESC",
                "DETACH", "DISTINCT", "DO", "DROP", "EACH", "ELSE", "END", "ESCAPE",
                "EXCEPT", "EXCLUDE", "EXCLUSIVE", "EXISTS", "EXPLAIN", "FAIL", "FALSE",
                "FILTER", "FIRST", "FOLLOWING", "FOR", "FOREIGN", "FROM", "FULL",
                "GENERATED", "GLOB", "GROUP", "GROUPS", "HAVING", "IF", "IGNORE",
                "IMMEDIATE", "IN", "INDEX", "INDEXED", "INITIALLY", "INNER", "INSERT",
                "INSTEAD", "INTERSECT", "INTO", "IS", "ISNULL", "JOIN", "KEY", "LAST",
                "LEFT", "LIKE", "LIMIT", "MATCH", "MATERIALIZED", "NATURAL", "NO",
                "NOT", "NOTHING", "NOTNULL", "NULL", "NULLS", "OF", "OFFSET", "ON",
                "OR", "ORDER", "OTHERS", "OUTER", "OVER", "PARTITION", "PLAN",
                "PRAGMA", "PRECEDING", "PRIMARY", "QUERY", "RAISE", "RANGE",
                "RECURSIVE", "REFERENCES", "REGEXP", "REINDEX", "RELEASE", "RENAME",
                "REPLACE", "RESTRICT", "RETURNING", "RIGHT", "ROLLBACK", "ROW", "ROWS",
                "SAVEPOINT", "SELECT", "SET", "STRICT", "TABLE", "TEMP", "TEMPORARY",
                "THEN", "TIES", "TO", "TRANSACTION", "TRIGGER", "TRUE", "UNBOUNDED",
                "UNION", "UNIQUE", "UPDATE", "USING", "VACUUM", "VALUES", "VIEW",
                "VIRTUAL", "WHEN", "WHERE", "WINDOW", "WITH", "WITHOUT",
            ),
            functions = setOf(
                "ABS", "AVG", "CHANGES", "CHAR", "COALESCE", "COUNT", "DATE",
                "DATETIME", "FORMAT", "GLOB", "GROUP_CONCAT", "HEX", "IFNULL", "IIF",
                "INSTR", "JSON", "JSON_ARRAY", "JSON_EXTRACT", "JSON_OBJECT",
                "JSON_TYPE", "JULIANDAY", "LAG", "LAST_INSERT_ROWID", "LEAD",
                "LENGTH", "LIKELIHOOD", "LIKELY", "LOWER", "LTRIM", "MAX", "MIN",
                "NULLIF", "PRINTF", "QUOTE", "RANDOM", "RANDOMBLOB", "REPLACE",
                "ROUND", "ROW_NUMBER", "RTRIM", "SIGN", "SQLITE_VERSION", "STRFTIME",
                "SUBSTR", "SUBSTRING", "SUM", "TIME", "TOTAL", "TOTAL_CHANGES", "TRIM",
                "TYPEOF", "UNICODE", "UNHEX", "UNIXEPOCH", "UNLIKELY", "UPPER",
                "ZEROBLOB",
            ),
            types = setOf(
                "ANY", "BIGINT", "BLOB", "BOOLEAN", "CHAR", "CHARACTER", "CLOB",
                "DATE", "DATETIME", "DECIMAL", "DOUBLE", "FLOAT", "INT", "INT2",
                "INT8", "INTEGER", "MEDIUMINT", "NCHAR", "NUMERIC", "NVARCHAR",
                "REAL", "SMALLINT", "TEXT", "TINYINT", "VARCHAR",
            ),
        )

        val POSTGRESQL = SqlDialectProfile(
            id = "postgres",
            supportsBracketIdentifiers = false,
            supportsBacktickIdentifiers = false,
            supportsDollarQuotedStrings = true,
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
                "PRIMARY", "KEY", "SERIAL", "BIGSERIAL", "SMALLSERIAL", "GENERATED",
                "ALWAYS", "IDENTITY", "UNIQUE", "CHECK", "DEFAULT", "FOREIGN",
                "REFERENCES", "CASCADE", "RESTRICT", "CONFLICT", "DO", "NOTHING",
                "RETURNING", "WITH", "RECURSIVE", "CASE", "WHEN", "THEN", "ELSE",
                "END", "CAST", "LIKE", "ILIKE", "SIMILAR", "BETWEEN", "BEGIN",
                "COMMIT", "ROLLBACK", "TRANSACTION", "EXPLAIN", "ANALYZE",
                "VACUUM", "TRUNCATE", "GRANT", "REVOKE", "COMMENT", "TRUE", "FALSE",
                "FILTER", "OVER", "PARTITION", "WINDOW",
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
            types = setOf(
                "BIGINT", "BIGSERIAL", "BIT", "BOOL", "BOOLEAN", "BOX", "BYTEA",
                "CHAR", "CHARACTER", "CIDR", "CIRCLE", "DATE", "DECIMAL", "DOUBLE",
                "FLOAT4", "FLOAT8", "INET", "INT", "INT2", "INT4", "INT8", "INTEGER",
                "INTERVAL", "JSON", "JSONB", "LINE", "LSEG", "MACADDR", "MONEY",
                "NUMERIC", "PATH", "POINT", "POLYGON", "REAL", "SERIAL", "SERIAL2",
                "SERIAL4", "SERIAL8", "SMALLINT", "SMALLSERIAL", "TEXT", "TIME",
                "TIMESTAMP", "TIMESTAMPTZ", "TIMETZ", "TSQUERY", "TSVECTOR", "UUID",
                "VARBIT", "VARCHAR", "XML",
            ),
        )

        val MYSQL = SqlDialectProfile(
            id = "mysql",
            supportsBracketIdentifiers = false,
            allowBackslashEscapes = true,
            supportsHashLineComments = true,
            requiresWhitespaceAfterDashComment = true,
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
                "RESTRICT", "DUPLICATE", "WITH", "RECURSIVE", "CASE", "WHEN",
                "THEN", "ELSE", "END", "CAST", "CONVERT", "LIKE", "REGEXP",
                "BETWEEN", "BEGIN", "COMMIT", "ROLLBACK", "START", "TRANSACTION",
                "EXPLAIN", "ANALYZE", "OPTIMIZE", "SHOW", "DESCRIBE", "USE",
                "TRUNCATE", "ENGINE", "CHARSET", "COLLATE", "TRUE", "FALSE",
                "OVER", "PARTITION", "WINDOW",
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
            types = setOf(
                "BIGINT", "BINARY", "BIT", "BLOB", "BOOL", "BOOLEAN", "CHAR", "DATE",
                "DATETIME", "DECIMAL", "DOUBLE", "ENUM", "FLOAT", "GEOMETRY", "INT",
                "INTEGER", "JSON", "LONGBLOB", "LONGTEXT", "MEDIUMBLOB", "MEDIUMINT",
                "MEDIUMTEXT", "NUMERIC", "REAL", "SET", "SMALLINT", "TEXT", "TIME",
                "TIMESTAMP", "TINYBLOB", "TINYINT", "TINYTEXT", "UNSIGNED",
                "VARBINARY", "VARCHAR", "YEAR",
            ),
        )

        val MARIADB = MYSQL.copy(
            id = "mariadb",
            keywords = MYSQL.keywords + setOf("RETURNING", "SEQUENCE", "NEXT", "PREVIOUS"),
            types = MYSQL.types + setOf("INET4", "INET6", "UUID"),
        )

        val CLICKHOUSE = SqlDialectProfile(
            id = "clickhouse",
            supportsBracketIdentifiers = false,
            allowBackslashEscapes = true,
            supportsHashLineComments = true,
            keywords = setOf(
                "SELECT", "FROM", "WHERE", "PREWHERE", "AND", "OR", "NOT", "IN",
                "GLOBAL", "IS", "NULL", "AS", "DISTINCT", "ORDER", "BY", "ASC",
                "DESC", "GROUP", "HAVING", "WITH", "TOTALS", "LIMIT", "OFFSET",
                "BY", "JOIN", "INNER", "LEFT", "RIGHT", "FULL", "CROSS", "ANY",
                "ALL", "ARRAY", "ON", "USING", "UNION", "EXCEPT", "INTERSECT",
                "INSERT", "INTO", "VALUES", "FORMAT", "ALTER", "TABLE", "VIEW",
                "MATERIALIZED", "DATABASE", "CREATE", "DROP", "TRUNCATE", "RENAME",
                "ATTACH", "DETACH", "EXISTS", "IF", "ENGINE", "PARTITION", "PRIMARY",
                "KEY", "SAMPLE", "FINAL", "SETTINGS", "TTL", "CODEC", "SYSTEM",
                "OPTIMIZE", "DEDUPLICATE", "SHOW", "DESCRIBE", "EXPLAIN", "USE",
                "KILL", "QUERY", "SYNC", "CASE", "WHEN", "THEN", "ELSE", "END",
                "CAST", "LIKE", "ILIKE", "BETWEEN", "TRUE", "FALSE", "OVER",
                "WINDOW",
            ),
            functions = setOf(
                "COUNT", "COUNTIF", "SUM", "SUMIF", "AVG", "MIN", "MAX", "UNIQ",
                "UNIQEXACT", "UNIQHLL12", "ARGMAX", "ARGMIN", "GROUPARRAY",
                "GROUPUNIQARRAY", "ANY", "ANYLAST", "COALESCE", "IFNULL", "NULLIF",
                "IF", "MULTI_IF", "LENGTH", "LOWER", "UPPER", "TRIM", "SUBSTRING",
                "CONCAT", "REPLACEONE", "REPLACEALL", "SPLITBYCHAR", "ARRAYJOIN",
                "NOW", "TODAY", "YESTERDAY", "TOSTARTOFHOUR",
                "TOSTARTOFDAY", "TOSTARTOFMINUTE", "TODATE", "TODATETIME",
                "TOSTRING", "TOINT64", "TOFLOAT64", "JSONEXTRACTSTRING",
                "JSONEXTRACTINT", "VERSION",
            ),
            types = setOf(
                "INT8", "INT16", "INT32", "INT64", "INT128", "INT256",
                "UINT8", "UINT16", "UINT32", "UINT64", "UINT128", "UINT256",
                "FLOAT32", "FLOAT64", "DECIMAL", "BOOLEAN", "BOOL", "STRING",
                "FIXEDSTRING", "DATE", "DATE32", "DATETIME", "DATETIME64",
                "UUID", "ENUM8", "ENUM16", "ARRAY", "MAP", "TUPLE", "NULLABLE",
                "LOWCARDINALITY", "JSON", "IPV4", "IPV6",
            ),
        )

        fun forEngine(engineId: String): SqlDialectProfile = when (engineId.lowercase()) {
            "postgres", "postgresql" -> POSTGRESQL
            "mysql" -> MYSQL
            "mariadb" -> MARIADB
            "clickhouse" -> CLICKHOUSE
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

    fun beautify(
        text: CharSequence,
        options: SqlBeautifyOptions = SqlBeautifyOptions(),
    ): String {
        val raw = text.toString()
        if (raw.isBlank()) return raw

        val indentUnit = if (options.useSpaces) " ".repeat(options.tabSize.coerceIn(1, 8)) else "\t"
        val tokens = tokenizeForFormatting(raw)
        if (tokens.isEmpty()) return raw

        val sb = StringBuilder()
        var indentLevel = 0
        var parenDepth = 0
        val selectColumnDepths = HashSet<Int>()
        val awaitingFirstSelectExpr = HashSet<Int>()
        val setClauseDepths = HashSet<Int>()
        val conditionDepths = HashSet<Int>()
        val expandedParenDepths = HashSet<Int>()
        val caseParenDepths = ArrayList<Int>()
        var inCreateDdl = false
        var inWithClause = false
        var inValuesClause = false
        var afterJoin = false
        var awaitingBetweenAnd = false
        var needSpace = false
        var prevToken: FormatToken? = null
        var prevPrevWordUpper: String? = null
        var prevWordUpper: String? = null

        fun currentIndentLevel(): Int =
            indentLevel +
                (if (parenDepth in selectColumnDepths) 1 else 0) +
                (if (parenDepth in setClauseDepths) 1 else 0)

        fun emitNewline(extraIndent: Int = 0) {
            if (sb.isNotEmpty() && !endsWithNewline(sb)) {
                sb.append('\n')
                appendIndent(sb, indentUnit, (currentIndentLevel() + extraIndent).coerceAtLeast(0))
                needSpace = false
            }
        }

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
                    val threeWordClause = if (
                        i + 2 < tokens.size &&
                        tokens[i + 1].type == FormatTokenType.WORD &&
                        tokens[i + 2].type == FormatTokenType.WORD
                    ) {
                        "$upper ${tokens[i + 1].text.uppercase()} ${tokens[i + 2].text.uppercase()}"
                    } else {
                        null
                    }
                    val formattedWord = applyKeywordCasing(tok.text, options.keywordCasing)

                    val isDistinctFrom = upper == "FROM" &&
                        prevWordUpper == "DISTINCT" &&
                        (prevPrevWordUpper == "IS" || prevPrevWordUpper == "NOT")

                    if (upper in SELECT_TERMINATING_KEYWORDS && !isDistinctFrom) {
                        selectColumnDepths.remove(parenDepth)
                        awaitingFirstSelectExpr.remove(parenDepth)
                    } else if (twoWordClause != null && twoWordClause in SELECT_TERMINATING_TWO_WORD) {
                        selectColumnDepths.remove(parenDepth)
                        awaitingFirstSelectExpr.remove(parenDepth)
                    }

                    if (upper in SET_TERMINATING_KEYWORDS && !isDistinctFrom) {
                        setClauseDepths.remove(parenDepth)
                    } else if (twoWordClause != null && twoWordClause in SELECT_TERMINATING_TWO_WORD) {
                        setClauseDepths.remove(parenDepth)
                    }

                    if (upper in CONDITION_TERMINATING_KEYWORDS && !isDistinctFrom) {
                        conditionDepths.remove(parenDepth)
                    } else if (twoWordClause != null && twoWordClause in CONDITION_TERMINATING_TWO_WORD) {
                        conditionDepths.remove(parenDepth)
                    }

                    if (parenDepth == 0 && (upper == "SELECT" || upper == "INSERT" || upper == "UPDATE" || upper == "DELETE")) {
                        inWithClause = false
                    }

                    if (options.breakMajorClauses &&
                        threeWordClause != null &&
                        threeWordClause in MAJOR_THREE_WORD_CLAUSES
                    ) {
                        val cased1 = applyKeywordCasing(tok.text, options.keywordCasing)
                        val cased2 = applyKeywordCasing(tokens[i + 1].text, options.keywordCasing)
                        val cased3 = applyKeywordCasing(tokens[i + 2].text, options.keywordCasing)
                        val casedThree = "$cased1 $cased2 $cased3"
                        emitNewline()
                        if (needSpace && prevToken?.text != ".") sb.append(' ')
                        sb.append(casedThree)
                        needSpace = true
                        afterJoin = threeWordClause.endsWith("JOIN")
                        prevToken = FormatToken(FormatTokenType.WORD, casedThree)
                        prevPrevWordUpper = tokens[i + 1].text.uppercase()
                        prevWordUpper = tokens[i + 2].text.uppercase()
                        i += 3
                        continue
                    }

                    if (options.breakMajorClauses &&
                        twoWordClause != null &&
                        twoWordClause in MAJOR_TWO_WORD_CLAUSES
                    ) {
                        val casedFirst = applyKeywordCasing(tok.text, options.keywordCasing)
                        val casedSecond = applyKeywordCasing(tokens[i + 1].text, options.keywordCasing)
                        val casedTwoWord = "$casedFirst $casedSecond"
                        emitNewline()
                        if (needSpace && prevToken?.text != ".") sb.append(' ')
                        sb.append(casedTwoWord)
                        needSpace = true
                        afterJoin = twoWordClause.endsWith("JOIN")
                        if (twoWordClause == "WITH RECURSIVE") inWithClause = true
                        prevToken = FormatToken(FormatTokenType.WORD, casedTwoWord)
                        prevPrevWordUpper = upper
                        prevWordUpper = tokens[i + 1].text.uppercase()
                        i += 2
                        continue
                    }

                    if (parenDepth in awaitingFirstSelectExpr &&
                        upper != "DISTINCT" &&
                        upper != "ALL" &&
                        upper != "TOP"
                    ) {
                        awaitingFirstSelectExpr.remove(parenDepth)
                        if (options.breakMajorClauses && sb.isNotEmpty() && !endsWithNewline(sb)) {
                            emitNewline()
                        } else if (needSpace && prevToken?.text != ".") {
                            sb.append(' ')
                        }
                    } else if (options.breakMajorClauses && upper == "CASE") {
                        if (needSpace && prevToken?.text != ".") sb.append(' ')
                    } else if (options.breakMajorClauses &&
                        (upper == "WHEN" || upper == "ELSE") &&
                        caseParenDepths.lastOrNull() == parenDepth
                    ) {
                        emitNewline()
                    } else if (upper == "END" &&
                        caseParenDepths.lastOrNull() == parenDepth
                    ) {
                        caseParenDepths.removeAt(caseParenDepths.lastIndex)
                        indentLevel = (indentLevel - 1).coerceAtLeast(0)
                        if (options.breakMajorClauses) {
                            emitNewline()
                        } else if (needSpace && prevToken?.text != ".") {
                            sb.append(' ')
                        }
                    } else if (options.breakMajorClauses &&
                        upper == "ON" &&
                        afterJoin
                    ) {
                        afterJoin = false
                        emitNewline(extraIndent = 1)
                        conditionDepths.add(parenDepth)
                    } else if (options.breakMajorClauses &&
                        (upper == "AND" || upper == "OR") &&
                        parenDepth in conditionDepths
                    ) {
                        if (upper == "AND" && awaitingBetweenAnd) {
                            awaitingBetweenAnd = false
                            if (needSpace && prevToken?.text != ".") sb.append(' ')
                        } else {
                            emitNewline(extraIndent = 1)
                        }
                    } else if (options.breakMajorClauses &&
                        upper in MAJOR_CLAUSE_KEYWORDS &&
                        !isDistinctFrom &&
                        sb.isNotEmpty() &&
                        !endsWithNewline(sb)
                    ) {
                        emitNewline()
                    } else if (needSpace && prevToken?.text != ".") {
                        sb.append(' ')
                    }

                    sb.append(formattedWord)
                    needSpace = true

                    when (upper) {
                        "SELECT" -> {
                            selectColumnDepths.add(parenDepth)
                            awaitingFirstSelectExpr.add(parenDepth)
                            inValuesClause = false
                        }
                        "SET" -> setClauseDepths.add(parenDepth)
                        "WHERE", "HAVING" -> {
                            conditionDepths.add(parenDepth)
                            inValuesClause = false
                        }
                        "ON" -> if (afterJoin) {
                            afterJoin = false
                            conditionDepths.add(parenDepth)
                        }
                        "JOIN" -> afterJoin = true
                        "BETWEEN" -> awaitingBetweenAnd = true
                        "CASE" -> {
                            caseParenDepths.add(parenDepth)
                            indentLevel++
                        }
                        "CREATE" -> if (parenDepth == 0) inCreateDdl = true
                        "WITH" -> if (parenDepth == 0) inWithClause = true
                        "VALUES" -> inValuesClause = true
                    }
                    prevPrevWordUpper = prevWordUpper
                    prevWordUpper = upper
                }
                FormatTokenType.STRING,
                FormatTokenType.NUMBER -> {
                    if (parenDepth in awaitingFirstSelectExpr) {
                        awaitingFirstSelectExpr.remove(parenDepth)
                        if (options.breakMajorClauses && sb.isNotEmpty() && !endsWithNewline(sb)) {
                            emitNewline()
                        } else if (needSpace && prevToken?.text != ".") {
                            sb.append(' ')
                        }
                    } else if (needSpace && prevToken?.text != ".") {
                        sb.append(' ')
                    }
                    sb.append(tok.text)
                    needSpace = true
                    prevPrevWordUpper = prevWordUpper
                    prevWordUpper = null
                }
                FormatTokenType.LINE_COMMENT -> {
                    if (sb.isNotEmpty() && !endsWithNewline(sb)) {
                        sb.append(' ')
                    }
                    sb.append(tok.text.trimEnd())
                    sb.append('\n')
                    appendIndent(sb, indentUnit, currentIndentLevel())
                    needSpace = false
                }
                FormatTokenType.BLOCK_COMMENT -> {
                    if (needSpace) sb.append(' ')
                    sb.append(tok.text)
                    needSpace = true
                }
                FormatTokenType.PUNCTUATION -> {
                    if (parenDepth in awaitingFirstSelectExpr && tok.text != "(") {
                        awaitingFirstSelectExpr.remove(parenDepth)
                        if (options.breakMajorClauses && sb.isNotEmpty() && !endsWithNewline(sb)) {
                            emitNewline()
                        }
                    }
                    when (tok.text) {
                        "(" -> {
                            val prevUpper = prevToken?.text?.uppercase()
                            val isFunctionCall = prevToken?.type == FormatTokenType.WORD &&
                                prevUpper != "VALUES" &&
                                (prevUpper in dialect.functions || prevUpper in TYPE_WITH_PAREN_KEYWORDS)
                            val blockInfo = analyzeParenBlock(tokens, i)
                            val shouldExpand = options.breakMajorClauses && (
                                blockInfo.containsQueryKeyword ||
                                    (inCreateDdl && parenDepth == 0 && blockInfo.topLevelCommaCount >= 1)
                                )
                            if (parenDepth in awaitingFirstSelectExpr) {
                                awaitingFirstSelectExpr.remove(parenDepth)
                                if (options.breakMajorClauses && sb.isNotEmpty() && !endsWithNewline(sb)) {
                                    emitNewline()
                                }
                            }
                            if (needSpace && !isFunctionCall) sb.append(' ')
                            sb.append('(')
                            indentLevel++
                            parenDepth++
                            if (shouldExpand) {
                                expandedParenDepths.add(parenDepth)
                                sb.append('\n')
                                appendIndent(sb, indentUnit, currentIndentLevel())
                                needSpace = false
                            } else {
                                needSpace = false
                            }
                        }
                        ")" -> {
                            val wasExpanded = expandedParenDepths.remove(parenDepth)
                            selectColumnDepths.remove(parenDepth)
                            awaitingFirstSelectExpr.remove(parenDepth)
                            setClauseDepths.remove(parenDepth)
                            conditionDepths.remove(parenDepth)
                            parenDepth = (parenDepth - 1).coerceAtLeast(0)
                            indentLevel = (indentLevel - 1).coerceAtLeast(0)
                            if (wasExpanded && sb.isNotEmpty() && !endsWithNewline(sb)) {
                                sb.append('\n')
                                appendIndent(sb, indentUnit, currentIndentLevel())
                            } else if (endsWithNewline(sb)) {
                                trimTrailingIndent(sb)
                                appendIndent(sb, indentUnit, currentIndentLevel())
                            }
                            sb.append(')')
                            needSpace = true
                        }
                        "," -> {
                            val inSelectCols = parenDepth in selectColumnDepths
                            val inSetCols = parenDepth in setClauseDepths
                            val inExpandedBlock = parenDepth in expandedParenDepths
                            val inWithCtes = parenDepth == 0 && inWithClause
                            val inMultiValuesRows = parenDepth == 0 && inValuesClause && prevToken?.text == ")"
                            val shouldBreak = when {
                                inSelectCols && options.breakMajorClauses -> true
                                inSelectCols && options.breakBeforeComma -> true
                                options.breakMajorClauses && (inSetCols || inExpandedBlock || inWithCtes || inMultiValuesRows) -> true
                                else -> false
                            }
                            if (shouldBreak) {
                                if (options.breakBeforeComma) {
                                    sb.append('\n')
                                    appendIndent(sb, indentUnit, currentIndentLevel())
                                    sb.append(", ")
                                } else {
                                    sb.append(",\n")
                                    appendIndent(sb, indentUnit, currentIndentLevel())
                                }
                                needSpace = false
                            } else {
                                sb.append(',')
                                needSpace = true
                            }
                        }
                        ";" -> {
                            sb.append(';')
                            selectColumnDepths.clear()
                            awaitingFirstSelectExpr.clear()
                            setClauseDepths.clear()
                            conditionDepths.clear()
                            expandedParenDepths.clear()
                            caseParenDepths.clear()
                            inCreateDdl = false
                            inWithClause = false
                            inValuesClause = false
                            afterJoin = false
                            awaitingBetweenAnd = false
                            indentLevel = 0
                            parenDepth = 0
                            if (i + 1 < tokens.size) {
                                sb.append("\n\n")
                            }
                            needSpace = false
                        }
                        "." -> {
                            sb.append('.')
                            needSpace = false
                        }
                        "::" -> {
                            sb.append("::")
                            needSpace = false
                        }
                        else -> {
                            if (needSpace && prevToken?.text != "::") sb.append(' ')
                            sb.append(tok.text)
                            needSpace = true
                        }
                    }
                    prevPrevWordUpper = prevWordUpper
                    prevWordUpper = null
                }
            }
            prevToken = tok
            i++
        }

        return sb.toString().trim()
    }

    fun uglify(
        text: CharSequence,
        options: SqlUglifyOptions = SqlUglifyOptions(),
    ): String = compactTokens(
        raw = text.toString(),
        options = options,
        preserveStatementLines = true,
    )

    fun minify(
        text: CharSequence,
        options: SqlUglifyOptions = SqlUglifyOptions(),
    ): String = compactTokens(
        raw = text.toString(),
        options = options,
        preserveStatementLines = false,
    )

    private fun compactTokens(
        raw: String,
        options: SqlUglifyOptions,
        preserveStatementLines: Boolean,
    ): String {
        if (raw.isBlank()) return ""

        val isMysqlFamily = dialect.id == "mysql" || dialect.id == "mariadb"
        if (isMysqlFamily) {
            compactMysqlDelimiterScript(raw, options, preserveStatementLines)?.let { return it }
        }

        return compactTokensSingle(raw, options, preserveStatementLines)
    }

    private fun executableCommentPrefixLength(text: String, start: Int = 0): Int = when {
        dialect.id == "mariadb" && text.startsWith("/*M!", start) -> 4
        (dialect.id == "mysql" || dialect.id == "mariadb") && text.startsWith("/*!", start) -> 3
        else -> 0
    }

    private fun compactTokensSingle(
        raw: String,
        options: SqlUglifyOptions,
        preserveStatementLines: Boolean,
    ): String {
        if (raw.isBlank()) return ""

        val tokens = tokenizeForFormatting(raw)
        if (tokens.isEmpty()) return ""

        val sb = StringBuilder(raw.length)
        var prevEmitted: FormatToken? = null

        for (index in tokens.indices) {
            val tok = tokens[index]
            when (tok.type) {
                FormatTokenType.LINE_COMMENT -> {
                    if (!options.preserveComments) continue
                    val rawBody = when {
                        tok.text.startsWith("--") -> tok.text.substring(2)
                        tok.text.startsWith("#") -> tok.text.substring(1)
                        else -> tok.text
                    }.trim()
                    val safeBody = rawBody
                        .replace("/*", "/ *")
                        .replace("*/", "* /")
                    val blockText = if (safeBody.isEmpty()) "/**/" else "/* $safeBody */"
                    val blockToken = FormatToken(FormatTokenType.BLOCK_COMMENT, blockText, tok.precededByNewline)
                    if (sb.isNotEmpty() && !sb.endsWith('\n') && needsSeparatorBetween(prevEmitted, blockToken)) {
                        sb.append(' ')
                    }
                    sb.append(blockText)
                    prevEmitted = blockToken
                }
                FormatTokenType.BLOCK_COMMENT -> {
                    val isMysqlExecutable = executableCommentPrefixLength(tok.text) != 0
                    if (!options.preserveComments && !isMysqlExecutable) continue
                    if (sb.isNotEmpty() && !sb.endsWith('\n') && needsSeparatorBetween(prevEmitted, tok)) {
                        sb.append(' ')
                    }
                    sb.append(tok.text)
                    prevEmitted = tok
                }
                else -> {
                    if (sb.isNotEmpty() && !sb.endsWith('\n')) {
                        val needsStringConcatNewline = prevEmitted?.type == FormatTokenType.STRING &&
                            tok.type == FormatTokenType.STRING &&
                            tok.precededByNewline &&
                            isStringLiteralToken(prevEmitted.text) &&
                            isStringLiteralToken(tok.text)
                        if (needsStringConcatNewline) {
                            sb.append('\n')
                        } else if (needsSeparatorBetween(prevEmitted, tok)) {
                            sb.append(' ')
                        }
                    }
                    sb.append(tok.text)
                    prevEmitted = tok
                    if (preserveStatementLines && tok.type == FormatTokenType.PUNCTUATION && tok.text == ";") {
                        val hasMoreEmitable = hasRemainingTokens(
                            tokens = tokens,
                            startIndex = index + 1,
                            preserveComments = options.preserveComments,
                        )
                        if (hasMoreEmitable) {
                            sb.append('\n')
                            prevEmitted = null
                        }
                    }
                }
            }
        }
        return sb.toString().trim()
    }

    private fun compactMysqlDelimiterScript(
        raw: String,
        options: SqlUglifyOptions,
        preserveStatementLines: Boolean,
    ): String? {
        val delimiterRegex = Regex("""^[ \t]*DELIMITER[ \t]+(\S+)[ \t]*(?:--.*|#.*)?$""", RegexOption.IGNORE_CASE)
        val lines = raw.split('\n')
        var hasDelimiterDirective = false
        var activeDelimiter = ";"
        val outSegments = ArrayList<String>()
        val sqlBuffer = StringBuilder()

        var inSingle = false
        var inDouble = false
        var inBacktick = false
        var inBlockComment = false

        fun flushSqlChunk(delimiter: String) {
            val chunk = sqlBuffer.toString()
            sqlBuffer.setLength(0)
            if (chunk.isBlank()) return
            if (delimiter == ";") {
                val compacted = compactTokensSingle(chunk, options, preserveStatementLines)
                if (compacted.isNotEmpty()) outSegments.add(compacted)
                return
            }
            val stmts = splitByCustomDelimiter(chunk, delimiter)
            val compactedStmts = ArrayList<String>(stmts.size)
            for ((body, terminated) in stmts) {
                val compactedBody = compactTokensSingle(body, options, preserveStatementLines = false)
                if (compactedBody.isEmpty() && !terminated) continue
                if (!terminated) {
                    if (compactedBody.isNotEmpty()) compactedStmts.add(compactedBody)
                } else if (compactedBody.isEmpty()) {
                    compactedStmts.add(delimiter)
                } else {
                    val lastCh = compactedBody.last()
                    val firstDelim = delimiter.first()
                    val needsSpace = ((lastCh.isLetterOrDigit() || lastCh == '_') && (firstDelim.isLetterOrDigit() || firstDelim == '_')) ||
                        (lastCh == '*' && firstDelim == '/') ||
                        (lastCh == '/' && firstDelim == '*') ||
                        (lastCh == '-' && firstDelim == '-') ||
                        (compactedBody + delimiter).indexOf(
                            delimiter,
                            startIndex = (compactedBody.length - delimiter.length + 1).coerceAtLeast(0),
                        ) < compactedBody.length
                    compactedStmts.add(if (needsSpace) "$compactedBody $delimiter" else "$compactedBody$delimiter")
                }
            }
            if (compactedStmts.isNotEmpty()) {
                outSegments.add(compactedStmts.joinToString("\n"))
            }
        }

        for (rawLine in lines) {
            val line = rawLine.trimEnd('\r')
            val atTopLevel = !inSingle && !inDouble && !inBacktick && !inBlockComment
            val match = if (atTopLevel) delimiterRegex.matchEntire(line) else null
            if (match != null) {
                hasDelimiterDirective = true
                flushSqlChunk(activeDelimiter)
                activeDelimiter = match.groupValues[1]
                outSegments.add("DELIMITER $activeDelimiter")
                continue
            }

            sqlBuffer.append(line).append('\n')
            var i = 0
            val len = line.length
            while (i < len) {
                val c = line[i]
                when {
                    inBlockComment -> {
                        if (c == '*' && i + 1 < len && line[i + 1] == '/') {
                            inBlockComment = false
                            i += 2
                        } else {
                            i++
                        }
                    }
                    inSingle -> {
                        if (dialect.allowBackslashEscapes && c == '\\' && i + 1 < len) {
                            i += 2
                        } else if (c == '\'') {
                            if (i + 1 < len && line[i + 1] == '\'') i += 2 else { inSingle = false; i++ }
                        } else {
                            i++
                        }
                    }
                    inDouble -> {
                        if (dialect.allowBackslashEscapes && c == '\\' && i + 1 < len) {
                            i += 2
                        } else if (c == '"') {
                            if (i + 1 < len && line[i + 1] == '"') i += 2 else { inDouble = false; i++ }
                        } else {
                            i++
                        }
                    }
                    inBacktick -> {
                        if (c == '`') {
                            if (i + 1 < len && line[i + 1] == '`') i += 2 else { inBacktick = false; i++ }
                        } else {
                            i++
                        }
                    }
                    c == '\'' -> { inSingle = true; i++ }
                    c == '"' -> { inDouble = true; i++ }
                    c == '`' -> { inBacktick = true; i++ }
                    c == '#' -> break
                    c == '-' && i + 1 < len && line[i + 1] == '-' && (i + 2 >= len || line[i + 2].isWhitespace() || line[i + 2].isISOControl()) -> break
                    c == '/' && i + 1 < len && line[i + 1] == '*' -> {
                        val prefixLength = executableCommentPrefixLength(line, i)
                        if (prefixLength != 0) {
                            i += prefixLength
                        } else {
                            inBlockComment = true
                            i += 2
                        }
                    }
                    else -> i++
                }
            }
        }

        if (!hasDelimiterDirective) return null
        if (inSingle || inDouble || inBacktick || inBlockComment) return raw
        flushSqlChunk(activeDelimiter)
        return outSegments.joinToString("\n").trim()
    }

    private fun splitByCustomDelimiter(chunk: String, delimiter: String): List<Pair<String, Boolean>> {
        val result = ArrayList<Pair<String, Boolean>>()
        val len = chunk.length
        var start = 0
        var i = 0
        while (i < len) {
            val c = chunk[i]
            when {
                c == '\'' || c == '"' || c == '`' -> {
                    val quote = c
                    i++
                    while (i < len) {
                        if (dialect.allowBackslashEscapes && quote != '`' && chunk[i] == '\\' && i + 1 < len) {
                            i += 2
                        } else if (chunk[i] == quote) {
                            if (i + 1 < len && chunk[i + 1] == quote) i += 2 else { i++; break }
                        } else {
                            i++
                        }
                    }
                }
                c == '#' -> {
                    while (i < len && chunk[i] != '\n') i++
                }
                c == '-' && i + 1 < len && chunk[i + 1] == '-' && (i + 2 >= len || chunk[i + 2].isWhitespace() || chunk[i + 2].isISOControl()) -> {
                    i += 2
                    while (i < len && chunk[i] != '\n') i++
                }
                c == '/' && i + 1 < len && chunk[i + 1] == '*' -> {
                    val prefixLength = executableCommentPrefixLength(chunk, i)
                    if (prefixLength != 0) {
                        i += prefixLength
                    } else {
                        i += 2
                        while (i < len) {
                            if (chunk[i] == '*' && i + 1 < len && chunk[i + 1] == '/') {
                                i += 2
                                break
                            }
                            i++
                        }
                    }
                }
                chunk.startsWith(delimiter, i) -> {
                    result.add(chunk.substring(start, i) to true)
                    i += delimiter.length
                    start = i
                }
                else -> i++
            }
        }
        if (start < len) {
            val tail = chunk.substring(start)
            if (tail.isNotBlank()) {
                result.add(tail to false)
            }
        }
        return result
    }

    private fun hasRemainingTokens(
        tokens: List<FormatToken>,
        startIndex: Int,
        preserveComments: Boolean,
    ): Boolean {
        for (idx in startIndex until tokens.size) {
            val tok = tokens[idx]
            val type = tok.type
            val isExecutableComment = type == FormatTokenType.BLOCK_COMMENT && executableCommentPrefixLength(tok.text) != 0
            if (preserveComments || isExecutableComment || (type != FormatTokenType.LINE_COMMENT && type != FormatTokenType.BLOCK_COMMENT)) {
                return true
            }
        }
        return false
    }

    private data class ParenBlockInfo(
        val containsQueryKeyword: Boolean,
        val topLevelCommaCount: Int,
    )

    private fun analyzeParenBlock(tokens: List<FormatToken>, openIndex: Int): ParenBlockInfo {
        var depth = 1
        var containsQueryKeyword = false
        var topLevelCommaCount = 0
        var idx = openIndex + 1
        while (idx < tokens.size && depth > 0) {
            val t = tokens[idx]
            when (t.type) {
                FormatTokenType.PUNCTUATION -> when (t.text) {
                    "(" -> depth++
                    ")" -> depth--
                    "," -> if (depth == 1) topLevelCommaCount++
                }
                FormatTokenType.WORD -> if (depth == 1) {
                    when (t.text.uppercase()) {
                        "SELECT", "WITH", "VALUES", "UNION", "INTERSECT", "EXCEPT" -> containsQueryKeyword = true
                    }
                }
                else -> Unit
            }
            idx++
        }
        return ParenBlockInfo(
            containsQueryKeyword = containsQueryKeyword,
            topLevelCommaCount = topLevelCommaCount,
        )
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

    private fun isStringLiteralToken(text: String): Boolean =
        text.startsWith("'") || text.startsWith("E'") || text.startsWith("e'") || text.startsWith("$")

    private fun needsSeparatorBetween(prev: FormatToken?, next: FormatToken): Boolean {
        if (prev == null) return false
        if (prev.type == FormatTokenType.PUNCTUATION && next.type == FormatTokenType.PUNCTUATION) {
            val a = prev.text
            val b = next.text
            if (a == "-" && b == "-") return true
            if (a == "/" && b == "*") return true
            if (a == "*" && b == "/") return true
            val opChars = "-+/*=<>!:|&^%"
            if (a.isNotEmpty() && b.isNotEmpty() && a.last() in opChars && b.first() in opChars) {
                return true
            }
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
        val precededByNewline: Boolean = false,
    )

    private fun tokenizeForFormatting(input: String): List<FormatToken> {
        val tokens = ArrayList<FormatToken>()
        val isMysqlFamily = dialect.id == "mysql" || dialect.id == "mariadb"
        val supportsNestedBlockComments = dialect.id == SqlDialectProfile.POSTGRESQL.id
        var i = 0
        val len = input.length
        var sawNewline = false
        while (i < len) {
            val ch = input[i]
            when {
                ch.isWhitespace() -> {
                    if (ch == '\n') sawNewline = true
                    i++
                }
                ch == '-' && i + 1 < len && input[i + 1] == '-' && (
                    !isMysqlFamily ||
                        i + 2 >= len ||
                        input[i + 2].isWhitespace() ||
                        input[i + 2].isISOControl()
                    ) -> {
                    val start = i
                    i += 2
                    while (i < len && input[i] != '\n') i++
                    tokens.add(FormatToken(FormatTokenType.LINE_COMMENT, input.substring(start, i), sawNewline))
                    sawNewline = false
                }
                isMysqlFamily && ch == '#' -> {
                    val start = i
                    i++
                    while (i < len && input[i] != '\n') i++
                    tokens.add(FormatToken(FormatTokenType.LINE_COMMENT, input.substring(start, i), sawNewline))
                    sawNewline = false
                }
                ch == '/' && i + 1 < len && input[i + 1] == '*' -> {
                    val start = i
                    i += 2
                    var depth = 1
                    while (i < len && depth > 0) {
                        if (supportsNestedBlockComments && input[i] == '/' && i + 1 < len && input[i + 1] == '*') {
                            depth++
                            i += 2
                        } else if (input[i] == '*' && i + 1 < len && input[i + 1] == '/') {
                            depth--
                            i += 2
                        } else {
                            i++
                        }
                    }
                    tokens.add(FormatToken(FormatTokenType.BLOCK_COMMENT, input.substring(start, i), sawNewline))
                    sawNewline = false
                }
                ch == '$' -> {
                    val tag = if (dialect.id == SqlDialectProfile.POSTGRESQL.id) {
                        matchDollarTagForFormat(input, i)
                    } else {
                        null
                    }
                    if (tag != null) {
                        val start = i
                        val closeIdx = input.indexOf(tag, i + tag.length)
                        i = if (closeIdx >= 0) closeIdx + tag.length else len
                        tokens.add(FormatToken(FormatTokenType.STRING, input.substring(start, i), sawNewline))
                    } else if (i + 1 < len && isIdentifierChar(input[i + 1])) {
                        val start = i
                        i++
                        while (i < len && isIdentifierChar(input[i])) i++
                        tokens.add(FormatToken(FormatTokenType.WORD, input.substring(start, i), sawNewline))
                    } else {
                        tokens.add(FormatToken(FormatTokenType.PUNCTUATION, ch.toString(), sawNewline))
                        i++
                    }
                    sawNewline = false
                }
                (ch == 'X' || ch == 'x') && i + 1 < len && input[i + 1] == '\'' -> {
                    val start = i
                    i += 2
                    while (i < len) {
                        if (dialect.allowBackslashEscapes && input[i] == '\\' && i + 1 < len) {
                            i += 2
                        } else if (input[i] == '\'') {
                            if (i + 1 < len && input[i + 1] == '\'') {
                                i += 2
                            } else {
                                i++
                                break
                            }
                        } else {
                            i++
                        }
                    }
                    tokens.add(FormatToken(FormatTokenType.STRING, input.substring(start, i), sawNewline))
                    sawNewline = false
                }
                dialect.id == SqlDialectProfile.POSTGRESQL.id && (ch == 'E' || ch == 'e') && i + 1 < len && input[i + 1] == '\'' -> {
                    val start = i
                    i += 2
                    while (i < len) {
                        if (input[i] == '\\' && i + 1 < len) {
                            i += 2
                        } else if (input[i] == '\'') {
                            if (i + 1 < len && input[i + 1] == '\'') {
                                i += 2
                            } else {
                                i++
                                break
                            }
                        } else {
                            i++
                        }
                    }
                    tokens.add(FormatToken(FormatTokenType.STRING, input.substring(start, i), sawNewline))
                    sawNewline = false
                }
                ch == '\'' || ch == '"' || ch == '`' -> {
                    val start = i
                    val quote = ch
                    val allowBackslash = dialect.allowBackslashEscapes && (ch == '\'' || ch == '"')
                    i++
                    while (i < len) {
                        if (allowBackslash && input[i] == '\\' && i + 1 < len) {
                            i += 2
                        } else if (input[i] == quote) {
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
                    tokens.add(FormatToken(FormatTokenType.STRING, input.substring(start, i), sawNewline))
                    sawNewline = false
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
                ch == '0' && i + 1 < len && (input[i + 1] == 'x' || input[i + 1] == 'X') &&
                    i + 2 < len && isHexDigit(input[i + 2]) -> {
                    val start = i
                    i += 2
                    while (i < len && isHexDigit(input[i])) i++
                    tokens.add(FormatToken(FormatTokenType.NUMBER, input.substring(start, i), sawNewline))
                    sawNewline = false
                }
                ch.isDigit() -> {
                    val start = i
                    while (i < len && (input[i].isDigit() || input[i] == '.')) i++
                    if (i < len && (input[i] == 'e' || input[i] == 'E')) {
                        var expIdx = i + 1
                        if (expIdx < len && (input[expIdx] == '+' || input[expIdx] == '-')) {
                            expIdx++
                        }
                        if (expIdx < len && input[expIdx].isDigit()) {
                            i = expIdx
                            while (i < len && input[i].isDigit()) i++
                        }
                    }
                    tokens.add(FormatToken(FormatTokenType.NUMBER, input.substring(start, i), sawNewline))
                    sawNewline = false
                }
                ch.isLetter() || ch == '_' -> {
                    val start = i
                    while (i < len && isIdentifierChar(input[i])) i++
                    tokens.add(FormatToken(FormatTokenType.WORD, input.substring(start, i), sawNewline))
                    sawNewline = false
                }
                else -> {
                    val op = matchOperator(input, i, isMysqlFamily)
                    tokens.add(FormatToken(FormatTokenType.PUNCTUATION, op, sawNewline))
                    i += op.length
                    sawNewline = false
                }
            }
        }
        return tokens
    }

    private fun matchDollarTagForFormat(input: String, start: Int): String? {
        if (start >= input.length || input[start] != '$') return null
        if (start + 1 < input.length && input[start + 1] == '$') return "$$"
        var i = start + 1
        if (i >= input.length || !(input[i].isLetter() || input[i] == '_')) return null
        i++
        while (i < input.length && (input[i].isLetterOrDigit() || input[i] == '_')) i++
        if (i < input.length && input[i] == '$') {
            return input.substring(start, i + 1)
        }
        return null
    }

    private companion object {
        val OBJECT_PRECEDING_TOKENS = setOf("FROM", "JOIN", "INTO", "UPDATE", "TABLE", "VIEW", "DESCRIBE")
        val COLUMN_PRECEDING_TOKENS = setOf("SELECT", "WHERE", "ON", "SET", "AND", "OR", "BY", "HAVING")
        val MAJOR_CLAUSE_KEYWORDS = setOf(
            "SELECT", "FROM", "WHERE", "HAVING", "LIMIT", "OFFSET",
            "UNION", "EXCEPT", "INTERSECT", "VALUES", "SET", "RETURNING",
            "JOIN",
        )
        val MAJOR_TWO_WORD_CLAUSES = setOf(
            "ORDER BY", "GROUP BY", "LEFT JOIN", "INNER JOIN", "RIGHT JOIN",
            "FULL JOIN", "CROSS JOIN", "NATURAL JOIN", "INSERT INTO", "DELETE FROM",
            "ON CONFLICT", "WITH RECURSIVE",
        )
        val MAJOR_THREE_WORD_CLAUSES = setOf(
            "LEFT OUTER JOIN", "RIGHT OUTER JOIN", "FULL OUTER JOIN",
        )
        val SELECT_TERMINATING_KEYWORDS = setOf(
            "FROM", "INTO", "WHERE", "HAVING", "LIMIT", "OFFSET",
            "UNION", "EXCEPT", "INTERSECT", "FOR",
        )
        val SELECT_TERMINATING_TWO_WORD = setOf("GROUP BY", "ORDER BY")
        val SET_TERMINATING_KEYWORDS = setOf(
            "WHERE", "FROM", "RETURNING", "LIMIT", "OFFSET",
        )
        val CONDITION_TERMINATING_KEYWORDS = setOf(
            "WHERE", "HAVING", "LIMIT", "OFFSET", "UNION", "EXCEPT", "INTERSECT",
            "RETURNING", "SET", "JOIN",
        )
        val CONDITION_TERMINATING_TWO_WORD = setOf(
            "GROUP BY", "ORDER BY", "LEFT JOIN", "INNER JOIN", "RIGHT JOIN",
            "FULL JOIN", "CROSS JOIN", "NATURAL JOIN",
        )
        val THREE_CHAR_OPERATORS = setOf("->>", "#>>")
        val MYSQL_THREE_CHAR_OPERATORS = setOf("->>", "<=>")
        val TWO_CHAR_OPERATORS = setOf("!=", "<>", "<=", ">=", "||", "::", "->", "<<", ">>", "==", "#>")
        val MYSQL_TWO_CHAR_OPERATORS = setOf("!=", "<>", "<=", ">=", "||", "::", "->", "<<", ">>", "==", "&&")

        private fun isHexDigit(ch: Char): Boolean =
            ch in '0'..'9' || ch in 'a'..'f' || ch in 'A'..'F'

        private fun matchOperator(input: String, index: Int, isMysqlFamily: Boolean): String {
            val remaining = input.length - index
            if (remaining >= 3) {
                val three = input.substring(index, index + 3)
                val threeSet = if (isMysqlFamily) MYSQL_THREE_CHAR_OPERATORS else THREE_CHAR_OPERATORS
                if (three in threeSet) return three
            }
            if (remaining >= 2) {
                val two = input.substring(index, index + 2)
                val twoSet = if (isMysqlFamily) MYSQL_TWO_CHAR_OPERATORS else TWO_CHAR_OPERATORS
                if (two in twoSet) return two
            }
            return input[index].toString()
        }
        val TYPE_WITH_PAREN_KEYWORDS = setOf(
            "VARCHAR", "NVARCHAR", "CHAR", "NCHAR", "VARBINARY", "BINARY",
            "DECIMAL", "NUMERIC", "DEC", "FLOAT", "DOUBLE", "INT", "INTEGER",
            "BIGINT", "SMALLINT", "TINYINT", "BIT", "TIMESTAMP", "DATETIME",
            "TIME", "NUMBER", "RAW", "VARCHAR2", "NVARCHAR2",
        )
    }
}
