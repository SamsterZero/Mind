package com.mysteriouszero.mind.feature.database.domain

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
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
    fun `statementAtOffset returns statement containing cursor`() {
        val script = "SELECT 1; SELECT 2;"
        val statements = SqlStatementSplitter.split(script)
        assertEquals("SELECT 1", SqlStatementSplitter.statementAtOffset(statements, 3)?.sql)
        assertEquals("SELECT 2", SqlStatementSplitter.statementAtOffset(statements, 12)?.sql)
    }

    @Test
    fun `bindParameters replaces named and positional placeholders outside strings and comments`() {
        val sql = "SELECT ':ignored', ?1, :user_id, @role FROM users WHERE x = ? -- :also_ignored"
        val bound = SqlStatementSplitter.bindParameters(
            sql = sql,
            parameters = mapOf("1" to "first", "2" to "second", "user_id" to "42", "@role" to "admin"),
        )
        assertEquals("SELECT ':ignored', ?, ?, ? FROM users WHERE x = ? -- :also_ignored", bound.sql)
        assertArrayEquals(arrayOf("first", "42", "admin", "second"), bound.bindArgs)
    }

    @Test
    fun `split and bindParameters handle escaped quoted identifiers, brackets, and block comments`() {
        val script = """
            SELECT "col""semi;colon", `tick``;semi`, [brack;et] FROM t;
            SELECT /* :ignored ?1 */ [col:1?], "esc"":id", ?2, ?1, ?2 FROM t;
        """.trimIndent()

        val statements = SqlStatementSplitter.split(script)
        assertEquals(2, statements.size)
        assertEquals("SELECT \"col\"\"semi;colon\", `tick``;semi`, [brack;et] FROM t", statements[0].sql)

        val bound = SqlStatementSplitter.bindParameters(
            sql = statements[1].sql,
            parameters = mapOf("1" to "one", "2" to "two"),
        )
        assertEquals("SELECT /* :ignored ?1 */ [col:1?], \"esc\"\":id\", ?, ?, ? FROM t", bound.sql)
        assertArrayEquals(arrayOf("two", "one", "two"), bound.bindArgs)
    }
}
