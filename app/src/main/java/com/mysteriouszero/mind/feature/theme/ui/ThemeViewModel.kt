package com.mysteriouszero.mind.feature.theme.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mysteriouszero.mind.feature.theme.engine.ThemeManager
import com.mysteriouszero.mind.feature.theme.engine.ThemeResolver
import com.mysteriouszero.mind.feature.theme.model.AppearanceMode
import com.mysteriouszero.mind.feature.theme.model.ResolvedTheme
import com.mysteriouszero.mind.feature.theme.model.ThemePreset
import com.mysteriouszero.mind.feature.theme.model.ThemeSelectionState
import com.mysteriouszero.mind.feature.theme.presets.BundledThemePresets
import com.mysteriouszero.mind.feature.theme.repository.ThemeRepository
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ThemeViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = ThemeRepository(
        customThemesDir = File(application.filesDir, "themes"),
        prefsFile = File(application.filesDir, "theme_prefs.json"),
    )
    private val manager = ThemeManager(repository, viewModelScope)

    val presets: StateFlow<List<ThemePreset>> get() = manager.presets
    val selection: StateFlow<ThemeSelectionState> get() = manager.selection

    private val _feedbackMessage = MutableStateFlow<String?>(null)
    val feedbackMessage: StateFlow<String?> = _feedbackMessage.asStateFlow()

    fun resolveActiveTheme(
        presetsList: List<ThemePreset>,
        selectionState: ThemeSelectionState,
        systemIsDark: Boolean,
    ): ResolvedTheme {
        val activePreset = presetsList.firstOrNull { it.id == selectionState.selectedPresetId }
            ?: BundledThemePresets.defaultPreset
        return ThemeResolver.resolve(
            preset = activePreset,
            mode = selectionState.appearanceMode,
            systemIsDark = systemIsDark,
            fallbackPreset = BundledThemePresets.defaultPreset,
        )
    }

    fun selectPreset(presetId: String) = manager.selectPreset(presetId)

    fun setAppearanceMode(mode: AppearanceMode) = manager.setAppearanceMode(mode)

    fun newBlankCustomDraft(): ThemePreset {
        val base = BundledThemePresets.defaultPreset
        return ThemePreset(
            id = "custom_${UUID.randomUUID().toString().replace("-", "").take(12)}",
            name = "Custom Theme",
            description = null,
            light = base.light,
            dark = base.dark,
            isBuiltIn = false,
        )
    }

    fun saveCustomTheme(
        preset: ThemePreset,
        selectAfterSave: Boolean = true,
        onSaved: (ThemePreset) -> Unit = {},
    ) {
        viewModelScope.launch {
            val res = manager.saveCustomTheme(preset, selectAfterSave = selectAfterSave)
            res.onSuccess { saved ->
                _feedbackMessage.value = "Saved theme '${saved.name}'."
                onSaved(saved)
            }.onFailure { err ->
                _feedbackMessage.value = err.message ?: "Failed to save theme."
            }
        }
    }

    fun duplicatePreset(
        source: ThemePreset,
        onDuplicated: (ThemePreset) -> Unit = {},
    ) {
        viewModelScope.launch {
            val res = manager.duplicatePreset(source)
            res.onSuccess { copy ->
                _feedbackMessage.value = "Created custom copy '${copy.name}'."
                onDuplicated(copy)
            }.onFailure { err ->
                _feedbackMessage.value = err.message ?: "Failed to duplicate theme."
            }
        }
    }

    fun deleteCustomTheme(preset: ThemePreset) {
        viewModelScope.launch {
            val res = manager.deleteCustomTheme(preset.id)
            res.onSuccess {
                _feedbackMessage.value = "Deleted theme '${preset.name}'."
            }.onFailure { err ->
                _feedbackMessage.value = err.message ?: "Failed to delete theme."
            }
        }
    }

    fun importThemeFromUri(uri: Uri) {
        viewModelScope.launch {
            val resolver = getApplication<Application>().contentResolver
            val textRes = withContext(Dispatchers.IO) {
                runCatching {
                    resolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                        ?: error("Unable to read selected theme file.")
                }
            }
            val json = textRes.getOrElse { err ->
                _feedbackMessage.value = err.message ?: "Failed to read theme file."
                return@launch
            }
            manager.importTheme(json).onSuccess { imported ->
                _feedbackMessage.value = "Imported theme '${imported.name}'."
            }.onFailure { err ->
                _feedbackMessage.value = "Import failed: ${err.message ?: "Invalid theme JSON."}"
            }
        }
    }

    fun exportThemeToUri(preset: ThemePreset, uri: Uri) {
        viewModelScope.launch {
            val json = manager.exportTheme(preset)
            val resolver = getApplication<Application>().contentResolver
            val writeRes = withContext(Dispatchers.IO) {
                runCatching {
                    resolver.openOutputStream(uri)?.use { stream ->
                        stream.write(json.toByteArray(Charsets.UTF_8))
                        stream.flush()
                    } ?: error("Unable to open destination file.")
                }
            }
            _feedbackMessage.value = if (writeRes.isSuccess) {
                "Exported '${preset.name}'."
            } else {
                "Export failed: ${writeRes.exceptionOrNull()?.message ?: "Unknown error"}"
            }
        }
    }

    fun clearFeedback() {
        _feedbackMessage.value = null
    }
}
