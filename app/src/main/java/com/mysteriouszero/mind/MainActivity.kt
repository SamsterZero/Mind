package com.mysteriouszero.mind

import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.OvershootInterpolator
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.core.animation.doOnEnd
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mysteriouszero.mind.core.designsystem.MindSplashScreen
import com.mysteriouszero.mind.core.designsystem.MindTheme
import com.mysteriouszero.mind.feature.editor.ui.EditorViewModel
import com.mysteriouszero.mind.feature.editor.ui.SqlWorkspace
import com.mysteriouszero.mind.feature.theme.model.ThemePreset
import com.mysteriouszero.mind.feature.theme.repository.ThemeSerializer
import com.mysteriouszero.mind.feature.theme.ui.ThemeEditorScreen
import com.mysteriouszero.mind.feature.theme.ui.ThemeManagerScreen
import com.mysteriouszero.mind.feature.theme.ui.ThemeSettingsScreen
import com.mysteriouszero.mind.feature.theme.ui.ThemeViewModel

private enum class SettingsRoute {
    NONE,
    SETTINGS,
    THEME_MANAGER,
    THEME_EDITOR,
}

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        window.isNavigationBarContrastEnforced = false
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            splashScreen.setOnExitAnimationListener { splashScreenView ->
                val iconView = splashScreenView.iconView
                val fadeOut = ObjectAnimator.ofFloat(splashScreenView, View.ALPHA, 1f, 0f).apply {
                    duration = 380L
                    startDelay = 120L
                    interpolator = AccelerateDecelerateInterpolator()
                }
                val animators = mutableListOf<android.animation.Animator>(fadeOut)
                if (iconView != null) {
                    val scaleX = ObjectAnimator.ofFloat(iconView, View.SCALE_X, 1f, 1.15f).apply {
                        duration = 380L
                        interpolator = OvershootInterpolator(1.4f)
                    }
                    val scaleY = ObjectAnimator.ofFloat(iconView, View.SCALE_Y, 1f, 1.15f).apply {
                        duration = 380L
                        interpolator = OvershootInterpolator(1.4f)
                    }
                    animators.add(scaleX)
                    animators.add(scaleY)
                }
                AnimatorSet().apply {
                    playTogether(animators)
                    doOnEnd { splashScreenView.remove() }
                    start()
                }
            }
        }

        setContent {
            val needsComposeSplash = Build.VERSION.SDK_INT < Build.VERSION_CODES.S
            var showSplash by rememberSaveable { mutableStateOf(needsComposeSplash) }
            val themeViewModel: ThemeViewModel = viewModel()
            val editorViewModel: EditorViewModel = viewModel()
            val presets by themeViewModel.presets.collectAsState()
            val themeSelection by themeViewModel.selection.collectAsState()
            val feedbackMessage by themeViewModel.feedbackMessage.collectAsState()
            val beautifyOptions by editorViewModel.beautifyOptions.collectAsState()
            val uglifyOptions by editorViewModel.uglifyOptions.collectAsState()
            val editorPreferences by editorViewModel.preferences.collectAsState()
            val resolvedTheme = themeViewModel.resolveActiveTheme(
                presetsList = presets,
                selectionState = themeSelection,
                systemIsDark = isSystemInDarkTheme(),
            )
            LaunchedEffect(resolvedTheme.isDark) {
                val barStyle = if (resolvedTheme.isDark) {
                    SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(
                        scrim = android.graphics.Color.TRANSPARENT,
                        darkScrim = android.graphics.Color.TRANSPARENT,
                    )
                }
                enableEdgeToEdge(
                    statusBarStyle = barStyle,
                    navigationBarStyle = barStyle,
                )
                window.isNavigationBarContrastEnforced = false
            }

            val themePresetSaver = remember {
                Saver<ThemePreset?, String>(
                    save = { preset ->
                        preset?.let { ThemeSerializer.encode(it, pretty = false) } ?: ""
                    },
                    restore = { encoded ->
                        if (encoded.isEmpty()) null else ThemeSerializer.decode(encoded).getOrNull()
                    },
                )
            }
            val editingDraftSaver = remember {
                Saver<ThemePreset?, String>(
                    save = { preset ->
                        // ThemeEditorScreen already persists `description` in its own rememberSaveable;
                        // omit it here so large descriptions are not stored twice in saved state.
                        preset?.let { ThemeSerializer.encode(it.copy(description = null), pretty = false) } ?: ""
                    },
                    restore = { encoded ->
                        if (encoded.isEmpty()) null else ThemeSerializer.decode(encoded).getOrNull()
                    },
                )
            }
            var settingsRoute by rememberSaveable { mutableStateOf(SettingsRoute.NONE) }
            var editingDraft by rememberSaveable(stateSaver = editingDraftSaver) { mutableStateOf(null) }
            var pendingExportPreset by rememberSaveable(stateSaver = themePresetSaver) { mutableStateOf(null) }
            var pendingOpGeneration by remember { mutableIntStateOf(0) }
            val isSettingsOpen = settingsRoute != SettingsRoute.NONE
            val focusManager = LocalFocusManager.current
            val keyboardController = LocalSoftwareKeyboardController.current

            LaunchedEffect(isSettingsOpen) {
                if (isSettingsOpen) {
                    focusManager.clearFocus(force = true)
                    keyboardController?.hide()
                }
            }

            BackHandler(enabled = settingsRoute != SettingsRoute.NONE) {
                when (settingsRoute) {
                    SettingsRoute.THEME_EDITOR -> {
                        pendingOpGeneration++
                        editingDraft = null
                        settingsRoute = SettingsRoute.THEME_MANAGER
                    }
                    SettingsRoute.THEME_MANAGER -> {
                        pendingOpGeneration++
                        settingsRoute = SettingsRoute.SETTINGS
                    }
                    SettingsRoute.SETTINGS -> {
                        settingsRoute = SettingsRoute.NONE
                    }
                    SettingsRoute.NONE -> Unit
                }
            }

            val importThemeLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument(),
            ) { uri: Uri? ->
                if (uri != null) {
                    themeViewModel.importThemeFromUri(uri)
                }
            }

            val exportThemeLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.CreateDocument("application/json"),
            ) { uri: Uri? ->
                val target = pendingExportPreset
                pendingExportPreset = null
                if (uri != null && target != null) {
                    themeViewModel.exportThemeToUri(target, uri)
                }
            }

            MindTheme(resolvedTheme = resolvedTheme) {
                Surface(
                    modifier = Modifier.fillMaxSize()
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .focusProperties {
                                    canFocus = !isSettingsOpen
                                    if (isSettingsOpen) {
                                        onEnter = { cancelFocusChange() }
                                    }
                                }
                                .semantics {
                                    if (isSettingsOpen) {
                                        hideFromAccessibility()
                                    }
                                },
                        ) {
                            SqlWorkspace(
                                isOverlayOpen = isSettingsOpen,
                                onOpenSettings = {
                                    focusManager.clearFocus(force = true)
                                    keyboardController?.hide()
                                    settingsRoute = SettingsRoute.SETTINGS
                                },
                            )
                        }

                        when (settingsRoute) {
                            SettingsRoute.NONE -> Unit
                            SettingsRoute.SETTINGS -> {
                                ThemeSettingsScreen(
                                    presets = presets,
                                    selection = themeSelection,
                                    onSelectAppearanceMode = themeViewModel::setAppearanceMode,
                                    onSelectPreset = themeViewModel::selectPreset,
                                    onOpenThemeManager = { settingsRoute = SettingsRoute.THEME_MANAGER },
                                    onBack = { settingsRoute = SettingsRoute.NONE },
                                    beautifyOptions = beautifyOptions,
                                    uglifyOptions = uglifyOptions,
                                    onUpdateBeautifyOptions = editorViewModel::updateBeautifyOptions,
                                    onUpdateUglifyOptions = editorViewModel::updateUglifyOptions,
                                    confirmDestructiveQueries = editorPreferences.confirmDestructiveQueries,
                                    onUpdateConfirmDestructiveQueries = { enabled ->
                                        editorViewModel.updatePreferences(
                                            editorPreferences.copy(confirmDestructiveQueries = enabled),
                                        )
                                    },
                                )
                            }
                            SettingsRoute.THEME_MANAGER -> {
                                ThemeManagerScreen(
                                    presets = presets,
                                    selectedPresetId = themeSelection.selectedPresetId,
                                    feedbackMessage = feedbackMessage,
                                    isDarkMode = resolvedTheme.isDark,
                                    onClearFeedback = themeViewModel::clearFeedback,
                                    onSelectPreset = themeViewModel::selectPreset,
                                    onCreateTheme = {
                                        editingDraft = themeViewModel.newBlankCustomDraft()
                                        settingsRoute = SettingsRoute.THEME_EDITOR
                                    },
                                    onEditTheme = { preset ->
                                        editingDraft = preset
                                        settingsRoute = SettingsRoute.THEME_EDITOR
                                    },
                                    onDuplicateTheme = { source ->
                                        val opGen = ++pendingOpGeneration
                                        themeViewModel.duplicatePreset(source) { copy ->
                                            if (opGen == pendingOpGeneration && settingsRoute == SettingsRoute.THEME_MANAGER) {
                                                editingDraft = copy
                                                settingsRoute = SettingsRoute.THEME_EDITOR
                                            }
                                        }
                                    },
                                    onDeleteTheme = themeViewModel::deleteCustomTheme,
                                    onImportTheme = {
                                        importThemeLauncher.launch(arrayOf("application/json", "*/*"))
                                    },
                                    onExportTheme = { preset ->
                                        pendingExportPreset = preset
                                        val fileSlug = preset.name.lowercase().replace(Regex("[^a-z0-9]+"), "_")
                                        exportThemeLauncher.launch("${fileSlug}_theme.json")
                                    },
                                    onBack = {
                                        pendingOpGeneration++
                                        settingsRoute = SettingsRoute.SETTINGS
                                    },
                                )
                            }
                            SettingsRoute.THEME_EDITOR -> {
                                val draft = editingDraft
                                if (draft != null) {
                                    ThemeEditorScreen(
                                        initialPreset = draft,
                                        feedbackMessage = feedbackMessage,
                                        onClearFeedback = themeViewModel::clearFeedback,
                                        onSave = { updated ->
                                            val opGen = ++pendingOpGeneration
                                            themeViewModel.saveCustomTheme(updated, selectAfterSave = true) {
                                                if (opGen == pendingOpGeneration && settingsRoute == SettingsRoute.THEME_EDITOR) {
                                                    editingDraft = null
                                                    settingsRoute = SettingsRoute.THEME_MANAGER
                                                }
                                            }
                                        },
                                        onCancel = {
                                            pendingOpGeneration++
                                            editingDraft = null
                                            settingsRoute = SettingsRoute.THEME_MANAGER
                                        },
                                    )
                                } else {
                                    settingsRoute = SettingsRoute.THEME_MANAGER
                                }
                            }
                        }

                        if (needsComposeSplash) {
                            AnimatedVisibility(
                                visible = showSplash,
                                enter = fadeIn(animationSpec = tween(150)),
                                exit = fadeOut(animationSpec = tween(320)) + scaleOut(
                                    targetScale = 1.08f,
                                    animationSpec = tween(320),
                                ),
                            ) {
                                MindSplashScreen(
                                    onFinished = { showSplash = false },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
