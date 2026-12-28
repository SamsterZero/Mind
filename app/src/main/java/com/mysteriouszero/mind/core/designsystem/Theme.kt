package com.mysteriouszero.mind.core.designsystem

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable

enum class ThemeMode {
    System,
    Light,
    Dark
}

@Composable
fun MindTheme(
    themeMode: ThemeMode = ThemeMode.System,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }

    val colorScheme = if (isDark) {
        MindDarkColorScheme
    } else {
        MindLightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = MindTypography,
        shapes = MindShapes,
        content = content
    )
}