package com.mysteriouszero.mind.feature.database.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mysteriouszero.mind.core.designsystem.MindTheme
import com.mysteriouszero.mind.feature.database.domain.RecentConnection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WelcomeScreenInstrumentedTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun welcomeScreenDisplaysMindIconActionsAndRecentConnections() {
        var createdFileName: String? = null
        var openedFile = false
        var openedMemory = false
        var openedRecent: RecentConnection? = null
        var removedRecentId: String? = null

        val recents = listOf(
            RecentConnection(
                id = "r1",
                displayName = "sales_2026.db",
                uriString = "content://com.android.externalstorage.documents/document/sales_2026.db",
                engineId = "sqlite",
                lastOpenedMillis = 1000L,
            ),
        )

        composeRule.setContent {
            MindTheme {
                WelcomeScreen(
                    recentConnections = recents,
                    connectionError = null,
                    onCreateNewDatabase = { createdFileName = it },
                    onOpenDatabaseFile = { openedFile = true },
                    onOpenInMemory = { openedMemory = true },
                    onOpenRecent = { openedRecent = it },
                    onRemoveRecent = { removedRecentId = it },
                    onContinueWithoutDb = {},
                    onDismissError = {},
                )
            }
        }

        composeRule.onNodeWithContentDescription("Mind icon").assertIsDisplayed()
        composeRule.onNodeWithText("Welcome to Mind").assertIsDisplayed()
        composeRule.onNodeWithText("sales_2026.db").assertIsDisplayed()

        // Create New Database -> file name dialog -> normalized .db extension
        composeRule.onNodeWithText("Create New Database").performClick()
        composeRule.onNodeWithText("database.db").performTextReplacement("analytics")
        composeRule.onNodeWithText("Choose location").performClick()
        assertEquals("analytics.db", createdFileName)

        // Open Database File
        composeRule.onNodeWithText("Open Database File").performClick()
        assertTrue(openedFile)

        // In-Memory Scratchpad
        composeRule.onNodeWithText("In-Memory Scratchpad (:memory:)").performClick()
        assertTrue(openedMemory)

        // Recent connection click & remove
        composeRule.onNodeWithText("sales_2026.db").performClick()
        assertEquals("r1", openedRecent?.id)

        composeRule.onNodeWithContentDescription("Remove sales_2026.db").performClick()
        assertEquals("r1", removedRecentId)
    }
}
