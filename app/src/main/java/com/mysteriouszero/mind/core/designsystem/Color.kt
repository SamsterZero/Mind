package com.mysteriouszero.mind.core.designsystem

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

// Brand colors
private val MindBlue = Color(0xFF3584E4)
private val MindBlueLight = Color(0xFF8AB4F8)

// Light theme palette
val MindLightColorScheme = lightColorScheme(
    primary = Color(0xFF1D5FAE),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD7E8FF),
    onPrimaryContainer = Color(0xFF102F52),

    secondary = Color(0xFF526477),
    onSecondary = Color.White,

    background = Color(0xFFFAFAFA),
    onBackground = Color(0xFF2E2E2E),

    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF2E2E2E),
    surfaceVariant = Color(0xFFEBEBEB),
    onSurfaceVariant = Color(0xFF45474A),

    outline = Color(0xFF74777F),

    error = Color(0xFFC01C28),
    onError = Color.White
)

// Dark theme palette
val MindDarkColorScheme = darkColorScheme(
    primary = MindBlueLight,
    onPrimary = Color(0xFF102F52),
    primaryContainer = Color(0xFF1D4777),
    onPrimaryContainer = Color(0xFFD7E8FF),

    secondary = Color(0xFFB7C8DC),
    onSecondary = Color(0xFF253545),

    background = Color(0xFF242424),
    onBackground = Color(0xFFFFFFFF),

    surface = Color(0xFF303030),
    onSurface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFF3A3A3A),
    onSurfaceVariant = Color(0xFFD0D0D0),

    outline = Color(0xFF8A8A8A),

    error = Color(0xFFFF6B6B),
    onError = Color(0xFF3B0000)
)
