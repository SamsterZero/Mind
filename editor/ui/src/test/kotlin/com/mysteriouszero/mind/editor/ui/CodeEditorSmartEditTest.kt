package com.mysteriouszero.mind.editor.ui

import androidx.compose.ui.text.TextRange
import com.mysteriouszero.mind.editor.core.EditorPreferences
import org.junit.Assert.assertEquals
import org.junit.Test

class CodeEditorSmartEditTest {

    private val prefs = EditorPreferences()

    @Test
    fun `typing opening delimiter at collapsed caret auto-closes pair`() {
        val action = resolveSmartEditAction(
            originalText = "",
            originalSelection = TextRange(0),
            currentText = "(",
            origRange = TextRange(0),
            insertedRange = TextRange(0, 1),
            preferences = prefs,
        )
        assertEquals(SmartEditAction.AutoClose(insertAt = 1, closing = ')', cursorOffset = 1), action)
    }

    @Test
    fun `replacing selected text with opening delimiter does not auto-close`() {
        val action = resolveSmartEditAction(
            originalText = "hello",
            originalSelection = TextRange(0, 5),
            currentText = "(",
            origRange = TextRange(0, 5),
            insertedRange = TextRange(0, 1),
            preferences = prefs,
        )
        assertEquals(SmartEditAction.None, action)
    }

    @Test
    fun `deleting selected range before closing delimiter does not delete unselected delimiter`() {
        val action = resolveSmartEditAction(
            originalText = "()",
            originalSelection = TextRange(0, 1),
            currentText = ")",
            origRange = TextRange(0, 1),
            insertedRange = TextRange(0),
            preferences = prefs,
        )
        assertEquals(SmartEditAction.None, action)
    }

    @Test
    fun `backspace on collapsed caret between empty bracket pair deletes closing delimiter`() {
        val action = resolveSmartEditAction(
            originalText = "()",
            originalSelection = TextRange(1),
            currentText = ")",
            origRange = TextRange(0, 1),
            insertedRange = TextRange(0),
            preferences = prefs,
        )
        assertEquals(SmartEditAction.DeleteEmptyPair(deleteStart = 0, deleteEnd = 1), action)
    }
}
