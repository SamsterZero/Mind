package com.mysteriouszero.mind.feature.theme.engine

import com.mysteriouszero.mind.feature.theme.model.ThemePreset

object ThemeValidator {
    fun validate(preset: ThemePreset): Result<ThemePreset> {
        if (preset.id.isBlank()) {
            return Result.failure(IllegalArgumentException("Theme ID cannot be blank."))
        }
        if (preset.name.isBlank()) {
            return Result.failure(IllegalArgumentException("Theme name cannot be blank."))
        }
        if (preset.schemaVersion < 1 || preset.schemaVersion > ThemePreset.CURRENT_SCHEMA_VERSION) {
            return Result.failure(
                IllegalArgumentException(
                    "Unsupported theme schema version ${preset.schemaVersion} (supported: 1..${ThemePreset.CURRENT_SCHEMA_VERSION}).",
                ),
            )
        }
        if (preset.light == null && preset.dark == null) {
            return Result.failure(
                IllegalArgumentException("Theme '${preset.name}' must define at least a Light or Dark variant."),
            )
        }
        return Result.success(preset)
    }
}
