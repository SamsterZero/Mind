package com.mysteriouszero.mind.editor.core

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
            "SELECT [select], [from table], [a (b]\nFROM [order]\nWHERE [where] = 1;",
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
        assertTrue(formatted.startsWith("SELECT id, 'hello world'\nFROM users\nWHERE active = 1\nORDER BY id DESC;"))
        assertTrue(formatted.contains("-- keep me"))
    }

    @Test
    fun `beautify supports configurable keyword casing and comma placement`() {
        val raw = "SELECT id, name FROM [select] WHERE active = 1;"
        val lower = intel.beautify(
            raw,
            SqlBeautifyOptions(
                keywordCasing = SqlKeywordCasing.LOWERCASE,
                breakBeforeComma = true,
            ),
        )
        assertEquals(
            "select id\n, name\nfrom [select]\nwhere active = 1;",
            lower,
        )

        val preserved = intel.beautify(
            "SeLeCt id FrOm users;",
            SqlBeautifyOptions(
                keywordCasing = SqlKeywordCasing.PRESERVE,
                breakMajorClauses = false,
            ),
        )
        assertEquals("SeLeCt id FrOm users;", preserved)
    }

    @Test
    fun `uglify compacts whitespace and handles comments according to options`() {
        val raw = """
            -- header comment
            SELECT   id,  'a   b', [from table] /* inline */
            FROM   users
            WHERE  id = 1 AND status = 'ok';
        """.trimIndent()

        val stripped = intel.uglify(raw, SqlUglifyOptions(preserveComments = false))
        assertEquals(
            "SELECT id,'a   b',[from table] FROM users WHERE id=1 AND status='ok';",
            stripped,
        )

        val kept = intel.uglify(raw, SqlUglifyOptions(preserveComments = true))
        assertTrue(kept.startsWith("-- header comment\nSELECT id,'a   b',[from table] /* inline */ FROM users"))
        assertTrue(kept.endsWith("WHERE id=1 AND status='ok';"))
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
}
