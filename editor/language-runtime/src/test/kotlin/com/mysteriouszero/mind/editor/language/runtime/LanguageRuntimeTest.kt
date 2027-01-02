package com.mysteriouszero.mind.editor.language.runtime

import com.mysteriouszero.mind.editor.core.TextDocument
import com.mysteriouszero.mind.editor.language.api.LanguageProvider
import com.mysteriouszero.mind.editor.language.api.LexToken
import com.mysteriouszero.mind.editor.language.api.LexedLine
import com.mysteriouszero.mind.editor.language.api.LexerLineState
import com.mysteriouszero.mind.editor.language.api.LineLexer
import com.mysteriouszero.mind.editor.language.api.TokenType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LanguageRuntimeTest {

    private val wordLexer = object : LineLexer {
        override val languageId: String = "mock-lang"
        override fun lexLine(line: CharSequence, initialState: LexerLineState): LexedLine {
            val tokens = if (line.isEmpty()) emptyList() else listOf(LexToken(0, line.length, TokenType.KEYWORD))
            return LexedLine(initialState, LexerLineState.NORMAL, tokens)
        }
    }

    private val mockProvider = object : LanguageProvider {
        override val languageId: String = "mock-lang"
        override val lexer: LineLexer = wordLexer
    }

    @Test
    fun `plain-text mode without language providers works safely with zero tokens`() {
        val session = LanguageSession()
        assertNull(session.activeProvider)
        assertNull(session.lexer)
        assertNull(session.intelligence)

        val doc1 = TextDocument.fromString("hello world\nplain text")
        val snap1 = session.refresh(doc1, revision = 1L)
        assertEquals(0, snap1.stats.linesRelexed)
        assertEquals(2, snap1.stats.totalLines)
        assertTrue(snap1.tokensInRange(0, doc1.length).isEmpty())

        val doc2 = TextDocument.fromString("hello world\nedited plain text\nline 3")
        val snap2 = session.refresh(doc2, revision = 2L)
        assertEquals(0, snap2.stats.linesRelexed)
        assertEquals(3, snap2.stats.totalLines)
        assertTrue(snap2.tokensInRange(0, doc2.length).isEmpty())
    }

    @Test
    fun `unregistered languageId falls back to plain-text mode`() {
        val registry = LanguageRegistry(listOf(mockProvider))
        val session = LanguageSession(registry, initialLanguageId = "unknown-lang")
        assertNull(session.activeProvider)

        val doc = TextDocument.fromString("SELECT 1")
        val snap = session.refresh(doc, revision = 1L)
        assertEquals(0, snap.stats.linesRelexed)
        assertTrue(snap.tokensInRange(0, doc.length).isEmpty())
    }

    @Test
    fun `registry resolves provider and switching back to plain-text clears tokens`() {
        val registry = LanguageRegistry()
        registry.register(mockProvider)

        val session = LanguageSession(registry)
        val doc = TextDocument.fromString("alpha\nbeta")

        session.setLanguage("mock-lang", doc)
        val highlighted = session.refresh(doc, revision = 1L)
        assertEquals(listOf(TokenType.KEYWORD, TokenType.KEYWORD), highlighted.tokensInRange(0, doc.length).map { it.type })

        session.setLanguage(null, doc)
        val plain = session.refresh(doc, revision = 2L)
        assertNull(session.activeProvider)
        assertTrue(plain.tokensInRange(0, doc.length).isEmpty())
    }

    @Test
    fun `setLexer replaces instance with same languageId and skips invalidation for identical instance`() {
        val secondLexerSameId = object : LineLexer {
            override val languageId: String = "mock-lang"
            override fun lexLine(line: CharSequence, initialState: LexerLineState): LexedLine {
                val tokens = if (line.isEmpty()) emptyList() else listOf(LexToken(0, line.length, TokenType.STRING))
                return LexedLine(initialState, LexerLineState.NORMAL, tokens)
            }
        }

        val doc = TextDocument.fromString("alpha\nbeta")
        val highlighter = IncrementalHighlighter(wordLexer)
        highlighter.update(doc)
        assertEquals(listOf(TokenType.KEYWORD), highlighter.tokensForLine(0).map { it.type })

        // Supplying the same lexer instance again must not invalidate cache
        assertNull(highlighter.setLexer(wordLexer, doc))
        assertEquals(listOf(TokenType.KEYWORD), highlighter.tokensForLine(0).map { it.type })

        // Supplying a different lexer instance with the same languageId must invalidate and re-lex
        val stats = highlighter.setLexer(secondLexerSameId, doc)
        assertEquals(2, stats?.linesRelexed)
        assertEquals(listOf(TokenType.STRING), highlighter.tokensForLine(0).map { it.type })
    }
}
