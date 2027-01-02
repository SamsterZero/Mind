package com.mysteriouszero.mind.editor.core

import org.junit.Assert.assertEquals
import org.junit.Test

class EditorControllerTest {

    @Test
    fun `indent and outdent selected lines`() {
        val controller = EditorController("SELECT *\nFROM users;")
        controller.execute(EditorCommand.SELECT_ALL)
        controller.execute(EditorCommand.INDENT)
        assertEquals("    SELECT *\n    FROM users;", controller.document.text)

        controller.execute(EditorCommand.OUTDENT)
        assertEquals("SELECT *\nFROM users;", controller.document.text)
    }

    @Test
    fun `toggle line comment adds and removes sql comments`() {
        val controller = EditorController("SELECT 1;\nSELECT 2;")
        controller.execute(EditorCommand.SELECT_ALL)
        controller.execute(EditorCommand.TOGGLE_LINE_COMMENT)
        assertEquals("-- SELECT 1;\n-- SELECT 2;", controller.document.text)

        controller.execute(EditorCommand.TOGGLE_LINE_COMMENT)
        assertEquals("SELECT 1;\nSELECT 2;", controller.document.text)
    }

    @Test
    fun `duplicate current line`() {
        val controller = EditorController("SELECT 1;")
        controller.setSelection(TextSelection(3))
        controller.execute(EditorCommand.DUPLICATE_LINE)
        assertEquals("SELECT 1;\nSELECT 1;", controller.document.text)
    }

    @Test
    fun `backspace deletes full surrogate pair for emoji`() {
        val controller = EditorController("SELECT '😀'")
        controller.setSelection(TextSelection(controller.document.length - 1)) // right after emoji
        controller.backspace()
        assertEquals("SELECT ''", controller.document.text)
    }

    @Test
    fun `unchanged replacement still updates caret position`() {
        val controller = EditorController("abc")
        controller.setSelection(TextSelection(0))
        controller.replaceText(0, 3, "abc")
        assertEquals(TextSelection(3), controller.selection)
    }

    @Test
    fun `indent outdent and toggle comment ignore trailing line at column zero`() {
        val controller = EditorController("SELECT 1;\nFROM t;")
        // Selection [0, 10) covers "SELECT 1;\n" and ends at column 0 of "FROM t;"
        controller.setSelection(TextSelection(0, 10))
        controller.execute(EditorCommand.INDENT)
        assertEquals("    SELECT 1;\nFROM t;", controller.document.text)

        controller.setSelection(TextSelection(0, 14))
        controller.execute(EditorCommand.OUTDENT)
        assertEquals("SELECT 1;\nFROM t;", controller.document.text)

        controller.setSelection(TextSelection(0, 10))
        controller.execute(EditorCommand.TOGGLE_LINE_COMMENT)
        assertEquals("-- SELECT 1;\nFROM t;", controller.document.text)
    }

    @Test
    fun `unrecorded edit before undo entry rebases offsets and preserves unrecorded text`() {
        val controller = EditorController("hello world")
        controller.setSelection(TextSelection(11))
        controller.insertAtCursor("!")
        assertEquals("hello world!", controller.document.text)

        // Unrecorded prefix insertion
        controller.replaceText(0, 0, "-- ", recordUndo = false)
        assertEquals("-- hello world!", controller.document.text)

        // Undo should remove "!" at shifted offset 14 and preserve "-- "
        controller.undo()
        assertEquals("-- hello world", controller.document.text)
    }

    @Test
    fun `alt modifier prevents matching non-alt keybinding`() {
        val undoChord = KeyChord("Z", ctrlOrMeta = true, alt = false)
        val altUndoChord = KeyChord("Z", ctrlOrMeta = true, alt = true)
        assertEquals(EditorCommand.UNDO, DefaultKeyBindings.resolve(undoChord))
        assertEquals(null, DefaultKeyBindings.resolve(altUndoChord))
    }
}
