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
}
