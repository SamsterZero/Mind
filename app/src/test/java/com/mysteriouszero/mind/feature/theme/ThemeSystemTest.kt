package com.mysteriouszero.mind.feature.theme

import com.mysteriouszero.mind.feature.theme.engine.ThemeResolver
import com.mysteriouszero.mind.feature.theme.engine.ThemeValidator
import com.mysteriouszero.mind.feature.theme.model.AppearanceMode
import com.mysteriouszero.mind.feature.theme.model.ThemeColors
import com.mysteriouszero.mind.feature.theme.model.ThemePreset
import com.mysteriouszero.mind.feature.theme.model.ThemeSelectionState
import com.mysteriouszero.mind.feature.theme.presets.BundledThemePresets
import com.mysteriouszero.mind.feature.theme.repository.ThemeRepository
import com.mysteriouszero.mind.feature.theme.repository.ThemeSerializer
import java.io.File
import java.nio.file.Files
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeSystemTest {

    @Test
    fun resolverHandlesDualVariantAndSystemModes() {
        val dracula = BundledThemePresets.Dracula
        val resLight = ThemeResolver.resolve(dracula, AppearanceMode.LIGHT, systemIsDark = true, BundledThemePresets.Adwaita)
        assertFalse(resLight.isDark)
        assertEquals("dracula", resLight.preset.id)

        val resDark = ThemeResolver.resolve(dracula, AppearanceMode.DARK, systemIsDark = false, BundledThemePresets.Adwaita)
        assertTrue(resDark.isDark)
        assertEquals("dracula", resDark.preset.id)

        val resSysDark = ThemeResolver.resolve(dracula, AppearanceMode.SYSTEM, systemIsDark = true, BundledThemePresets.Adwaita)
        assertTrue(resSysDark.isDark)

        val resSysLight = ThemeResolver.resolve(dracula, AppearanceMode.SYSTEM, systemIsDark = false, BundledThemePresets.Adwaita)
        assertFalse(resSysLight.isDark)
    }

    @Test
    fun resolverKeepsDarkOnlyAndLightOnlyPresetsWithoutSwitchingPresets() {
        val tokyoNight = BundledThemePresets.TokyoNight
        assertNull(tokyoNight.light)
        assertNotNull(tokyoNight.dark)

        val resolvedInLightMode = ThemeResolver.resolve(
            preset = tokyoNight,
            mode = AppearanceMode.LIGHT,
            systemIsDark = false,
            fallbackPreset = BundledThemePresets.Adwaita,
        )
        assertEquals("tokyo_night", resolvedInLightMode.preset.id)
        assertTrue(resolvedInLightMode.isDark)

        val lightOnly = ThemePreset(
            id = "custom_light_only",
            name = "Custom Light",
            light = BundledThemePresets.Adwaita.light,
            dark = null,
        )
        val resolvedInDarkMode = ThemeResolver.resolve(
            preset = lightOnly,
            mode = AppearanceMode.DARK,
            systemIsDark = true,
            fallbackPreset = BundledThemePresets.Adwaita,
        )
        assertEquals("custom_light_only", resolvedInDarkMode.preset.id)
        assertFalse(resolvedInDarkMode.isDark)
    }

    @Test
    fun resolverFallsBackOnlyWhenPresetHasNoVariants() {
        val invalid = ThemePreset(id = "broken", name = "Broken", light = null, dark = null)
        val resolved = ThemeResolver.resolve(invalid, AppearanceMode.DARK, systemIsDark = true, BundledThemePresets.Adwaita)
        assertEquals(BundledThemePresets.Adwaita.id, resolved.preset.id)
        assertTrue(resolved.isDark)
    }

    @Test
    fun validatorRejectsInvalidThemes() {
        assertTrue(ThemeValidator.validate(ThemePreset(id = "", name = "X", light = BundledThemePresets.Adwaita.light)).isFailure)
        assertTrue(ThemeValidator.validate(ThemePreset(id = "x", name = " ", light = BundledThemePresets.Adwaita.light)).isFailure)
        assertTrue(ThemeValidator.validate(ThemePreset(id = "x", name = "X", schemaVersion = 99, light = BundledThemePresets.Adwaita.light)).isFailure)
        assertTrue(ThemeValidator.validate(ThemePreset(id = "x", name = "X", light = null, dark = null)).isFailure)
    }

    @Test
    fun serializerRoundTripsAllBundledPresetsAndRejectsCorruptInputs() {
        assertEquals(9, BundledThemePresets.all.size)
        assertTrue(BundledThemePresets.all.any { it.id == BundledThemePresets.Dynamic.id })
        for (preset in BundledThemePresets.all) {
            val json = ThemeSerializer.encode(preset)
            val decoded = ThemeSerializer.decode(json).getOrThrow()
            assertEquals(preset.id, decoded.id)
            assertEquals(preset.name, decoded.name)
            assertEquals(preset.light, decoded.light)
            assertEquals(preset.dark, decoded.dark)
        }

        val validJson = ThemeSerializer.encode(BundledThemePresets.TokyoNight)
        val missingColor = validJson.replace("\"keyword\"", "\"removed_keyword\"")
        assertTrue(ThemeSerializer.decode(missingColor).isFailure)

        val invalidHex = validJson.replace("#BB9AF7", "#ZZZZZZ")
        assertTrue(ThemeSerializer.decode(invalidHex).isFailure)

        val unsupportedVersion = validJson.replace("\"schemaVersion\": 1", "\"schemaVersion\": 42")
        assertTrue(ThemeSerializer.decode(unsupportedVersion).isFailure)
    }

    @Test
    fun repositoryProtectsBuiltInsPersistsAcrossRestartsAndHandlesCollisions() = runBlocking {
        val tempRoot = Files.createTempDirectory("mind_theme_repo_test").toFile()
        try {
            val themesDir = File(tempRoot, "themes")
            val prefsFile = File(tempRoot, "theme_prefs.json")
            val repo1 = ThemeRepository(themesDir, prefsFile)

            // Built-in protection
            assertTrue(repo1.saveCustomTheme(BundledThemePresets.Dracula).isFailure)
            assertTrue(repo1.deleteCustomTheme("dracula").isFailure)

            // Duplicate + save + selection persistence across restart
            val copy = repo1.duplicatePreset(BundledThemePresets.Nord, "My Nord").getOrThrow()
            assertFalse(copy.isBuiltIn)
            repo1.saveSelection(ThemeSelectionState(selectedPresetId = copy.id, appearanceMode = AppearanceMode.DARK))

            // Import with duplicate ID and name of a built-in preset
            val builtInJson = repo1.exportTheme(BundledThemePresets.Dracula)
            val imported = repo1.importTheme(builtInJson).getOrThrow()
            assertFalse(imported.isBuiltIn)
            assertNotEquals("dracula", imported.id)
            assertNotEquals("Dracula", imported.name)

            // Simulate app restart with new repository instance
            val repo2 = ThemeRepository(themesDir, prefsFile)
            val allAfterRestart = repo2.loadAllPresets()
            assertTrue(allAfterRestart.any { it.id == copy.id && it.name == "My Nord" })
            assertTrue(allAfterRestart.any { it.id == imported.id })
            val selAfterRestart = repo2.loadSelection()
            assertEquals(copy.id, selAfterRestart.selectedPresetId)
            assertEquals(AppearanceMode.DARK, selAfterRestart.appearanceMode)

            // Deleting active custom theme falls back to Adwaita
            val afterDelete = repo2.deleteCustomTheme(copy.id).getOrThrow()
            assertEquals(ThemeSelectionState.DEFAULT_PRESET_ID, afterDelete.selectedPresetId)
            assertEquals(ThemeSelectionState.DEFAULT_PRESET_ID, repo2.loadSelection().selectedPresetId)

            // Distinct punctuation-heavy IDs do not collide on disk
            val slashTheme = BundledThemePresets.Adwaita.copy(id = "foo/bar", name = "Slash Theme", isBuiltIn = false)
            val colonTheme = BundledThemePresets.Adwaita.copy(id = "foo:bar", name = "Colon Theme", isBuiltIn = false)
            assertTrue(repo2.saveCustomTheme(slashTheme).isSuccess)
            assertTrue(repo2.saveCustomTheme(colonTheme).isSuccess)
            val loaded = repo2.loadAllPresets()
            assertTrue(loaded.any { it.id == "foo/bar" })
            assertTrue(loaded.any { it.id == "foo:bar" })
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `parseHexColor rejects signs and ThemeSerializer rejects fractional schemaVersion`() {
        assertEquals(null, ThemeColors.parseHexColor("+112233"))
        assertEquals(null, ThemeColors.parseHexColor("-112233"))
        val validJson = ThemeSerializer.encode(BundledThemePresets.Dracula, pretty = false)
        assertTrue(ThemeSerializer.decode(validJson).isSuccess)
        val fractionalJson = validJson.replace("\"schemaVersion\":1", "\"schemaVersion\":1.9")
        assertNotEquals(validJson, fractionalJson)
        assertTrue(ThemeSerializer.decode(fractionalJson).isFailure)
    }

    @Test
    fun `ThemeManager preserves stored preset when appearance mode changes before init load finishes`() {
        val tempRoot = Files.createTempDirectory("mind-theme-race-test").toFile()
        val managerQueue = ArrayDeque<Runnable>()
        val ioQueue = ArrayDeque<Runnable>()
        val managerDispatcher = object : CoroutineDispatcher() {
            override fun dispatch(context: CoroutineContext, block: Runnable) {
                managerQueue.addLast(block)
            }
        }
        val ioDispatcher = object : CoroutineDispatcher() {
            override fun dispatch(context: CoroutineContext, block: Runnable) {
                ioQueue.addLast(block)
            }
        }
        val scope = CoroutineScope(SupervisorJob() + managerDispatcher)
        try {
            val themesDir = File(tempRoot, "themes")
            val prefsFile = File(tempRoot, "theme_prefs.json")
            runBlocking {
                val seedRepo = ThemeRepository(themesDir, prefsFile, ioDispatcher = Dispatchers.Unconfined)
                seedRepo.saveSelection(ThemeSelectionState(selectedPresetId = "dracula", appearanceMode = AppearanceMode.LIGHT))
            }

            val repo = ThemeRepository(themesDir, prefsFile, ioDispatcher = ioDispatcher)
            val manager = com.mysteriouszero.mind.feature.theme.engine.ThemeManager(repo, scope)

            // Advance managerQueue so initJob starts and suspends on ioDispatcher (ioQueue still holds loadSelection)
            while (managerQueue.isNotEmpty()) {
                managerQueue.removeFirst().run()
            }
            assertTrue(ioQueue.isNotEmpty())

            // User changes appearance mode BEFORE initJob's IO read completes
            manager.setAppearanceMode(AppearanceMode.DARK)
            while (managerQueue.isNotEmpty()) {
                managerQueue.removeFirst().run()
            }

            // Now drain IO and manager queues to completion
            while (ioQueue.isNotEmpty() || managerQueue.isNotEmpty()) {
                while (ioQueue.isNotEmpty()) ioQueue.removeFirst().run()
                while (managerQueue.isNotEmpty()) managerQueue.removeFirst().run()
            }

            assertEquals("dracula", manager.selection.value.selectedPresetId)
            assertEquals(AppearanceMode.DARK, manager.selection.value.appearanceMode)
            val persisted = runBlocking {
                ThemeRepository(themesDir, prefsFile, ioDispatcher = Dispatchers.Unconfined).loadSelection()
            }
            assertEquals("dracula", persisted.selectedPresetId)
            assertEquals(AppearanceMode.DARK, persisted.appearanceMode)
        } finally {
            scope.cancel()
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `ThemeManager deleteCustomTheme persists reset to default even with concurrent selection save`() {
        val tempRoot = Files.createTempDirectory("mind-theme-delete-test").toFile()
        val managerQueue = ArrayDeque<Runnable>()
        val ioQueue = ArrayDeque<Runnable>()
        val managerDispatcher = object : CoroutineDispatcher() {
            override fun dispatch(context: CoroutineContext, block: Runnable) {
                managerQueue.addLast(block)
            }
        }
        val ioDispatcher = object : CoroutineDispatcher() {
            override fun dispatch(context: CoroutineContext, block: Runnable) {
                ioQueue.addLast(block)
            }
        }
        val scope = CoroutineScope(SupervisorJob() + managerDispatcher)
        try {
            val themesDir = File(tempRoot, "themes")
            val prefsFile = File(tempRoot, "theme_prefs.json")
            val custom = BundledThemePresets.Dracula.copy(
                id = "custom_del_test",
                name = "Custom Delete Test",
                isBuiltIn = false,
            )
            runBlocking {
                val seedRepo = ThemeRepository(themesDir, prefsFile, ioDispatcher = Dispatchers.Unconfined)
                assertTrue(seedRepo.saveCustomTheme(custom).isSuccess)
            }

            val repo = ThemeRepository(themesDir, prefsFile, ioDispatcher = ioDispatcher)
            val manager = com.mysteriouszero.mind.feature.theme.engine.ThemeManager(repo, scope)

            // Drain initJob completely
            while (managerQueue.isNotEmpty() || ioQueue.isNotEmpty()) {
                while (managerQueue.isNotEmpty()) managerQueue.removeFirst().run()
                while (ioQueue.isNotEmpty()) ioQueue.removeFirst().run()
            }

            // Schedule a selection save for the custom theme, holding its IO runnable in ioQueue
            manager.selectPreset("custom_del_test")
            while (managerQueue.isNotEmpty()) managerQueue.removeFirst().run()
            assertTrue(ioQueue.isNotEmpty())

            // Run deleteCustomTheme on an unconfined coroutine while the selection save IO is still pending;
            // drain managerQueue/ioQueue to completion and verify DEFAULT_PRESET_ID wins on disk.
            var deleteResult: Result<Unit>? = null
            val deleteScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
            val deleteJob = deleteScope.launch {
                deleteResult = manager.deleteCustomTheme("custom_del_test")
            }
            while (!deleteJob.isCompleted || managerQueue.isNotEmpty() || ioQueue.isNotEmpty()) {
                while (ioQueue.isNotEmpty()) ioQueue.removeFirst().run()
                while (managerQueue.isNotEmpty()) managerQueue.removeFirst().run()
            }
            deleteScope.cancel()

            assertTrue(deleteResult?.isSuccess == true)
            assertEquals(ThemeSelectionState.DEFAULT_PRESET_ID, manager.selection.value.selectedPresetId)
            val persisted = runBlocking {
                ThemeRepository(themesDir, prefsFile, ioDispatcher = Dispatchers.Unconfined).loadSelection()
            }
            assertEquals(ThemeSelectionState.DEFAULT_PRESET_ID, persisted.selectedPresetId)
        } finally {
            scope.cancel()
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `ThemeValidator rejects oversized description and ThemeRepository bounds imported names`() {
        val oversized = BundledThemePresets.Dracula.copy(
            id = "custom_oversized",
            name = "Oversized",
            isBuiltIn = false,
            description = "x".repeat(ThemeValidator.MAX_DESCRIPTION_LENGTH + 1),
        )
        assertTrue(ThemeValidator.validate(oversized).isFailure)

        val tempRoot = Files.createTempDirectory("mind-theme-name-limit").toFile()
        try {
            val repo = ThemeRepository(
                File(tempRoot, "themes"),
                File(tempRoot, "theme_prefs.json"),
                ioDispatcher = Dispatchers.Unconfined,
            )
            val longName = "A".repeat(ThemeValidator.MAX_NAME_LENGTH)
            val base = BundledThemePresets.Dracula.copy(id = "custom_long_1", name = longName, isBuiltIn = false)
            runBlocking {
                assertTrue(repo.saveCustomTheme(base).isSuccess)
                val dup = repo.duplicatePreset(base)
                assertTrue(dup.isSuccess)
                assertTrue(dup.getOrThrow().name.length <= ThemeValidator.MAX_NAME_LENGTH)

                val invalidJson = ThemeSerializer.encode(
                    BundledThemePresets.Dracula.copy(
                        id = "custom_bad_import",
                        name = "Bad Import",
                        description = "y".repeat(ThemeValidator.MAX_DESCRIPTION_LENGTH + 1),
                    ),
                    pretty = false,
                )
                assertTrue(repo.importTheme(invalidJson).isFailure)
            }
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun repositoryRemapsIdsThatWouldOverflowTheTemporaryFilename() = runBlocking {
        val root = Files.createTempDirectory("mind_theme_filename_test").toFile()
        try {
            val repo = ThemeRepository(File(root, "themes"), File(root, "prefs.json"))
            val fits = BundledThemePresets.Nord.copy(id = "a".repeat(184), isBuiltIn = false)
            val tooLong = fits.copy(id = "b".repeat(185))
            assertEquals(fits.id, repo.importTheme(repo.exportTheme(fits)).getOrThrow().id)
            assertTrue(repo.saveCustomTheme(tooLong).isFailure)
            val imported = repo.importTheme(repo.exportTheme(tooLong)).getOrThrow()
            assertNotEquals(tooLong.id, imported.id)
            assertTrue(repo.loadAllPresets().any { it.id == imported.id })
        } finally {
            root.deleteRecursively()
        }
    }
}
