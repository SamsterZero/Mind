package com.mysteriouszero.mind.feature.theme.engine

import com.mysteriouszero.mind.feature.theme.model.AppearanceMode
import com.mysteriouszero.mind.feature.theme.model.ResolvedTheme
import com.mysteriouszero.mind.feature.theme.model.ThemePreset

object ThemeResolver {
    /**
     * Resolves the active [ThemeVariant] for [preset] under [mode] and [systemIsDark]:
     * 1. If the requested variant exists, use it.
     * 2. If it does not exist, use the other available variant of the same [preset].
     * 3. Never silently switch to another preset when [preset] has a valid variant.
     * 4. Only if [preset] is invalid (neither variant exists), fall back to [fallbackPreset].
     */
    fun resolve(
        preset: ThemePreset,
        mode: AppearanceMode,
        systemIsDark: Boolean,
        fallbackPreset: ThemePreset,
    ): ResolvedTheme {
        val wantDark = when (mode) {
            AppearanceMode.SYSTEM -> systemIsDark
            AppearanceMode.LIGHT -> false
            AppearanceMode.DARK -> true
        }

        val activePreset = if (preset.light != null || preset.dark != null) preset else fallbackPreset
        return if (wantDark) {
            val dark = activePreset.dark
            if (dark != null) {
                ResolvedTheme(preset = activePreset, variant = dark, isDark = true)
            } else {
                ResolvedTheme(preset = activePreset, variant = activePreset.light!!, isDark = false)
            }
        } else {
            val light = activePreset.light
            if (light != null) {
                ResolvedTheme(preset = activePreset, variant = light, isDark = false)
            } else {
                ResolvedTheme(preset = activePreset, variant = activePreset.dark!!, isDark = true)
            }
        }
    }
}
