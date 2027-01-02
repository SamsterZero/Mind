package com.mysteriouszero.mind.database.common

import com.mysteriouszero.mind.database.api.SqlParameterValue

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

    @Test
    fun `split preserves semicolons inside CREATE TRIGGER bodies including CASE END`() {
        val script = """
            CREATE TRIGGER log_insert AFTER INSERT ON items
            BEGIN
                INSERT INTO audit(msg) VALUES (CASE WHEN NEW.v > 0 THEN 'pos' ELSE 'neg' END);
                UPDATE stats SET total = total + 1;
            END;
            SELECT * FROM items;
            DELETE FROM items WHERE id = 1;
        """.trimIndent()

        val statements = SqlStatementSplitter.split(script)
        assertEquals(3, statements.size)
        assertEquals("SELECT * FROM items", statements[1].sql)
        assertEquals("DELETE FROM items WHERE id = 1", statements[2].sql)
    }

    @Test
    fun `classifyExecution distinguishes WITH CTEs and RETURNING clauses`() {
        assertEquals(
            StatementExecutionKind.QUERY_WITH_ROWS,
            SqlStatementSplitter.classifyExecution("-- c\nWITH cte AS (SELECT 1) SELECT * FROM cte"),
        )
        assertEquals(
            StatementExecutionKind.DML_INSERT,
            SqlStatementSplitter.classifyExecution("/* c */ WITH cte AS (SELECT 1) INSERT INTO t SELECT * FROM cte"),
        )
        assertEquals(
            StatementExecutionKind.DML_UPDATE_OR_DELETE,
            SqlStatementSplitter.classifyExecution("WITH cte AS (SELECT 1) UPDATE t SET x = 1"),
        )
        assertEquals(
            StatementExecutionKind.DML_UPDATE_OR_DELETE,
            SqlStatementSplitter.classifyExecution("WITH cte AS (SELECT 1) DELETE FROM t"),
        )
        assertEquals(
            StatementExecutionKind.QUERY_WITH_ROWS,
            SqlStatementSplitter.classifyExecution("INSERT INTO t VALUES (1) RETURNING id"),
        )
        assertEquals(
            StatementExecutionKind.QUERY_WITH_ROWS,
            SqlStatementSplitter.classifyExecution("UPDATE t SET x = 2 RETURNING *"),
        )
        assertEquals(
            StatementExecutionKind.QUERY_WITH_ROWS,
            SqlStatementSplitter.classifyExecution("DELETE FROM t WHERE id = 1 RETURNING id"),
        )
    }

    @Test
    fun `requiresAutocommit identifies VACUUM, PRAGMA, ATTACH, and DETACH`() {
        assertEquals(true, SqlStatementSplitter.requiresAutocommit("VACUUM;"))
        assertEquals(true, SqlStatementSplitter.requiresAutocommit("PRAGMA foreign_keys = ON;"))
        assertEquals(true, SqlStatementSplitter.requiresAutocommit("ATTACH 'x.db' AS aux;"))
        assertEquals(false, SqlStatementSplitter.requiresAutocommit("INSERT INTO t VALUES (1);"))
    }

    @Test
    fun `statementAtCursor resolves statement containing cursor and ignores selection`() {
        val script = "SELECT 1;\nSELECT 2;\nSELECT 3;"
        val stmt1 = SqlStatementSplitter.statementAtCursor(script, cursorOffset = 3)
        assertEquals("SELECT 1", stmt1?.sql)

        // Immediately after semicolon on first statement
        val afterSemi = SqlStatementSplitter.statementAtCursor(script, cursorOffset = 9)
        assertEquals("SELECT 1", afterSemi?.sql)

        // Inside second statement
        val stmt2 = SqlStatementSplitter.statementAtCursor(script, cursorOffset = 14)
        assertEquals("SELECT 2", stmt2?.sql)

        // Trailing whitespace after last statement
        val tail = SqlStatementSplitter.statementAtCursor("$script   ", cursorOffset = script.length + 3)
        assertEquals("SELECT 3", tail?.sql)
    }

    @Test
    fun `findDestructiveKeywords detects DROP TRUNCATE DELETE UPDATE outside comments and literals`() {
        val safeScript = """
            -- DELETE FROM users;
            /* UPDATE users SET a = 1; */
            SELECT 'DROP TABLE x', "TRUNCATE";
        """.trimIndent()
        assertEquals(emptySet<String>(), SqlStatementSplitter.findDestructiveKeywords(safeScript))

        val destructiveScript = """
            SELECT 1;
            UPDATE users SET active = 0;
            DELETE FROM logs WHERE age > 30;
            TRUNCATE TABLE temp;
            DROP TABLE old_data;
        """.trimIndent()
        assertEquals(
            setOf("UPDATE", "DELETE", "TRUNCATE", "DROP"),
            SqlStatementSplitter.findDestructiveKeywords(destructiveScript),
        )
    }

    @Test
    fun `findDestructiveReasons flags DROP TRUNCATE and UPDATE or DELETE without top-level WHERE`() {
        val safeWithWhere = """
            UPDATE users SET active = 0 WHERE id = 1;
            DELETE FROM logs WHERE created_at < '2025-01-01';
            SELECT 1;
        """.trimIndent()
        assertEquals(emptySet<String>(), SqlStatementSplitter.findDestructiveReasons(safeWithWhere))

        // Subquery WHERE inside UPDATE must not count as top-level WHERE
        val subqueryWithoutTopWhere = "UPDATE users SET role = (SELECT name FROM roles WHERE id = 1);"
        assertEquals(
            setOf("UPDATE without WHERE"),
            SqlStatementSplitter.findDestructiveReasons(subqueryWithoutTopWhere),
        )

        val mixed = """
            DELETE FROM temp_items;
            TRUNCATE TABLE archive;
            DROP TABLE legacy;
        """.trimIndent()
        assertEquals(
            setOf("DELETE without WHERE", "TRUNCATE", "DROP"),
            SqlStatementSplitter.findDestructiveReasons(mixed),
        )

        // Outer WHERE must not satisfy a data-modifying CTE body's WHERE check
        val cteDeleteWithOuterWhere = "WITH d AS (DELETE FROM users) SELECT * FROM d WHERE id = 1;"
        assertEquals(
            setOf("DELETE without WHERE"),
            SqlStatementSplitter.findDestructiveReasons(cteDeleteWithOuterWhere, SqlDialect.POSTGRESQL),
        )

        // CTE WHERE must not satisfy an outer UPDATE without WHERE
        val cteWithWhereOuterUpdate = "WITH d AS (DELETE FROM users WHERE id = 1) UPDATE accounts SET active = 0;"
        assertEquals(
            setOf("UPDATE without WHERE"),
            SqlStatementSplitter.findDestructiveReasons(cteWithWhereOuterUpdate, SqlDialect.POSTGRESQL),
        )

        // SQLite backtick identifier containing WHERE must not satisfy DELETE without WHERE
        assertEquals(
            setOf("DELETE without WHERE"),
            SqlStatementSplitter.findDestructiveReasons("DELETE FROM `where`;", SqlDialect.SQLITE),
        )

        // MySQL backslash-escaped double-quoted string must not leak WHERE
        assertEquals(
            setOf("DELETE without WHERE", "UPDATE without WHERE"),
            SqlStatementSplitter.findDestructiveReasons(
                "DELETE FROM users; -- ignore\nUPDATE users SET a = \"x\\\" WHERE 1=1\";",
                SqlDialect.MYSQL,
            ),
        )

        // Named parameters and non-statement UPDATE qualifiers must not trigger false positives
        assertEquals(
            emptySet<String>(),
            SqlStatementSplitter.findDestructiveReasons(
                "SELECT * FROM users FOR UPDATE; INSERT INTO t (a) VALUES (:delete);",
                SqlDialect.POSTGRESQL,
            ),
        )
        assertEquals(
            emptySet<String>(),
            SqlStatementSplitter.findDestructiveReasons(
                "INSERT INTO t (a) VALUES (1) ON DUPLICATE KEY UPDATE a = 2;",
                SqlDialect.MYSQL,
            ),
        )

        // PostgreSQL $name parameter does not crash or emit keyword false positives
        assertEquals(
            emptySet<String>(),
            SqlStatementSplitter.findDestructiveReasons(
                "SELECT * FROM users WHERE id = \$user_id; INSERT INTO t (a) VALUES (\$delete);",
                SqlDialect.POSTGRESQL,
            ),
        )

        // Nested PostgreSQL block comment ignores inner SQL
        assertEquals(
            emptySet<String>(),
            SqlStatementSplitter.findDestructiveReasons(
                "/* outer /* inner */ DELETE FROM users; */ SELECT 1;",
                SqlDialect.POSTGRESQL,
            ),
        )

        // KEY inside a closed CTE must not suppress outer UPDATE without WHERE
        assertEquals(
            setOf("UPDATE without WHERE"),
            SqlStatementSplitter.findDestructiveReasons(
                "WITH c AS (SELECT 1 AS key) UPDATE users SET a = 1;",
                SqlDialect.MYSQL,
            ),
        )

        // TRUNCATE as an identifier in SELECT is not destructive, whereas TRUNCATE TABLE is
        assertEquals(
            emptySet<String>(),
            SqlStatementSplitter.findDestructiveReasons("SELECT * FROM truncate;", SqlDialect.POSTGRESQL),
        )
        assertEquals(
            setOf("TRUNCATE"),
            SqlStatementSplitter.findDestructiveReasons("TRUNCATE TABLE users;", SqlDialect.POSTGRESQL),
        )

        // Identifiers starting with 'where' (where$, where$x, where€) must not be treated as WHERE clauses
        assertEquals(
            setOf("DELETE without WHERE"),
            SqlStatementSplitter.findDestructiveReasons("DELETE FROM where$;", SqlDialect.SQLITE),
        )
        assertEquals(
            setOf("UPDATE without WHERE"),
            SqlStatementSplitter.findDestructiveReasons("UPDATE where\$x SET a = 1;", SqlDialect.POSTGRESQL),
        )
        assertEquals(
            setOf("UPDATE without WHERE"),
            SqlStatementSplitter.findDestructiveReasons("UPDATE where€ SET a = 1;", SqlDialect.MYSQL),
        )

        // Internal semicolons in compound statements preserve command boundaries
        assertEquals(
            setOf("DELETE without WHERE"),
            SqlStatementSplitter.findDestructiveReasons(
                "CREATE TRIGGER tr AFTER INSERT ON t BEGIN DELETE FROM users; SELECT 1 WHERE 1 = 1; END;",
                SqlDialect.SQLITE,
            ),
        )

        // MySQL NO_BACKSLASH_ESCAPES: backslash does not escape quotes
        val noBackslashSql = "SELECT 'a\\'; DELETE FROM users;"
        assertEquals(
            2,
            SqlStatementSplitter.split(noBackslashSql, SqlDialect.MYSQL, noBackslashEscapes = true).size,
        )
        assertEquals(
            setOf("DELETE without WHERE"),
            SqlStatementSplitter.findDestructiveReasons(noBackslashSql, SqlDialect.MYSQL, noBackslashEscapes = true),
        )
        // Session SET sql_mode = 'NO_BACKSLASH_ESCAPES' applies to subsequent statements in the same script
        assertEquals(
            setOf("DELETE without WHERE"),
            SqlStatementSplitter.findDestructiveReasons(
                "SET sql_mode = 'NO_BACKSLASH_ESCAPES'; SELECT 'a\\'; DELETE FROM users;",
                SqlDialect.MYSQL,
            ),
        )

        // statementAtCursor respects noBackslashEscapes for MySQL
        val cursorSql = "SELECT 'a\\'; SELECT 2;"
        val atCursor = SqlStatementSplitter.statementAtCursor(
            source = cursorSql,
            cursorOffset = cursorSql.length - 1,
            dialect = SqlDialect.MYSQL,
            noBackslashEscapes = true,
        )
        assertEquals("SELECT 2", atCursor?.sql)

        // MySQL WITH ... UPDATE with '--2' (not a comment) is still detected as destructive
        assertEquals(
            setOf("UPDATE without WHERE"),
            SqlStatementSplitter.findDestructiveReasons(
                "WITH c AS (SELECT 1--2 AS x) UPDATE users SET a = 1;",
                SqlDialect.MYSQL,
            ),
        )

        // WHERE inside a MySQL executable comment cannot satisfy an outside DELETE, while destructive ops inside are detected
        assertEquals(
            setOf("DELETE without WHERE"),
            SqlStatementSplitter.findDestructiveReasons(
                "DELETE FROM users /*! WHERE id = 1 */;",
                SqlDialect.MYSQL,
            ),
        )
        assertEquals(
            setOf("DELETE without WHERE"),
            SqlStatementSplitter.findDestructiveReasons(
                "SELECT 1; /*! DELETE FROM users */",
                SqlDialect.MYSQL,
            ),
        )
    }

    @Test
    fun mysqlCursorUsesLiveModeWhileScriptUsesSessionLiteral() {
        val sql = "SET SESSION sql_mode = ''; SELECT 'a\\'; SELECT 2;"
        assertEquals(
            "SELECT 2",
            SqlStatementSplitter.statementAtCursor(sql, sql.lastIndex, SqlDialect.MYSQL, noBackslashEscapes = true)?.sql,
        )
        assertEquals(2, SqlStatementSplitter.split(sql, SqlDialect.MYSQL, noBackslashEscapes = true).size)
    }

    @Test
    fun mysqlDestructiveCheckIgnoresGlobalModeAndConfirmsUnknownSessionMode() {
        assertEquals(
            setOf("DELETE without WHERE"),
            SqlStatementSplitter.findDestructiveReasons(
                "SET GLOBAL sql_mode = ''; SELECT 'a\\'; DELETE FROM t;",
                SqlDialect.MYSQL,
                noBackslashEscapes = true,
            ),
        )
        assertEquals(
            setOf("an unverified session sql_mode change"),
            SqlStatementSplitter.findDestructiveReasons(
                "SET @@SESSION.sql_mode = CONCAT(@@sql_mode, ',NO_BACKSLASH_ESCAPES'); UPDATE t SET a = 'WHERE';",
                SqlDialect.MARIADB,
            ),
        )
    }

    @Test
    fun whileDoUpdateIsDestructiveButConflictDoUpdateIsNot() {
        assertEquals(
            setOf("UPDATE without WHERE"),
            SqlStatementSplitter.findDestructiveReasons(
                "DELIMITER //\nCREATE PROCEDURE p() BEGIN WHILE 1 DO UPDATE t SET a = 2; END WHILE; END //",
                SqlDialect.MYSQL,
            ),
        )
        assertEquals(
            emptySet<String>(),
            SqlStatementSplitter.findDestructiveReasons(
                "INSERT INTO t VALUES (1) ON CONFLICT (a) DO UPDATE SET a = 2;",
                SqlDialect.SQLITE,
            ),
        )
    }
}
