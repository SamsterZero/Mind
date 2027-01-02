package com.mysteriouszero.mind.core.designsystem

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalContext
import com.mysteriouszero.mind.feature.theme.engine.ThemeResolver
import com.mysteriouszero.mind.feature.theme.model.AppearanceMode
import com.mysteriouszero.mind.feature.theme.model.ResolvedTheme
import com.mysteriouszero.mind.feature.theme.model.ThemeColors
import com.mysteriouszero.mind.feature.theme.presets.BundledThemePresets

enum class ThemeMode {
    System,
    Light,
    Dark,
}

@Immutable
data class MindExtendedColors(
    val background: Color,
    val surface: Color,
    val primary: Color,
    val secondary: Color,
    val accent: Color,
    val onBackground: Color,
    val onSurface: Color,
    val outline: Color,
    val toolbar: Color,
    val sidebar: Color,
    val navigationSelected: Color,
    val card: Color,
    val dialog: Color,
    val button: Color,
    val onButton: Color,
    val editorBackground: Color,
    val editorForeground: Color,
    val cursor: Color,
    val selection: Color,
    val currentLine: Color,
    val lineNumbers: Color,
    val keyword: Color,
    val string: Color,
    val number: Color,
    val comment: Color,
    val function: Color,
    val type: Color,
    val operator: Color,
    val parameter: Color,
    val punctuation: Color,
    val errorDiagnostic: Color,
    val warningDiagnostic: Color,
    val tableHeader: Color,
    val tableRow: Color,
    val alternateTableRow: Color,
    val selectedRow: Color,
    val nullValue: Color,
    val entityBackground: Color,
    val entityHeader: Color,
    val entityBorder: Color,
    val relationshipLine: Color,
    val relationshipLabel: Color,
    val success: Color,
    val warning: Color,
    val error: Color,
    val information: Color,
) {
    companion object {
        fun fromThemeColors(c: ThemeColors): MindExtendedColors = MindExtendedColors(
            background = Color(c.background),
            surface = Color(c.surface),
            primary = Color(c.primary),
            secondary = Color(c.secondary),
            accent = Color(c.accent),
            onBackground = Color(c.onBackground),
            onSurface = Color(c.onSurface),
            outline = Color(c.outline),
            toolbar = Color(c.toolbar),
            sidebar = Color(c.sidebar),
            navigationSelected = Color(c.navigationSelected),
            card = Color(c.card),
            dialog = Color(c.dialog),
            button = Color(c.button),
            onButton = Color(c.onButton),
            editorBackground = Color(c.editorBackground),
            editorForeground = Color(c.editorForeground),
            cursor = Color(c.cursor),
            selection = Color(c.selection),
            currentLine = Color(c.currentLine),
            lineNumbers = Color(c.lineNumbers),
            keyword = Color(c.keyword),
            string = Color(c.string),
            number = Color(c.number),
            comment = Color(c.comment),
            function = Color(c.function),
            type = Color(c.type),
            operator = Color(c.operator),
            parameter = Color(c.parameter),
            punctuation = Color(c.punctuation),
            errorDiagnostic = Color(c.errorDiagnostic),
            warningDiagnostic = Color(c.warningDiagnostic),
            tableHeader = Color(c.tableHeader),
            tableRow = Color(c.tableRow),
            alternateTableRow = Color(c.alternateTableRow),
            selectedRow = Color(c.selectedRow),
            nullValue = Color(c.nullValue),
            entityBackground = Color(c.entityBackground),
            entityHeader = Color(c.entityHeader),
            entityBorder = Color(c.entityBorder),
            relationshipLine = Color(c.relationshipLine),
            relationshipLabel = Color(c.relationshipLabel),
            success = Color(c.success),
            warning = Color(c.warning),
            error = Color(c.error),
            information = Color(c.information),
        )
    }
}

val LocalMindColors = compositionLocalOf {
    MindExtendedColors.fromThemeColors(BundledThemePresets.Adwaita.light!!.colors)
}

@Composable
fun mindFilledButtonColors(): androidx.compose.material3.ButtonColors {
    val ext = LocalMindColors.current
    return androidx.compose.material3.ButtonDefaults.buttonColors(
        containerColor = ext.button,
        contentColor = ext.onButton,
    )
}

