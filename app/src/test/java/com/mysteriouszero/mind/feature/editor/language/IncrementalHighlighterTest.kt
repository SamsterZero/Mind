package com.mysteriouszero.mind.feature.editor.language

import com.mysteriouszero.mind.editor.core.EditorController
import com.mysteriouszero.mind.editor.core.TextDocument
import com.mysteriouszero.mind.editor.core.TextEdit
import com.mysteriouszero.mind.editor.language.api.LexedLine
import com.mysteriouszero.mind.editor.language.api.LexerLineState
import com.mysteriouszero.mind.editor.language.api.LineLexer
import com.mysteriouszero.mind.editor.language.runtime.IncrementalHighlighter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IncrementalHighlighterTest {

    @Test
    fun `lexes SQLite keywords, functions, types, strings, numbers, comments, and parameters`() {
        val line = "SELECT COALESCE(id, 42), 'ok', :name FROM t -- end"
        val lexed = SqlLexer.lexLine(line)

        val nonWhitespace = lexed.tokens.filter { it.type != SqlTokenType.WHITESPACE }
        val types = nonWhitespace.map { it.type }
        assertTrue(SqlTokenType.KEYWORD in types)
        assertTrue(SqlTokenType.FUNCTION in types)
        assertTrue(SqlTokenType.NUMBER in types)
        assertTrue(SqlTokenType.STRING in types)
        assertTrue(SqlTokenType.PARAMETER in types)
        assertTrue(SqlTokenType.COMMENT in types)
    }

    @Test
    fun `multi-line block comment propagates and closes cleanly`() {
        val doc = TextDocument.fromString("/* start\nstill comment\nend */ SELECT 1;")
        val highlighter = IncrementalHighlighter(SqlLexer)
        highlighter.update(doc)

        assertEquals(listOf(SqlTokenType.COMMENT), highlighter.tokensForLine(0).map { it.type })
        assertEquals(listOf(SqlTokenType.COMMENT), highlighter.tokensForLine(1).map { it.type })

        val line2NonWs = highlighter.tokensForLine(2).filter { it.type != SqlTokenType.WHITESPACE }
        assertEquals(SqlTokenType.COMMENT, line2NonWs[0].type)
        assertEquals(SqlTokenType.KEYWORD, line2NonWs[1].type)
    }

    @Test
    fun `editing single line in 10000-line document re-lexes only 1 line`() {
        val largeSql = buildString(600_000) {
            for (i in 1..10_000) {
                append("SELECT id, name FROM users WHERE id = ")
                append(i)
                append(";\n")
            }
        }
        val controller = EditorController(largeSql)
        val highlighter = IncrementalHighlighter(SqlLexer)
        val initialStats = highlighter.update(controller.document)
        assertEquals(10_001, controller.document.lineCount)
        assertEquals(10_001, initialStats.linesRelexed)

        controller.replaceText(start = 0, end = 6, replacement = "UPDATE")
        val startNs = System.nanoTime()
        val editStats = highlighter.update(controller.document)
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0

        assertEquals(1, editStats.linesRelexed)
        assertEquals(10_001, editStats.totalLines)
        assertTrue("Incremental edit took too long: $elapsedMs ms", elapsedMs < 100.0)
    }

    @Test
    fun `editing single line in 1_7MB 30000-line document re-lexes only 1 line via update`() {
        val largeSql = buildString(1_800_000) {
            for (i in 1..30_000) {
                append("SELECT id, name FROM users WHERE id = ")
                append(i)
                append(" AND active = 1;\n")
            }
        }
        val highlighter = IncrementalHighlighter(SqlLexer)
        val initialDoc = TextDocument.fromString(largeSql)
        val initialStats = highlighter.update(initialDoc)
        assertEquals(30_001, initialStats.linesRelexed)

        val editedDoc = initialDoc.applyEdit(TextEdit(0, 6, "UPDATE"))
        val startNs = System.nanoTime()
        val editStats = highlighter.update(editedDoc)
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0

        assertEquals(1, editStats.linesRelexed)
        assertEquals(30_001, editStats.totalLines)
        assertTrue("1.7MB incremental update took too long: $elapsedMs ms", elapsedMs < 50.0)
    }

    @Test
    fun `incremental highlighter supports pluggable custom LineLexer`() {
        val customLexer = object : LineLexer {
            override val languageId: String = "custom-kv"
            override fun lexLine(line: CharSequence, initialState: LexerLineState): LexedLine =
                LexedLine(
                    initialState,
                    LexerLineState.NORMAL,
                    listOf(SqlToken(0, line.length, SqlTokenType.FUNCTION)),
                )
        }
        val highlighter = IncrementalHighlighter(customLexer)
        val doc = TextDocument.fromString("GET user:1")
        val stats = highlighter.update(doc)
        assertEquals(1, stats.linesRelexed)
        assertEquals(listOf(SqlTokenType.FUNCTION), highlighter.tokensForLine(0).map { it.type })
    }
}
