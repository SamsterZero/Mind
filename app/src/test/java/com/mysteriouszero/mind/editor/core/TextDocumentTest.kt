package com.mysteriouszero.mind.editor.core

import org.junit.Assert.assertEquals
import org.junit.Test

class TextDocumentTest {

    @Test
    fun `empty document has one empty line`() {
        val doc = TextDocument.Empty
        assertEquals(0, doc.length)
        assertEquals(1, doc.lineCount)
        assertEquals("", doc.lineText(0))
        assertEquals(TextPosition(0, 0), doc.offsetToPosition(0))
    }

    @Test
    fun `offsetToPosition and positionToOffset round-trip across multiple lines`() {
        val doc = TextDocument.fromString("SELECT *\nFROM users\nWHERE id = 1;")
        assertEquals(3, doc.lineCount)
        assertEquals("SELECT *", doc.lineText(0))
        assertEquals("FROM users", doc.lineText(1))
        assertEquals("WHERE id = 1;", doc.lineText(2))

        assertEquals(TextPosition(1, 5), doc.offsetToPosition(14))
        assertEquals(14, doc.positionToOffset(1, 5))

        // Column past line end clamps to line end
        assertEquals(doc.lineEndOffset(0), doc.positionToOffset(0, 999))
    }

    @Test
    fun `applyEdit updates text and line index`() {
        val doc = TextDocument.fromString("SELECT 1;")
        val edited = doc.applyEdit(TextEdit(7, 8, "42\n-- done"))
        assertEquals("SELECT 42\n-- done;", edited.text)
        assertEquals(2, edited.lineCount)
        assertEquals("SELECT 42", edited.lineText(0))
        assertEquals("-- done;", edited.lineText(1))
    }
}
