package com.mysteriouszero.mind.feature.theme.engine

import com.mysteriouszero.mind.feature.theme.model.AppearanceMode
import com.mysteriouszero.mind.feature.theme.model.ResolvedTheme
import com.mysteriouszero.mind.feature.theme.model.ThemePreset
import com.mysteriouszero.mind.feature.theme.model.ThemeSelectionState
import com.mysteriouszero.mind.feature.theme.presets.BundledThemePresets
import com.mysteriouszero.mind.feature.theme.repository.ThemeRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Coordinates theme presets, active preset/appearance selection, persistence, and import/export.
 */
class ThemeManager(
    private val repository: ThemeRepository,
    private val scope: CoroutineScope,
) {
    private val _presets = MutableStateFlow(BundledThemePresets.all)
    val presets: StateFlow<List<ThemePreset>> = _presets.asStateFlow()

    private val _selection = MutableStateFlow(ThemeSelectionState())
    val selection: StateFlow<ThemeSelectionState> = _selection.asStateFlow()

    private val selectionSaveMutex = Mutex()
    private var presetSelectedByUser = false
    private var modeSelectedByUser = false

    private val initJob: Job = scope.launch {
        try {
            _presets.value = repository.loadAllPresets()
            val loadedSelection = repository.loadSelection()
            val exists = _presets.value.any { it.id == loadedSelection.selectedPresetId }
            val loadedPresetId = if (exists) {
                loadedSelection.selectedPresetId
            } else {
                ThemeSelectionState.DEFAULT_PRESET_ID
            }
            val current = _selection.value
            _selection.value = ThemeSelectionState(
                selectedPresetId = if (presetSelectedByUser) current.selectedPresetId else loadedPresetId,
                appearanceMode = if (modeSelectedByUser) current.appearanceMode else loadedSelection.appearanceMode,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Keep default in-memory presets/selection if storage read fails.
        }
    }

    fun resolveActiveTheme(systemIsDark: Boolean): ResolvedTheme {
        val currentSelection = _selection.value
        val activePreset = _presets.value.firstOrNull { it.id == currentSelection.selectedPresetId }
            ?: BundledThemePresets.defaultPreset
        return ThemeResolver.resolve(
            preset = activePreset,
            mode = currentSelection.appearanceMode,
            systemIsDark = systemIsDark,
            fallbackPreset = BundledThemePresets.defaultPreset,
        )
    }

    fun selectPreset(presetId: String) {
        if (_presets.value.none { it.id == presetId }) return
        presetSelectedByUser = true
        val updated = _selection.value.copy(selectedPresetId = presetId)
        _selection.value = updated
        persistSelection()
    }

    fun setAppearanceMode(mode: AppearanceMode) {
        modeSelectedByUser = true
        val updated = _selection.value.copy(appearanceMode = mode)
        _selection.value = updated
        persistSelection()
    }

    private fun persistSelection() {
        scope.launch {
            try {
                initJob.join()
                selectionSaveMutex.withLock {
                    repository.saveSelection(_selection.value)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Selection stays active in memory if disk persistence fails.
            }
        }
    }

    suspend fun saveCustomTheme(preset: ThemePreset, selectAfterSave: Boolean = false): Result<ThemePreset> {
        val result = repository.saveCustomTheme(preset)
        if (result.isSuccess) {
            _presets.value = repository.loadAllPresets()
            if (selectAfterSave) {
                selectPreset(result.getOrThrow().id)
            }
        }
        return result
    }

    suspend fun duplicatePreset(source: ThemePreset, newName: String? = null): Result<ThemePreset> {
        val result = repository.duplicatePreset(source, newName)
        if (result.isSuccess) {
            _presets.value = repository.loadAllPresets()
        }
        return result
    }

    suspend fun deleteCustomTheme(id: String): Result<Unit> {
        initJob.join()
        val result = repository.deleteCustomTheme(id)
        if (result.isSuccess) {
            _presets.value = repository.loadAllPresets()
            selectionSaveMutex.withLock {
                if (_selection.value.selectedPresetId == id) {
                    val reset = _selection.value.copy(
                        selectedPresetId = ThemeSelectionState.DEFAULT_PRESET_ID,
                    )
                    _selection.value = reset
                    try {
                        repository.saveSelection(reset)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        // Selection stays reset in memory if disk persistence fails.
                    }
                }
            }
        }
        return result.map { }
    }

    suspend fun importTheme(jsonText: String): Result<ThemePreset> {
        val result = repository.importTheme(jsonText)
        if (result.isSuccess) {
            _presets.value = repository.loadAllPresets()
        }
        return result
    }

    fun exportTheme(preset: ThemePreset): String = repository.exportTheme(preset)
}
