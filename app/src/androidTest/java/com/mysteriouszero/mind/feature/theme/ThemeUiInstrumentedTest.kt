package com.mysteriouszero.mind.feature.theme

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import com.mysteriouszero.mind.core.designsystem.MindTheme
import com.mysteriouszero.mind.feature.theme.model.AppearanceMode
import com.mysteriouszero.mind.feature.theme.model.ThemePreset
import com.mysteriouszero.mind.feature.theme.model.ThemeSelectionState
import com.mysteriouszero.mind.feature.theme.presets.BundledThemePresets
import com.mysteriouszero.mind.feature.theme.ui.ThemeEditorScreen
import com.mysteriouszero.mind.feature.theme.ui.ThemeManagerScreen
import com.mysteriouszero.mind.feature.theme.ui.ThemeSettingsScreen
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ThemeUiInstrumentedTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun settingsScreenSwitchesAppearanceModeAndOpensDropdown() {
        var selectedMode = AppearanceMode.SYSTEM
        var selectedPreset = "adwaita"
        var managerOpened = false

        composeRule.setContent {
            MindTheme {
                ThemeSettingsScreen(
                    presets = BundledThemePresets.all,
                    selection = ThemeSelectionState(selectedPreset, selectedMode),
                    onSelectAppearanceMode = { selectedMode = it },
                    onSelectPreset = { selectedPreset = it },
                    onOpenThemeManager = { managerOpened = true },
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithText("Dark").performClick()
        assertEquals(AppearanceMode.DARK, selectedMode)

        composeRule.onNodeWithText("Manage Themes").performScrollTo().performClick()
        assertEquals(true, managerOpened)
    }

    @Test
    fun managerScreenSeparatesBuiltInAndCustomThemes() {
        val custom = BundledThemePresets.Adwaita.copy(
            id = "custom_1",
            name = "Ocean Custom",
            isBuiltIn = false,
        )
        composeRule.setContent {
            MindTheme {
                ThemeManagerScreen(
                    presets = BundledThemePresets.all + custom,
                    selectedPresetId = custom.id,
                    feedbackMessage = null,
                    onClearFeedback = {},
                    onSelectPreset = {},
                    onCreateTheme = {},
                    onEditTheme = {},
                    onDuplicateTheme = {},
                    onDeleteTheme = {},
                    onImportTheme = {},
                    onExportTheme = {},
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithText("Custom Themes").assertIsDisplayed()
        composeRule.onNodeWithText("Ocean Custom").assertIsDisplayed()
        composeRule.onNodeWithText("Built-in Themes").assertIsDisplayed()
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Dracula"))
        composeRule.onNodeWithText("Dracula").assertIsDisplayed()
    }

    @Test
    fun editorScreenEditsThemeNameAndSaves() {
        var saved: ThemePreset? = null
        val initial = BundledThemePresets.Adwaita.copy(
            id = "custom_edit",
            name = "My Theme",
            isBuiltIn = false,
        )
        composeRule.setContent {
            MindTheme {
                ThemeEditorScreen(
                    initialPreset = initial,
                    onSave = { saved = it },
                    onCancel = {},
                )
            }
        }

        composeRule.onNodeWithText("My Theme").performTextReplacement("Midnight SQL")
        composeRule.onNodeWithText("Save").performClick()
        assertEquals("Midnight SQL", saved?.name)
    }
}