private val ThemeTransitionSpec = tween<Float>(
    durationMillis = 220,
    easing = FastOutSlowInEasing,
)

private class ThemeTransitionHolder(
    val layers: List<GraphicsLayer>,
) {
    var recordingIndex: Int = 0
    var outgoingIndex: Int = -1
    var hasRenderedFirstFrame: Boolean = false
    var settledThemeKey: Any? = null
    var pendingSnap: Boolean = false
}

@Composable
private fun ThemeTransitionOverlay(
    themeKey: Any,
    enabled: Boolean,
    content: @Composable () -> Unit,
) {
    if (!enabled) {
        content()
        return
    }

    val layer0 = rememberGraphicsLayer()
    val layer1 = rememberGraphicsLayer()
    val layer2 = rememberGraphicsLayer()
    val holder = remember { ThemeTransitionHolder(listOf(layer0, layer1, layer2)) }
    val fadeAlpha = remember { Animatable(0f) }
    var transitionGeneration by remember { mutableIntStateOf(0) }

    SideEffect {
        if (holder.settledThemeKey != themeKey) {
            if (holder.hasRenderedFirstFrame) {
                val prevRecording = holder.recordingIndex
                val nextRecording = (0..2).first { it != prevRecording && it != holder.outgoingIndex }
                holder.outgoingIndex = prevRecording
                holder.recordingIndex = nextRecording
                holder.pendingSnap = true
                transitionGeneration++
            }
            holder.settledThemeKey = themeKey
        }
    }

    LaunchedEffect(transitionGeneration) {
        if (transitionGeneration > 0) {
            fadeAlpha.snapTo(1f)
            holder.pendingSnap = false
            fadeAlpha.animateTo(
                targetValue = 0f,
                animationSpec = ThemeTransitionSpec,
            )
            holder.outgoingIndex = -1
        }
    }

    Box(
        modifier = Modifier.drawWithContent {
            val recLayer = holder.layers[holder.recordingIndex]
            val outIdx = holder.outgoingIndex
            val overlayAlpha = if (holder.pendingSnap) 1f else fadeAlpha.value
            val canRecord = size.width >= 1f && size.height >= 1f
            if (!canRecord) {
                drawContent()
            } else {
                val recorded = runCatching {
                    recLayer.record {
                        this@drawWithContent.drawContent()
                    }
                }.isSuccess
                if (recorded) {
                    holder.hasRenderedFirstFrame = true
                    recLayer.alpha = 1f
                    drawLayer(recLayer)
                    if (outIdx in holder.layers.indices && overlayAlpha > 0.001f) {
                        val outLayer = holder.layers[outIdx]
                        outLayer.alpha = overlayAlpha
                        drawLayer(outLayer)
                    }
                } else {
                    drawContent()
                }
            }
        },
    ) {
        content()
    }
}

