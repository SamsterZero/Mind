package com.mysteriouszero.mind.editor.core

import org.junit.Assert.assertEquals
import org.junit.Test

class EditorBufferOpsTest {

    @Test
    fun `toggleLineComment preserves leading indentation on single and multi-line selections`() {
        val indented = "    SELECT 1;\n        FROM t;"
        val commented = EditorBufferOps.toggleLineComment(indented, 0, indented.length)
        val afterComment = commented.edit!!.let {
            indented.replaceRange(it.start, it.end, it.replacement)
        }
        assertEquals("    -- SELECT 1;\n        -- FROM t;", afterComment)

        val uncommented = EditorBufferOps.toggleLineComment(afterComment, 0, afterComment.length)
        val afterUncomment = uncommented.edit!!.let {
            afterComment.replaceRange(it.start, it.end, it.replacement)
        }
        assertEquals(indented, afterUncomment)
    }

    @Test
    fun `toggleLineComment skips blank lines when non-blank lines are present`() {
        val sql = "SELECT 1;\n\n    FROM t;"
        val commented = EditorBufferOps.toggleLineComment(sql, 0, sql.length)
        val afterComment = commented.edit!!.let {
            sql.replaceRange(it.start, it.end, it.replacement)
        }
        assertEquals("-- SELECT 1;\n\n    -- FROM t;", afterComment)

        val uncommented = EditorBufferOps.toggleLineComment(afterComment, 0, afterComment.length)
        val afterUncomment = uncommented.edit!!.let {
            afterComment.replaceRange(it.start, it.end, it.replacement)
        }
        assertEquals(sql, afterUncomment)
    }

    @Test
    fun `toggleLineComment comments mixed commented and uncommented lines then uncomments all`() {
        val sql = "-- SELECT 1;\nFROM t;"
        val commented = EditorBufferOps.toggleLineComment(sql, 0, sql.length)
        val afterComment = commented.edit!!.let {
            sql.replaceRange(it.start, it.end, it.replacement)
        }
        assertEquals("-- -- SELECT 1;\n-- FROM t;", afterComment)
    }

    @Test
    fun `toggleLineComment handles single blank line`() {
        val sql = "  "
        val commented = EditorBufferOps.toggleLineComment(sql, 2, 2)
        val afterComment = commented.edit!!.let {
            sql.replaceRange(it.start, it.end, it.replacement)
        }
        assertEquals("  -- ", afterComment)
        assertEquals(TextSelection(5), commented.newSelection)
    }

    @Test
    fun `indent and outdent respect tabSize and useSpaces preferences`() {
        val prefs = EditorPreferences(tabSize = 2, useSpaces = false)
        val sql = "SELECT 1;\nFROM t;"
        val indented = EditorBufferOps.indent(sql, 0, sql.length, prefs)
        val afterIndent = indented.edit!!.let {
            sql.replaceRange(it.start, it.end, it.replacement)
        }
        assertEquals("\tSELECT 1;\n\tFROM t;", afterIndent)

        val outdented = EditorBufferOps.outdent(afterIndent, 0, afterIndent.length, prefs)
        val afterOutdent = outdented.edit!!.let {
            afterIndent.replaceRange(it.start, it.end, it.replacement)
        }
        assertEquals(sql, afterOutdent)
    }
}
