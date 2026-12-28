package com.mysteriouszero.mind.feature.editor.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.mysteriouszero.mind.core.designsystem.MindTheme
import org.junit.Rule
import org.junit.Test

class SqlEditorTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun sqlWorkspace_hidesEditingToolbarWhenKeyboardIsClosed() {
        composeRule.setContent {
            MindTheme {
                SqlWorkspace(isImeVisible = false)
            }
        }

        composeRule.onNodeWithText("Mind").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Run query").assertIsDisplayed()
        composeRule.onNodeWithText("Tab").assertDoesNotExist()
        composeRule.onNodeWithText("Comment").assertDoesNotExist()
        composeRule.onNodeWithText("Undo").assertDoesNotExist()
    }

    @Test
    fun sqlWorkspace_showsEditingToolbarWhenKeyboardIsVisible_andActionsWork() {
        var imeVisible by mutableStateOf(true)
        composeRule.setContent {
            MindTheme {
                SqlWorkspace(isImeVisible = imeVisible)
            }
        }

        composeRule.onNodeWithText("Tab").assertIsDisplayed()
        composeRule.onNodeWithText("Comment").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Find and replace").performClick()
        composeRule.onNodeWithText("0/0").assertIsDisplayed()

        // Switching to benchmark tab while keyboard is visible keeps toolbar visible
        composeRule.onNodeWithText("5k Lines").performClick()
        composeRule.onNodeWithText("Exit 5k").assertIsDisplayed()

        // Dismissing keyboard hides the editing toolbar
        imeVisible = false
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Tab").assertDoesNotExist()
        composeRule.onNodeWithText("Comment").assertDoesNotExist()

        // Reopening keyboard shows the editing toolbar again
        imeVisible = true
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Exit 5k").assertIsDisplayed()
    }
}
