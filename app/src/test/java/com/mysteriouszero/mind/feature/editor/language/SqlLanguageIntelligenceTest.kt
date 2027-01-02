package com.mysteriouszero.mind.feature.editor.language

import com.mysteriouszero.mind.editor.core.BracketMatcher
import com.mysteriouszero.mind.editor.language.api.CompletionKind
import com.mysteriouszero.mind.editor.language.api.DiagnosticSeverity
import com.mysteriouszero.mind.editor.language.api.SchemaCompletionSource

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SqlLanguageIntelligenceTest {

    private val intel = SqlLanguageIntelligence()
    private val sampleSchema = SchemaCompletionSource(
        tables = listOf("users", "orders", "order_items"),
        views = listOf("active_users"),
        columnsByObject = mapOf(
            "users" to listOf("id", "email", "display_name"),
            "orders" to listOf("id", "user_id", "total_cents"),
        ),
    )

    @Test
    fun `complete prioritizes tables and views after FROM`() {
        val sql = "SELECT * FROM us"
        val ctx = intel.extractCompletionContext(sql, sql.length)
        val items = intel.complete(ctx, sampleSchema)

        assertTrue(items.isNotEmpty())
        assertEquals("users", items.first().label)
        assertEquals(CompletionKind.TABLE, items.first().kind)
    }

    @Test
    fun `complete resolves dot-qualified columns for table`() {
        val sql = "SELECT users.em"
        val ctx = intel.extractCompletionContext(sql, sql.length)
        assertEquals("users", ctx.qualifier)
        assertEquals("em", ctx.prefix)

        val items = intel.complete(ctx, sampleSchema)
        assertEquals(1, items.size)
        assertEquals("email", items.first().label)
        assertEquals(CompletionKind.COLUMN, items.first().kind)
    }

    @Test
    fun `complete includes keywords and functions`() {
        val sql = "sel"
        val ctx = intel.extractCompletionContext(sql, sql.length)
        val items = intel.complete(ctx, sampleSchema)
        assertTrue(items.any { it.label == "SELECT" && it.kind == CompletionKind.KEYWORD })

        val fnSql = "SELECT cou"
        val fnCtx = intel.extractCompletionContext(fnSql, fnSql.length)
        val fnItems = intel.complete(fnCtx, sampleSchema)
        val countItem = fnItems.firstOrNull { it.label == "COUNT" }
        assertNotNull(countItem)
        assertEquals("COUNT()", countItem!!.insertText)
    }

    @Test
    fun `diagnose detects unclosed string literal and block comment`() {
        val diags = intel.diagnose("SELECT 'unterminated")
        assertEquals(1, diags.size)
        assertEquals(DiagnosticSeverity.ERROR, diags.first().severity)
        assertTrue(diags.first().message.contains("Unclosed string"))

        val commentDiags = intel.diagnose("SELECT 1 /* unclosed")
        assertEquals(1, commentDiags.size)
        assertTrue(commentDiags.first().message.contains("block comment"))
    }

    @Test
    fun `diagnose detects unmatched and mismatched brackets`() {
        val extraClose = intel.diagnose("SELECT (1 + 2))")
        assertEquals(1, extraClose.size)
        assertTrue(extraClose.first().message.contains("Unmatched closing"))

        val unclosedOpen = intel.diagnose("SELECT (1 + 2")
        assertEquals(1, unclosedOpen.size)
        assertTrue(unclosedOpen.first().message.contains("Unclosed '('"))

        val mismatched = intel.diagnose("SELECT (1 + 2]")
        assertEquals(1, mismatched.size)
        assertTrue(mismatched.first().message.contains("Mismatched"))
    }

    @Test
    fun `diagnose ignores brackets inside strings and comments`() {
        val diags = intel.diagnose("SELECT '(not a bracket)' -- )\n/* [ */")
        assertTrue(diags.isEmpty())
    }

    @Test
    fun `format and diagnose preserve bracket-quoted identifiers`() {
        val raw = "select [select], [from table], [a (b] from [order] where [where] = 1;"
        val formatted = intel.format(raw)
        assertEquals(
            "SELECT\n    [select],\n    [from table],\n    [a (b]\nFROM [order]\nWHERE [where] = 1;",
            formatted,
        )
        assertTrue(intel.diagnose(raw).isEmpty())

        val unclosed = intel.diagnose("SELECT [unclosed FROM users")
        assertEquals(1, unclosed.size)
        assertTrue(unclosed.first().message.contains("bracket-quoted identifier"))

        val withParenInside = "SELECT COUNT([select (1)]) FROM [order]"
        assertTrue(intel.diagnose(withParenInside).isEmpty())
        val match = intel.matchBracket(withParenInside, withParenInside.indexOf('('))
        assertNotNull(match)
        assertTrue(match!!.isMatched)
        assertEquals(withParenInside.lastIndexOf(')'), match.closeOffset)
    }

    @Test
    fun `format uppercases keywords and breaks major clauses while preserving comments and strings`() {
        val raw = "select id, 'hello world' from users where active = 1 order by id desc; -- keep me"
        val formatted = intel.format(raw)
        assertTrue(formatted.startsWith("SELECT\n    id,\n    'hello world'\nFROM users\nWHERE active = 1\nORDER BY id DESC;"))
        assertTrue(formatted.contains("-- keep me"))
    }

    @Test
    fun `beautify supports configurable keyword casing and comma placement`() {
        val raw = "SELECT id, name FROM [select] WHERE active = 1;"
        val lower = intel.beautify(
            raw,
            SqlBeautifyOptions(
                tabSize = 4,
                keywordCasing = SqlKeywordCasing.LOWERCASE,
                breakBeforeComma = true,
            ),
        )
        assertEquals(
            "select\n    id\n    , name\nfrom [select]\nwhere active = 1;",
            lower,
        )

        val trailing2 = intel.beautify(
            "select id, name from users;",
            SqlBeautifyOptions(
                tabSize = 2,
                keywordCasing = SqlKeywordCasing.UPPERCASE,
                breakBeforeComma = false,
            ),
        )
        assertEquals(
            "SELECT\n  id,\n  name\nFROM users;",
            trailing2,
        )

        val preserved = intel.beautify(
            "SeLeCt id, name FrOm users;",
            SqlBeautifyOptions(
                keywordCasing = SqlKeywordCasing.PRESERVE,
                breakMajorClauses = false,
                breakBeforeComma = false,
            ),
        )
        assertEquals("SeLeCt id, name FrOm users;", preserved)

        val noClauseBreakLeading = intel.beautify(
            "SELECT id, name FROM users;",
            SqlBeautifyOptions(
                tabSize = 2,
                breakMajorClauses = false,
                breakBeforeComma = true,
            ),
        )
        assertEquals("SELECT id\n  , name FROM users;", noClauseBreakLeading)
    }

    @Test
    fun `beautify handles subqueries CTEs set ops function calls IS DISTINCT FROM and is idempotent`() {
        val sql = """
            WITH active_users AS (SELECT id, COALESCE(name, 'a, b -- c') FROM users WHERE status IS DISTINCT FROM 'deleted')
            SELECT ALL id, (SELECT COUNT(*) FROM orders WHERE orders.user_id = active_users.id)
            FROM active_users
            UNION
            SELECT id, 0 FROM archive;
        """.trimIndent()

        val once = intel.beautify(sql, SqlBeautifyOptions(tabSize = 2, breakBeforeComma = false))
        val twice = intel.beautify(once, SqlBeautifyOptions(tabSize = 2, breakBeforeComma = false))
        assertEquals(once, twice)
        assertTrue(once.contains("'a, b -- c'"))
        assertTrue(once.contains("COALESCE(name, 'a, b -- c')"))
        assertTrue(once.contains("IS DISTINCT FROM 'deleted'"))
        assertTrue(once.contains("SELECT ALL\n  id,"))
    }

    @Test
    fun `beautify and uglify preserve PostgreSQL dollar-quoted and E-escape strings`() {
        val pg = SqlLanguageIntelligence(SqlDialectProfile.POSTGRESQL)
        val sql = "SELECT ${'$'}${'$'}select a, b -- keep${'$'}${'$'}, ${'$'}tag${'$'}from t${'$'}tag${'$'}, E'it\\'s -- ok' FROM t;"
        val beautified = pg.beautify(sql, SqlBeautifyOptions(keywordCasing = SqlKeywordCasing.LOWERCASE))
        assertTrue(beautified.contains("${'$'}${'$'}select a, b -- keep${'$'}${'$'}"))
        assertTrue(beautified.contains("${'$'}tag${'$'}from t${'$'}tag${'$'}"))
        assertTrue(beautified.contains("E'it\\'s -- ok'"))

        val minified = pg.uglify(sql, SqlUglifyOptions(preserveComments = true))
        assertTrue(minified.contains("${'$'}${'$'}select a, b -- keep${'$'}${'$'}"))
        assertTrue(minified.contains("${'$'}tag${'$'}from t${'$'}tag${'$'}"))
        assertTrue(minified.contains("E'it\\'s -- ok'"))
    }

    @Test
    fun `uglify compacts whitespace and safely converts line comments to block comments`() {
        val raw = """
            -- header /* nested */ comment
            SELECT   id,  'a   b -- c', [from table] /* inline */
            FROM   users
            WHERE  id = 1 AND status = 'ok';
        """.trimIndent()

        val stripped = intel.uglify(raw, SqlUglifyOptions(preserveComments = false))
        assertEquals(
            "SELECT id,'a   b -- c',[from table] FROM users WHERE id=1 AND status='ok';",
            stripped,
        )

        val kept = intel.uglify(raw, SqlUglifyOptions(preserveComments = true))
        assertTrue(kept.startsWith("/* header / * nested * / comment */ SELECT id,'a   b -- c',[from table] /* inline */ FROM users"))
        assertTrue(kept.endsWith("WHERE id=1 AND status='ok';"))
        assertTrue(!kept.contains("\n"))
    }

    @Test
    fun `beautify formats DDL DML JOIN AND OR and CASE with proper indentation`() {
        val ddlAndDml = """
            create table users (id integer primary key, name varchar(255) not null, active integer default 1);
            insert into users (id, name) values (1, 'Alice'), (2, 'Bob');
            update users set name = 'Alicia', active = 0 where id = 1 and active = 1;
            select u.id, case when u.active = 1 then 'yes' else 'no' end from users u left join orders o on o.user_id = u.id and o.total > 10 where u.id between 1 and 5 or u.name = 'Alice';
        """.trimIndent()

        val formatted = intel.beautify(ddlAndDml, SqlBeautifyOptions(tabSize = 2))
        assertTrue(formatted.contains("CREATE TABLE users (\n  id integer PRIMARY KEY,\n  name varchar(255) NOT NULL,\n  active integer DEFAULT 1\n);"))
        assertTrue(formatted.contains("INSERT INTO users (id, name)\nVALUES (1, 'Alice'),\n(2, 'Bob');"))
        assertTrue(formatted.contains("UPDATE users\nSET name = 'Alicia',\n  active = 0\nWHERE id = 1\n  AND active = 1;"))
        assertTrue(formatted.contains("CASE\n    WHEN u.active = 1 THEN 'yes'\n    ELSE 'no'\n  END"))
        assertTrue(formatted.contains("LEFT JOIN orders o\n  ON o.user_id = u.id\n  AND o.TOTAL > 10"))
        assertTrue(formatted.contains("WHERE u.id BETWEEN 1 AND 5\n  OR u.name = 'Alice';"))
        assertTrue(formatted.contains(";\n\nINSERT INTO"))
    }

    @Test
    fun `uglify keeps one line per query while minify collapses multi-query scripts`() {
        val multi = """
            SELECT id,
                   name
            FROM users
            WHERE active = 1;
            -- second query
            UPDATE users
            SET active = 0
            WHERE id = 2;
        """.trimIndent()

        val uglified = intel.uglify(multi, SqlUglifyOptions(preserveComments = false))
        assertEquals(
            "SELECT id,name FROM users WHERE active=1;\nUPDATE users SET active=0 WHERE id=2;",
            uglified,
        )

        val minified = intel.minify(multi, SqlUglifyOptions(preserveComments = true))
        assertEquals(
            "SELECT id,name FROM users WHERE active=1;/* second query */ UPDATE users SET active=0 WHERE id=2;",
            minified,
        )
        assertFalse(minified.contains("\n"))
    }

    @Test
    fun `bracket matcher finds matching pair and ignores strings`() {
        val sql = "SELECT COUNT(id) FROM users WHERE name = '(x)'"
        val openIdx = sql.indexOf('(')
        val closeIdx = sql.indexOf(')')

        val forward = BracketMatcher.findMatch(sql, openIdx)
        assertNotNull(forward)
        assertTrue(forward!!.isMatched)
        assertEquals(openIdx, forward.openOffset)
        assertEquals(closeIdx, forward.closeOffset)

        val backward = BracketMatcher.findMatch(sql, closeIdx + 1)
        assertNotNull(backward)
        assertTrue(backward!!.isMatched)
        assertEquals(openIdx, backward.openOffset)
        assertEquals(closeIdx, backward.closeOffset)

        val inString = sql.indexOf("(x)")
        assertNull(BracketMatcher.findMatch(sql, inString))

        val unmatched = BracketMatcher.findMatch("SELECT (1 + 2", 8)
        assertNotNull(unmatched)
        assertFalse(unmatched!!.isMatched)
    }

    @Test
    fun `minify preserves operator boundaries executable comments string newlines and dialect escapes`() {
        // Consecutive minus signs must not merge into a '--' comment opener
        assertEquals("SELECT 1- -2;", intel.minify("SELECT 1 - -2;"))

        // MySQL/MariaDB executable comments /*! ... */ are preserved even when preserveComments=false
        val mysql = SqlLanguageIntelligence(SqlDialectProfile.MYSQL)
        val mysqlOut = mysql.minify("SELECT /* drop */ /*!40101 SQL_NO_CACHE */ 1;", SqlUglifyOptions(preserveComments = false))
        assertTrue(mysqlOut.contains("/*!40101 SQL_NO_CACHE */"))
        assertFalse(mysqlOut.contains("drop"))

        // MySQL NO_BACKSLASH_ESCAPES mode does not treat '\' as escaping quotes
        val noBackslashMysql = SqlLanguageIntelligence(SqlDialectProfile.MYSQL.copy(allowBackslashEscapes = false))
        val noBackslashOut = noBackslashMysql.beautify("select 'abc\\' from t;", SqlBeautifyOptions())
        assertTrue(noBackslashOut.contains("'abc\\'"))
        assertTrue(noBackslashOut.contains("FROM t;"))

        // PostgreSQL adjacent string literals separated by newline preserve the newline
        val pg = SqlLanguageIntelligence(SqlDialectProfile.POSTGRESQL)
        assertEquals("SELECT 'foo'\n'bar';", pg.uglify("SELECT 'foo'\n'bar';"))

        // SQLite terminates block comments at the first '*/' (no nesting)
        assertEquals("SELECT 1;", intel.minify("/* /* */ SELECT 1;", SqlUglifyOptions(preserveComments = false)))

        // MySQL executable comments after ';' trigger newline separation in uglify even when preserveComments=false
        assertEquals(
            "SELECT 1;\n/*! SELECT 2 */",
            mysql.uglify("SELECT 1; /*! SELECT 2 */", SqlUglifyOptions(preserveComments = false)),
        )

        // MySQL custom DELIMITER scripts preserve DELIMITER directive lines and custom delimiter tokens
        val delimiterScript = "DELIMITER //\nSELECT   1 //\nDELIMITER ;"
        assertEquals(
            "DELIMITER //\nSELECT 1//\nDELIMITER ;",
            mysql.minify(delimiterScript),
        )

        // Blob literals X'...' and x'...' stay single tokens without inserted space
        assertEquals("SELECT X'0A',x'FF';", intel.minify("SELECT X'0A', x'FF';"))

        // Numeric exponent literals (unsigned and signed) stay single tokens
        assertEquals("SELECT 1e3,1.5E+2,2e-4;", intel.minify("SELECT 1e3, 1.5E+2, 2e-4;"))

        // SQLite '$' parameters are not treated as PostgreSQL dollar-quoted strings
        assertEquals("SELECT \$x\$y,\$x\$z;", intel.minify("SELECT \$x\$y, \$x\$z;"))

        // Multi-character operators are tokenized longest-match-first across uglify/minify
        assertEquals("SELECT a->'k',a->>'k',1<<2,4>>1,a==b;", intel.uglify("SELECT a -> 'k', a ->> 'k', 1 << 2, 4 >> 1, a == b;"))
        assertEquals("SELECT a&&b,a<=>b,a->'k',a->>'k';", mysql.minify("SELECT a && b, a <=> b, a -> 'k', a ->> 'k';"))
        assertEquals("SELECT 1- -2;", mysql.minify("SELECT 1 - -2;"))

        // Hexadecimal literals stay single tokens in both minify and uglify
        assertEquals("SELECT 0xDEAD,0X1a2b;", intel.minify("SELECT 0xDEAD, 0X1a2b;"))
        assertEquals("SELECT 0xDEAD,0X1a2b;", intel.uglify("SELECT 0xDEAD, 0X1a2b;"))

        // MySQL '--' without trailing whitespace/control is subtraction + unary negation, not a comment
        assertEquals("SELECT 1- -2 AS v;", mysql.minify("SELECT 1--2 AS v;"))
    }

    @Test
    fun compactionPreservesMariaDbExecutableCommentsAndDelimiterBoundaries() {
        val mariaDb = SqlLanguageIntelligence(SqlDialectProfile.MARIADB)
        val mysql = SqlLanguageIntelligence(SqlDialectProfile.MYSQL)
        val options = SqlUglifyOptions(preserveComments = false)
        val sql = "SELECT 2; /*M! SELECT 3 */"
        assertEquals("SELECT 2;\n/*M! SELECT 3 */", mariaDb.uglify(sql, options))
        assertTrue(mariaDb.minify(sql, options).contains("/*M! SELECT 3 */"))
        assertEquals("SELECT 2;", mysql.minify(sql, options))

        val custom = "DELIMITER ))\nSELECT (1) ))\nDELIMITER ;"
        assertEquals("DELIMITER ))\nSELECT(1) ))\nDELIMITER ;", mysql.minify(custom))
    }
}
