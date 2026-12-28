package com.mysteriouszero.mind.feature.database.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class SqlStatementSplitterTest {

    @Test
    fun `split ignores semicolons inside strings, quoted identifiers, and comments`() {
        val script = """
            -- comment; ignored
            SELECT 'a;b' AS col1, "c;d" AS col2;
            /* block;
               comment; */
            INSERT INTO notes(body) VALUES ('it''s; ok');
            -- trailing comment only
        """.trimIndent()

        val statements = SqlStatementSplitter.split(script)
        assertEquals(2, statements.size)
        assertEquals("-- comment; ignored\nSELECT 'a;b' AS col1, \"c;d\" AS col2", statements[0].sql)
        assertEquals("/* block;\n   comment; */\nINSERT INTO notes(body) VALUES ('it''s; ok')", statements[1].sql)
    }

    @Test
    fun `firstKeywordUpper skips leading line and block comments`() {
        assertEquals("SELECT", SqlStatementSplitter.firstKeywordUpper("-- Get all users\nSELECT * FROM users;"))
        assertEquals("WITH", SqlStatementSplitter.firstKeywordUpper("/* a\n   b */  \n  with cte as (select 1)"))
        assertEquals("", SqlStatementSplitter.firstKeywordUpper("-- only comment"))
    }

    @Test
    fun `statementAtOffset returns statement containing cursor`() {
        val script = "SELECT 1; SELECT 2;"
        val statements = SqlStatementSplitter.split(script)
        assertEquals("SELECT 1", SqlStatementSplitter.statementAtOffset(statements, 3)?.sql)
        assertEquals("SELECT 2", SqlStatementSplitter.statementAtOffset(statements, 12)?.sql)
    }

    @Test
    fun `bindParameters replaces named and positional placeholders with typed values`() {
        val sql = "SELECT ':ignored', ?1, :user_id, @role FROM users WHERE x = ? -- :also_ignored"
        val bound = SqlStatementSplitter.bindParameters(
            sql = sql,
            parameters = mapOf(
                "1" to SqlParameterValue.Text("first"),
                "2" to SqlParameterValue.Null,
                "user_id" to SqlParameterValue.Integer(42L),
                "@role" to SqlParameterValue.Text("admin"),
            ),
        )
        assertEquals("SELECT ':ignored', ?, ?, ? FROM users WHERE x = ? -- :also_ignored", bound.sql)
        assertEquals(
            listOf(
                SqlParameterValue.Text("first"),
                SqlParameterValue.Integer(42L),
                SqlParameterValue.Text("admin"),
                SqlParameterValue.Null,
            ),
            bound.bindArgs,
        )
    }

    @Test
    fun `bindParameters handles escaped quoted identifiers, brackets, block comments, and missing params`() {
        val script = """
            SELECT "col""semi;colon", `tick``;semi`, [brack;et] FROM t;
            SELECT /* :ignored ?1 */ [col:1?], "esc"":id", ?2, ?1, ?2 FROM t;
        """.trimIndent()

        val statements = SqlStatementSplitter.split(script)
        assertEquals(2, statements.size)
        assertEquals("SELECT \"col\"\"semi;colon\", `tick``;semi`, [brack;et] FROM t", statements[0].sql)

        val bound = SqlStatementSplitter.bindParameters(
            sql = statements[1].sql,
            parameters = mapOf(
                "1" to SqlParameterValue.Integer(1L),
                "2" to SqlParameterValue.Real(2.5),
            ),
        )
        assertEquals("SELECT /* :ignored ?1 */ [col:1?], \"esc\"\":id\", ?, ?, ? FROM t", bound.sql)
        assertEquals(
            listOf(
                SqlParameterValue.Real(2.5),
                SqlParameterValue.Integer(1L),
                SqlParameterValue.Real(2.5),
            ),
            bound.bindArgs,
        )

        assertThrows(IllegalArgumentException::class.java) {
            SqlStatementSplitter.bindParameters("SELECT :missing;", emptyMap())
        }
    }

    @Test
    fun `extractParameterNames finds distinct placeholders outside strings and comments`() {
        val sql = "SELECT ':ignored', /* ?99 */ :id, ?1, ?, :id, @role FROM t;"
        assertEquals(listOf(":id", "?1", "?2", "@role"), SqlStatementSplitter.extractParameterNames(sql))
    }
}
