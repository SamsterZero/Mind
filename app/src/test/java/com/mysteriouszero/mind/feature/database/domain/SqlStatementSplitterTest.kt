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
            parameters = mapOf("1" to "first", "user_id" to "42", "@role" to "admin"),
        )
        assertEquals("SELECT ':ignored', ?, ?, ? FROM users WHERE x = ? -- :also_ignored", bound.sql)
        assertArrayEquals(arrayOf("first", "42", "admin", "first"), bound.bindArgs)
    }
}
