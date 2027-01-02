package com.mysteriouszero.mind.editor.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase1EditorFeaturesTest {

    @Test
    fun `findAll, findNextIndex, findPreviousIndex, and replaceAll work with case sensitivity`() {
        val sql = "SELECT id, select_count FROM users WHERE ID = 1;"
        val insensitive = FindReplaceEngine.findAll(sql, "select", matchCase = false)
        assertEquals(2, insensitive.size)
        assertEquals(SearchMatch(0, 6), insensitive[0])

        val sensitive = FindReplaceEngine.findAll(sql, "select", matchCase = true)
        assertEquals(1, sensitive.size)
        assertEquals(SearchMatch(11, 17), sensitive[0])

        assertEquals(1, FindReplaceEngine.findNextIndex(insensitive, 1))
        assertEquals(0, FindReplaceEngine.findNextIndex(insensitive, 20)) // wraps around
        assertEquals(0, FindReplaceEngine.findPreviousIndex(insensitive, 11))
        assertEquals(1, FindReplaceEngine.findPreviousIndex(insensitive, 0)) // wraps around

        val (replaced, count) = FindReplaceEngine.replaceAll(sql, "id", "user_id", matchCase = false)
        assertEquals(2, count)
        assertEquals("SELECT user_id, select_count FROM users WHERE user_id = 1;", replaced)
    }

    @Test
    fun `smart edit helper computes leading indent, pairs, and word or line selection`() {
        val sql = "    SELECT name\nFROM users;"
        assertEquals("    ", SmartEditHelper.leadingIndentAt(sql, 15))
        assertEquals(')', SmartEditHelper.matchingCloseFor('('))
        assertTrue(SmartEditHelper.isAutoPair('\'', '\''))
        assertFalse(SmartEditHelper.isAutoPair('(', ']'))

        val wordSel = SmartEditHelper.selectWordRange(sql, 6) // inside "SELECT"
        assertEquals("SELECT", sql.substring(wordSel.start, wordSel.end))

        val doc = TextDocument.fromString(sql)
        val lineSel = SmartEditHelper.selectLineRange(doc, 6)
        assertEquals("    SELECT name\n", sql.substring(lineSel.start, lineSel.end))
    }

    @Test
    fun `editor preferences formats spaces or tabs`() {
        assertEquals("  ", EditorPreferences(tabSize = 2, useSpaces = true).indentUnit())
        assertEquals("\t", EditorPreferences(tabSize = 4, useSpaces = false).indentUnit())
    }

    @Test
    fun `editor controller executes SELECT_WORD and SELECT_LINE`() {
        val controller = EditorController("SELECT name\nFROM users;")
        controller.setSelection(TextSelection(8)) // inside "name"
        assertTrue(controller.execute(EditorCommand.SELECT_WORD))
        assertEquals(TextSelection(7, 11), controller.selection)

        assertTrue(controller.execute(EditorCommand.SELECT_LINE))
        assertEquals(TextSelection(0, 12), controller.selection)
    }

    @Test
    fun `find and replace handles empty inputs, overlapping matches, and unicode length changes`() {
        assertEquals(emptyList<SearchMatch>(), FindReplaceEngine.findAll("", "a"))
        assertEquals(emptyList<SearchMatch>(), FindReplaceEngine.findAll("SELECT 1;", ""))

        val overlapping = FindReplaceEngine.findAll("aaa", "aa")
        assertEquals(listOf(SearchMatch(0, 2)), overlapping)

        val unicodeSql = "SELECT '😀', 'café';"
        val (replaced, count) = FindReplaceEngine.replaceAll(unicodeSql, "café", "espresso_bar")
        assertEquals(1, count)
        assertEquals("SELECT '😀', 'espresso_bar';", replaced)
    }

    @Test
    fun `shouldAutoClose avoids pairing quotes inside words and brackets before identifiers`() {
        assertFalse(SmartEditHelper.shouldAutoClose("it'", 2, '\''))
        assertTrue(SmartEditHelper.shouldAutoClose("WHERE x = '", 10, '\''))
        assertFalse(SmartEditHelper.shouldAutoClose("(abc", 0, '('))
        assertTrue(SmartEditHelper.shouldAutoClose("COUNT(", 5, '('))
        assertTrue(SmartEditHelper.shouldAutoClose("SELECT [", 7, '['))
        assertTrue(SmartEditHelper.shouldAutoClose("SELECT {", 7, '{'))
        assertEquals('}', SmartEditHelper.matchingCloseFor('{'))
        assertEquals("        ", SmartEditHelper.newlineIndentAt("    SELECT (", 12))
        assertEquals("    ", SmartEditHelper.newlineIndentAt("    SELECT 1", 12))
    }
}
