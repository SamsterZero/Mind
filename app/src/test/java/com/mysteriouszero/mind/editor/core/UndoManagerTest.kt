package com.mysteriouszero.mind.editor.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UndoManagerTest {

    @Test
    fun `consecutive character inserts coalesce within time window`() {
        var now = 1000L
        val controller = EditorController(clockMs = { now })

        controller.insertAtCursor("S")
        now += 100
        controller.insertAtCursor("E")
        now += 100
        controller.insertAtCursor("L")

        assertEquals("SEL", controller.document.text)
        assertTrue(controller.undo())
        assertEquals("", controller.document.text)
        assertFalse(controller.canUndo)

        assertTrue(controller.redo())
        assertEquals("SEL", controller.document.text)
    }

    @Test
    fun `whitespace or time gap breaks coalescing`() {
        var now = 1000L
        val controller = EditorController(clockMs = { now })

        controller.insertAtCursor("SELECT")
        now += 100
        controller.insertAtCursor(" ")
        now += 100
        controller.insertAtCursor("1")

        assertEquals("SELECT 1", controller.document.text)
        assertTrue(controller.undo())
        assertEquals("SELECT ", controller.document.text)
        assertTrue(controller.undo())
        assertEquals("SELECT", controller.document.text)
    }

    @Test
    fun `allowCoalesce false acts as a barrier for subsequent edits`() {
        var now = 1000L
        val controller = EditorController(clockMs = { now })

        controller.replaceText(0, 0, "A", allowCoalesce = false)
        now += 50
        controller.insertAtCursor("B")

        assertEquals("AB", controller.document.text)
        assertTrue(controller.undo())
        assertEquals("A", controller.document.text)
        assertTrue(controller.undo())
        assertEquals("", controller.document.text)
    }
}
