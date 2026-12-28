package com.mysteriouszero.mind.feature.editor.ui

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
    fun sqlWorkspace_rendersToolbarAndRunAction() {
        composeRule.setContent {
            MindTheme {
                SqlWorkspace()
            }
        }

        composeRule.onNodeWithText("Mind").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Run query").assertIsDisplayed()
        composeRule.onNodeWithText("Tab").assertIsDisplayed()
        composeRule.onNodeWithText("Comment").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Find and replace").performClick()
        composeRule.onNodeWithText("0/0").assertIsDisplayed()
        composeRule.onNodeWithText("5k Lines").performClick()
        composeRule.onNodeWithText("Exit 5k").assertIsDisplayed()
    }
}