@Composable
fun MindTheme(
    resolvedTheme: ResolvedTheme? = null,
    themeMode: ThemeMode = ThemeMode.System,
    animateTransitions: Boolean = true,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val active = resolvedTheme ?: ThemeResolver.resolve(
        preset = BundledThemePresets.defaultPreset,
        mode = when (themeMode) {
            ThemeMode.System -> AppearanceMode.SYSTEM
            ThemeMode.Light -> AppearanceMode.LIGHT
            ThemeMode.Dark -> AppearanceMode.DARK
        },
        systemIsDark = systemDark,
        fallbackPreset = BundledThemePresets.defaultPreset,
    )

    val useDynamic = active.preset.id == BundledThemePresets.Dynamic.id &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val baseExt = MindExtendedColors.fromThemeColors(active.variant.colors)
    val dynamicScheme = if (useDynamic) {
        val context = LocalContext.current
        if (active.isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        null
    }
    val ext = if (dynamicScheme != null) {
        baseExt.withDynamicScheme(dynamicScheme)
    } else {
        baseExt
    }
    val colorScheme = dynamicScheme ?: if (active.isDark) {
        darkColorScheme(
            primary = ext.primary,
            onPrimary = ext.onButton,
            primaryContainer = ext.navigationSelected,
            onPrimaryContainer = ext.onSurface,
            secondary = ext.secondary,
            onSecondary = ext.onButton,
            tertiary = ext.accent,
            background = ext.background,
            onBackground = ext.onBackground,
            surface = ext.surface,
            onSurface = ext.onSurface,
            surfaceVariant = ext.sidebar,
            onSurfaceVariant = ext.lineNumbers,
            surfaceContainerHigh = ext.dialog,
            surfaceContainerLow = ext.card,
            outline = ext.outline,
            error = ext.error,
            onError = ext.onButton,
        )
    } else {
        lightColorScheme(
            primary = ext.primary,
            onPrimary = ext.onButton,
            primaryContainer = ext.navigationSelected,
            onPrimaryContainer = ext.onSurface,
            secondary = ext.secondary,
            onSecondary = ext.onButton,
            tertiary = ext.accent,
            background = ext.background,
            onBackground = ext.onBackground,
            surface = ext.surface,
            onSurface = ext.onSurface,
            surfaceVariant = ext.sidebar,
            onSurfaceVariant = ext.lineNumbers,
            surfaceContainerHigh = ext.dialog,
            surfaceContainerLow = ext.card,
            outline = ext.outline,
            error = ext.error,
            onError = ext.onButton,
        )
    }

    val themeKey = Triple(active.preset.id, active.isDark, active.variant.colors)
    ThemeTransitionOverlay(
        themeKey = themeKey,
        enabled = animateTransitions,
    ) {
        CompositionLocalProvider(
            LocalMindColors provides ext,
            com.mysteriouszero.mind.editor.ui.LocalEditorThemeColors provides ext.toEditorThemeColors(),
        ) {
            MaterialTheme(
                colorScheme = colorScheme,
                typography = MindTypography,
                shapes = MindShapes,
                content = content,
            )
        }
    }
}

fun MindExtendedColors.toSqlSyntaxPalette(): com.mysteriouszero.mind.editor.ui.SyntaxPalette =
    com.mysteriouszero.mind.editor.ui.SyntaxPalette(
        currentLineHighlight = currentLine,
        keyword = keyword,
        function = function,
        type = type,
        string = string,
        number = number,
        comment = comment,
        parameter = parameter,
        operator = operator,
        punctuation = punctuation,
    )

fun MindExtendedColors.toEditorThemeColors(): com.mysteriouszero.mind.editor.ui.EditorThemeColors =
    com.mysteriouszero.mind.editor.ui.EditorThemeColors(
        editorBackground = editorBackground,
        editorForeground = editorForeground,
        cursor = cursor,
        selection = selection,
        lineNumbers = lineNumbers,
        primary = primary,
        warningDiagnostic = warningDiagnostic,
        errorDiagnostic = errorDiagnostic,
        information = information,
        syntax = toSqlSyntaxPalette(),
    )

private fun MindExtendedColors.withDynamicScheme(s: ColorScheme): MindExtendedColors = copy(
    background = s.background,
    surface = s.surface,
    primary = s.primary,
    secondary = s.secondary,
    accent = s.tertiary,
    onBackground = s.onBackground,
    onSurface = s.onSurface,
    outline = s.outline,
    toolbar = s.surfaceContainer,
    sidebar = s.surfaceVariant,
    navigationSelected = s.primaryContainer,
    card = s.surfaceContainerLow,
    dialog = s.surfaceContainerHigh,
    button = s.primary,
    onButton = s.onPrimary,
    editorBackground = s.surface,
    editorForeground = s.onSurface,
    cursor = s.primary,
    selection = s.primaryContainer,
    currentLine = s.surfaceVariant.copy(alpha = 0.45f),
    lineNumbers = s.onSurfaceVariant,
    errorDiagnostic = s.error,
    tableHeader = s.surfaceVariant,
    tableRow = s.surface,
    alternateTableRow = s.surfaceContainerLowest,
    selectedRow = s.primaryContainer,
    nullValue = s.onSurfaceVariant,
    entityBackground = s.surface,
    entityHeader = s.surfaceContainerHigh,
    entityBorder = s.outlineVariant,
    relationshipLine = s.primary,
    relationshipLabel = s.onSurface,
    error = s.error,
    information = s.primary,
)
