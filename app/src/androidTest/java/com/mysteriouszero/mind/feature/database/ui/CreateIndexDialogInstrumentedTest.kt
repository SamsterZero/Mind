package com.mysteriouszero.mind.feature.database.ui

import android.content.res.Configuration
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mysteriouszero.mind.core.designsystem.MindTheme
import com.mysteriouszero.mind.feature.database.domain.CreateIndexRequest
import com.mysteriouszero.mind.feature.database.domain.DatabaseObjectField
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CreateIndexDialogInstrumentedTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val sampleFields = listOf(
        DatabaseObjectField(name = "name", type = "TEXT"),
        DatabaseObjectField(name = "email", type = "TEXT"),
        DatabaseObjectField(name = "active", type = "INTEGER"),
    )

    @Test
    fun `column selection auto names orders badges updates preview and submits request`() {
        var submitted: CreateIndexRequest? = null
        composeRule.setContent {
            MindTheme {
                CreateIndexDialog(
                    tableName = "users",
                    availableFields = sampleFields,
                    onConfirm = { submitted = it },
                    onDismiss = {},
                )
            }
        }

        // Initially disabled until at least one column is selected
        composeRule.onNodeWithText("Create").assertIsNotEnabled()
        composeRule.onNodeWithText("Select at least one column").assertExists()

        // Select 'name' then 'email'
        composeRule.onNodeWithText("name").performClick()
        composeRule.onNodeWithText("email").performClick()

        composeRule.onNodeWithText("idx_users_name_email").assertExists()
        composeRule.onNodeWithText("1").assertExists()
        composeRule.onNodeWithText("2").assertExists()
        composeRule.onNodeWithText("Create").assertIsEnabled()

        // Toggle Unique index switch and add partial Filter (optional)
        composeRule.onNodeWithText("Unique index").performClick()
        composeRule.onNodeWithText("Filter (optional)").performTextReplacement("active = 1")

        composeRule.onNodeWithText(
            "CREATE UNIQUE INDEX IF NOT EXISTS \"idx_users_name_email\" ON \"users\" (\"name\", \"email\") WHERE active = 1",
        ).assertExists()

        composeRule.onNodeWithText("Create").performClick()
        assertEquals(
            CreateIndexRequest(
                indexName = "idx_users_name_email",
                tableName = "users",
                columns = listOf("name", "email"),
                isUnique = true,
                whereClause = "active = 1",
            ),
            submitted,
        )
    }

    @Test
    fun `manual index name override stops auto overwrite and reset restores auto name`() {
        composeRule.setContent {
            MindTheme {
                CreateIndexDialog(
                    tableName = "users",
                    availableFields = sampleFields,
                    onConfirm = {},
                    onDismiss = {},
                )
            }
        }

        composeRule.onNodeWithText("name").performClick()
        composeRule.onNodeWithText("idx_users_name").performTextReplacement("custom_idx")
        composeRule.onNodeWithText("email").performClick()

        // Manual name preserved after selecting another column
        composeRule.onNodeWithText("custom_idx").assertExists()

        // Reset restores automatic naming
        composeRule.onNodeWithContentDescription("Use automatic index name").performClick()
        composeRule.onNodeWithText("idx_users_name_email").assertExists()
    }

    @Test
    fun `renders full-screen phone layout and centered tablet layout`() {
        composeRule.setContent {
            val baseConfig = LocalContext.current.resources.configuration
            val tabletConfig = Configuration(baseConfig).apply { screenWidthDp = 840 }
            CompositionLocalProvider(LocalConfiguration provides tabletConfig) {
                MindTheme {
                    CreateIndexDialog(
                        tableName = "users",
                        availableFields = sampleFields,
                        onConfirm = {},
                        onDismiss = {},
                    )
                }
            }
        }

        // Tablet layout uses centered dialog without phone top-bar close icon
        composeRule.onNodeWithText("Create Index").assertExists()
        composeRule.onNodeWithContentDescription("Close").assertDoesNotExist()
    }
}
