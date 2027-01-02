package com.mysteriouszero.mind.feature.editor.ui

import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.text.TextRange
import com.mysteriouszero.mind.editor.language.api.CompletionKind
import com.mysteriouszero.mind.editor.language.api.TokenType
import com.mysteriouszero.mind.feature.editor.data.DocumentDraftRepository
import java.nio.file.Files
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorSessionInitTest {

    @Test
    fun `EditorSession initializes highlighting flow without NPE and switches language modes`() = runBlocking {
        val tempDir = Files.createTempDirectory("mind_editor_session_init").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val repo = DocumentDraftRepository(tempDir, Dispatchers.Unconfined)
            val session = EditorSession(
                draftRepository = repo,
                defaultDispatcher = Dispatchers.Unconfined,
                ioDispatcher = Dispatchers.Unconfined,
                scope = scope,
            )
            yield()

            assertTrue(session.isSqlLanguageMode.value)
            assertTrue(session.highlightSnapshot.value.revision > 0L)
            val initialTokens = session.highlightSnapshot.value.tokensInRange(
                0,
                session.highlightSnapshot.value.document.length,
            )
            assertTrue("Expected SQL syntax tokens after init", initialTokens.isNotEmpty())

            // SQLite uses "sql-sqlite" as defaultQueryLanguage; must stay in SQL mode
            session.setDialectEngine(engineId = "sqlite", queryLanguage = "sql-sqlite")
            yield()
            assertTrue(session.isSqlLanguageMode.value)
            assertTrue(
                session.highlightSnapshot.value.tokensInRange(
                    0,
                    session.highlightSnapshot.value.document.length,
                ).isNotEmpty(),
            )

            val revBeforeSwitch = session.highlightSnapshot.value.revision
            session.setDialectEngine(engineId = "redis", queryLanguage = "command")
            yield()
            assertFalse(session.isSqlLanguageMode.value)
            assertTrue(session.highlightSnapshot.value.revision > revBeforeSwitch)
            assertTrue(
                session.highlightSnapshot.value.tokensInRange(
                    0,
                    session.highlightSnapshot.value.document.length,
                ).isEmpty(),
            )

            val revAfterNonSql = session.highlightSnapshot.value.revision
            session.setDialectEngine(engineId = "sqlite", queryLanguage = "sql-sqlite")
            yield()
            assertTrue(session.isSqlLanguageMode.value)
            assertTrue(session.highlightSnapshot.value.revision > revAfterNonSql)
            assertTrue(
                session.highlightSnapshot.value.tokensInRange(
                    0,
                    session.highlightSnapshot.value.document.length,
                ).isNotEmpty(),
            )
        } finally {
            scope.cancel()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `switching from non-SQL back to SQL recomputes diagnostics without text edit`() = runBlocking {
        val tempDir = Files.createTempDirectory("mind_editor_session_diag").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val repo = DocumentDraftRepository(tempDir, Dispatchers.Unconfined)
            val session = EditorSession(
                draftRepository = repo,
                defaultDispatcher = Dispatchers.Unconfined,
                ioDispatcher = Dispatchers.Unconfined,
                scope = scope,
            )
            yield()

            session.activeState.edit {
                replace(0, length, "SELECT (1")
                selection = TextRange(9)
            }
            Snapshot.sendApplyNotifications()
            delay(320)
            assertTrue("Expected unclosed bracket diagnostic in SQL mode", session.diagnostics.value.isNotEmpty())

            session.setDialectEngine(engineId = "mongodb", queryLanguage = "json")
            yield()
            assertTrue("Expected diagnostics cleared in JSON mode", session.diagnostics.value.isEmpty())

            session.setDialectEngine(engineId = "sqlite", queryLanguage = "sql-sqlite")
            delay(320)
            assertTrue(
                "Expected diagnostics recomputed when returning to SQL mode without text edit",
                session.diagnostics.value.isNotEmpty(),
            )
        } finally {
            scope.cancel()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `SQLite and PostgreSQL highlight keywords strings comments numbers and identifiers`() = runBlocking {
        val tempDir = Files.createTempDirectory("mind_editor_session_hl").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val repo = DocumentDraftRepository(tempDir, Dispatchers.Unconfined)
            val session = EditorSession(
                draftRepository = repo,
                defaultDispatcher = Dispatchers.Unconfined,
                ioDispatcher = Dispatchers.Unconfined,
                scope = scope,
            )
            yield()

            val sampleSql = "SELECT users.id, 'alice', 42 FROM users -- note"
            session.activeState.edit {
                replace(0, length, sampleSql)
                selection = TextRange(sampleSql.length)
            }
            Snapshot.sendApplyNotifications()

            for (pair in listOf("sqlite" to "sql-sqlite", "postgres" to "sql")) {
                session.setDialectEngine(engineId = pair.first, queryLanguage = pair.second)
                yield()
                val tokens = session.highlightSnapshot.value.tokensInRange(0, sampleSql.length)
                val types = tokens.map { it.type }.toSet()
                assertTrue("Expected KEYWORD in ${pair.first}", TokenType.KEYWORD in types)
                assertTrue("Expected IDENTIFIER in ${pair.first}", TokenType.IDENTIFIER in types)
                assertTrue("Expected STRING in ${pair.first}", TokenType.STRING in types)
                assertTrue("Expected NUMBER in ${pair.first}", TokenType.NUMBER in types)
                assertTrue("Expected COMMENT in ${pair.first}", TokenType.COMMENT in types)
            }
        } finally {
            scope.cancel()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `autocomplete triggers while typing filters schema and dialects and applies completion`() = runBlocking {
        val tempDir = Files.createTempDirectory("mind_editor_session_ac").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val repo = DocumentDraftRepository(tempDir, Dispatchers.Unconfined)
            val session = EditorSession(
                draftRepository = repo,
                defaultDispatcher = Dispatchers.Unconfined,
                ioDispatcher = Dispatchers.Unconfined,
                scope = scope,
            )
            yield()

            session.setDialectEngine(engineId = "sqlite", queryLanguage = "sql-sqlite")
            session.updateSchemaCompletion(
                tables = listOf("users", "orders"),
                views = listOf("active_users"),
                columnsByObject = mapOf("users" to listOf("id", "email")),
            )

            session.activeState.edit {
                replace(0, length, "sel")
                selection = TextRange(3)
            }
            Snapshot.sendApplyNotifications()
            delay(150)
            assertTrue(
                "Expected SELECT completion for SQLite, got: ${session.completionItems.value}",
                session.completionItems.value.any { it.label == "SELECT" && it.kind == CompletionKind.KEYWORD },
            )

            session.activeState.edit {
                replace(0, length, "SELECT * FROM us")
                selection = TextRange("SELECT * FROM us".length)
            }
            Snapshot.sendApplyNotifications()
            delay(150)
            val usersItem = session.completionItems.value.firstOrNull { it.label == "users" }
            assertTrue("Expected schema table 'users' in completions", usersItem != null)

            session.applyCompletion(usersItem!!)
            assertEquals("SELECT * FROM users", session.activeState.text.toString())

            // Switching to PostgreSQL exposes PostgreSQL-specific keywords such as ILIKE
            session.setDialectEngine(engineId = "postgres", queryLanguage = "sql")
            session.activeState.edit {
                replace(0, length, "SELECT * FROM users WHERE email ili")
                selection = TextRange("SELECT * FROM users WHERE email ili".length)
            }
            Snapshot.sendApplyNotifications()
            delay(150)
            assertTrue(
                "Expected PostgreSQL ILIKE completion",
                session.completionItems.value.any { it.label == "ILIKE" },
            )
        } finally {
            scope.cancel()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `SQL dialects isolate keywords types comments and identifiers without mixing`() {
        val sqliteLexer = com.mysteriouszero.mind.feature.editor.language.SqlLexer.forDialect(
            com.mysteriouszero.mind.feature.editor.language.SqlDialectProfile.SQLITE,
        )
        val mysqlLexer = com.mysteriouszero.mind.feature.editor.language.SqlLexer.forDialect(
            com.mysteriouszero.mind.feature.editor.language.SqlDialectProfile.MYSQL,
        )
        val pgLexer = com.mysteriouszero.mind.feature.editor.language.SqlLexer.forDialect(
            com.mysteriouszero.mind.feature.editor.language.SqlDialectProfile.POSTGRESQL,
        )

        // PostgreSQL ILIKE and JSONB are not SQLite keywords/types
        val pgLine = "SELECT ILIKE JSONB"
        val pgTokens = pgLexer.lexLine(pgLine).tokens.filter { it.type != TokenType.WHITESPACE }
        assertEquals(listOf(TokenType.KEYWORD, TokenType.KEYWORD, TokenType.TYPE), pgTokens.map { it.type })

        val sqliteOnPg = sqliteLexer.lexLine(pgLine).tokens.filter { it.type != TokenType.WHITESPACE }
        assertEquals(listOf(TokenType.KEYWORD, TokenType.IDENTIFIER, TokenType.IDENTIFIER), sqliteOnPg.map { it.type })

        // MySQL SHOW and TINYTEXT and # comment are MySQL-specific
        val mysqlLine = "SHOW TINYTEXT # note"
        val mysqlTokens = mysqlLexer.lexLine(mysqlLine).tokens.filter { it.type != TokenType.WHITESPACE }
        assertEquals(listOf(TokenType.KEYWORD, TokenType.TYPE, TokenType.COMMENT), mysqlTokens.map { it.type })

        val sqliteOnMysql = sqliteLexer.lexLine("SHOW TINYTEXT").tokens.filter { it.type != TokenType.WHITESPACE }
        assertEquals(listOf(TokenType.IDENTIFIER, TokenType.IDENTIFIER), sqliteOnMysql.map { it.type })

        // SQLite PRAGMA and [col] bracket identifier do not apply to PostgreSQL
        val sqliteBracket = sqliteLexer.lexLine("PRAGMA [user_id]").tokens.filter { it.type != TokenType.WHITESPACE }
        assertEquals(listOf(TokenType.KEYWORD, TokenType.IDENTIFIER), sqliteBracket.map { it.type })

        val pgBracket = pgLexer.lexLine("PRAGMA [user_id]").tokens.filter { it.type != TokenType.WHITESPACE }
        assertEquals(
            listOf(TokenType.IDENTIFIER, TokenType.PUNCTUATION, TokenType.IDENTIFIER, TokenType.PUNCTUATION),
            pgBracket.map { it.type },
        )

        // ClickHouse PREWHERE and UInt64 are ClickHouse-specific, not SQLite
        val chLexer = com.mysteriouszero.mind.feature.editor.language.SqlLexer.forDialect(
            com.mysteriouszero.mind.feature.editor.language.SqlDialectProfile.CLICKHOUSE,
        )
        val chTokens = chLexer.lexLine("PREWHERE UInt64").tokens.filter { it.type != TokenType.WHITESPACE }
        assertEquals(listOf(TokenType.KEYWORD, TokenType.TYPE), chTokens.map { it.type })

        val sqliteOnCh = sqliteLexer.lexLine("PREWHERE UInt64").tokens.filter { it.type != TokenType.WHITESPACE }
        assertEquals(listOf(TokenType.IDENTIFIER, TokenType.IDENTIFIER), sqliteOnCh.map { it.type })
    }
}
