package com.mysteriouszero.mind.feature.theme.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.mysteriouszero.mind.core.designsystem.LiquidGlassTopAppBar
import com.mysteriouszero.mind.core.designsystem.liquidGlassBackdropSource
import com.mysteriouszero.mind.core.designsystem.rememberLiquidGlassBackdropState
import com.mysteriouszero.mind.core.designsystem.MindSegmentedPillSelector
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.mysteriouszero.mind.core.designsystem.MindCompactTextField
import com.mysteriouszero.mind.core.designsystem.mindFilledButtonColors
import com.mysteriouszero.mind.feature.theme.model.ResolvedTheme
import com.mysteriouszero.mind.feature.theme.model.ThemeColorCategory
import com.mysteriouszero.mind.feature.theme.model.ThemeColorToken
import com.mysteriouszero.mind.feature.theme.model.ThemeColors
import com.mysteriouszero.mind.feature.theme.model.ThemePreset
import com.mysteriouszero.mind.feature.theme.model.ThemeVariant
import com.mysteriouszero.mind.feature.theme.presets.BundledThemePresets
import com.mysteriouszero.mind.feature.theme.repository.ThemeSerializer
import kotlin.math.roundToInt

private enum class VariantOption(val label: String) {
    LIGHT("Light"),
    DARK("Dark"),
    BOTH("Both"),
}

private val derivedTokenParents = mapOf(
    ThemeColorToken.BUTTON to ThemeColorToken.PRIMARY,
    ThemeColorToken.ERROR to ThemeColorToken.ERROR_DIAGNOSTIC,
    ThemeColorToken.WARNING to ThemeColorToken.WARNING_DIAGNOSTIC,
)

private val parentToDerivedTokens = mapOf(
    ThemeColorToken.PRIMARY to listOf(ThemeColorToken.BUTTON),
    ThemeColorToken.ERROR_DIAGNOSTIC to listOf(ThemeColorToken.ERROR),
    ThemeColorToken.WARNING_DIAGNOSTIC to listOf(ThemeColorToken.WARNING),
)

private fun initialOverridesFor(variant: ThemeVariant?): Set<ThemeColorToken> {
    if (variant == null) return emptySet()
    return derivedTokenParents.entries.mapNotNull { (child, parent) ->
        if (variant.colors.get(child) != variant.colors.get(parent)) child else null
    }.toSet()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThemeEditorScreen(
    initialPreset: ThemePreset,
    feedbackMessage: String? = null,
    onClearFeedback: () -> Unit = {},
    onSave: (ThemePreset) -> Unit,
    onCancel: () -> Unit,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(feedbackMessage) {
        if (!feedbackMessage.isNullOrBlank()) {
            snackbarHostState.showSnackbar(feedbackMessage)
            onClearFeedback()
        }
    }
    val variantSaver = remember {
        Saver<ThemeVariant?, String>(
            save = { variant ->
                variant?.let {
                    ThemeSerializer.encode(ThemePreset(id = "v", name = "v", light = it), pretty = false)
                } ?: ""
            },
            restore = { encoded ->
                if (encoded.isEmpty()) null else ThemeSerializer.decode(encoded).getOrNull()?.light
            },
        )
    }
    val tokenSetSaver = remember {
        Saver<Set<ThemeColorToken>, String>(
            save = { tokens -> tokens.joinToString(",") { it.name } },
            restore = { encoded ->
                if (encoded.isEmpty()) {
                    emptySet()
                } else {
                    encoded.split(",").mapNotNull { tokenName ->
                        runCatching { ThemeColorToken.valueOf(tokenName) }.getOrNull()
                    }.toSet()
                }
            },
        )
    }

    var name by rememberSaveable(initialPreset.id) { mutableStateOf(initialPreset.name) }
    val baselineDescription = rememberSaveable(initialPreset.id) {
        initialPreset.description.orEmpty().trim().take(com.mysteriouszero.mind.feature.theme.engine.ThemeValidator.MAX_DESCRIPTION_LENGTH)
    }
    var description by rememberSaveable(initialPreset.id) { mutableStateOf(initialPreset.description.orEmpty()) }
    var lightVariant by rememberSaveable(initialPreset.id, stateSaver = variantSaver) {
        mutableStateOf(initialPreset.light)
    }
    var darkVariant by rememberSaveable(initialPreset.id, stateSaver = variantSaver) {
        mutableStateOf(initialPreset.dark)
    }
    var cachedLightVariant by rememberSaveable(initialPreset.id, stateSaver = variantSaver) {
        mutableStateOf(initialPreset.light)
    }
    var cachedDarkVariant by rememberSaveable(initialPreset.id, stateSaver = variantSaver) {
        mutableStateOf(initialPreset.dark)
    }
    var editingDark by rememberSaveable(initialPreset.id) {
        mutableStateOf(initialPreset.dark != null || initialPreset.light == null)
    }
    var overriddenLight by rememberSaveable(initialPreset.id, stateSaver = tokenSetSaver) {
        mutableStateOf(initialOverridesFor(initialPreset.light))
    }
    var overriddenDark by rememberSaveable(initialPreset.id, stateSaver = tokenSetSaver) {
        mutableStateOf(initialOverridesFor(initialPreset.dark))
    }
    var expandedCategories by remember(initialPreset.id) {
        mutableStateOf(setOf(ThemeColorCategory.APPLICATION))
    }
    var editingToken by remember { mutableStateOf<ThemeColorToken?>(null) }
    var showResetConfirm by remember { mutableStateOf(false) }
    var showDiscardConfirm by remember { mutableStateOf(false) }

    val draftPreset = ThemePreset(
        id = initialPreset.id,
        name = name.trim().ifBlank { "Untitled Theme" },
        description = description.trim().ifBlank { null },
        schemaVersion = initialPreset.schemaVersion,
        light = lightVariant,
        dark = darkVariant,
        isBuiltIn = false,
    )

    val hasUnsavedChanges = name.trim() != initialPreset.name.trim() ||
        description.trim() != baselineDescription ||
        lightVariant != initialPreset.light ||
        darkVariant != initialPreset.dark

    val attemptBack: () -> Unit = {
        if (hasUnsavedChanges) {
            showDiscardConfirm = true
        } else {
            onCancel()
        }
    }

    BackHandler(enabled = hasUnsavedChanges) {
        showDiscardConfirm = true
    }

    val activeVariant = if (editingDark) {
        darkVariant ?: lightVariant ?: BundledThemePresets.Adwaita.dark!!
    } else {
        lightVariant ?: darkVariant ?: BundledThemePresets.Adwaita.light!!
    }
    val resetBaseColors = if (editingDark) {
        initialPreset.dark?.colors ?: BundledThemePresets.Adwaita.dark!!.colors
    } else {
        initialPreset.light?.colors ?: BundledThemePresets.Adwaita.light!!.colors
    }
    val activeOverrides = if (editingDark) overriddenDark else overriddenLight

    val previewResolved = ResolvedTheme(
        preset = draftPreset,
        variant = activeVariant,
        isDark = if (editingDark) darkVariant != null else lightVariant == null,
    )

    val canSave = name.isNotBlank() && (lightVariant != null || darkVariant != null)
    val variantOption = when {
        lightVariant != null && darkVariant != null -> VariantOption.BOTH
        darkVariant != null -> VariantOption.DARK
        else -> VariantOption.LIGHT
    }

    val backdropState = rememberLiquidGlassBackdropState()

    Scaffold(
        contentWindowInsets = ScaffoldDefaults.contentWindowInsets.exclude(WindowInsets.navigationBars),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            LiquidGlassTopAppBar(
                backdropState = backdropState,
                title = { Text("Edit Theme") },
                navigationIcon = {
                    IconButton(onClick = attemptBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    Button(
                        enabled = canSave,
                        onClick = { onSave(draftPreset) },
                        colors = mindFilledButtonColors(),
                        modifier = Modifier.padding(end = 8.dp),
                    ) {
                        Text("Save")
                    }
                },
            )
        },
    ) { padding ->
        val navBottomPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .liquidGlassBackdropSource(backdropState)
                .padding(bottom = padding.calculateBottomPadding())
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(
                top = padding.calculateTopPadding() + 10.dp,
                bottom = 16.dp + navBottomPadding,
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                MindCompactTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = "Theme name",
                    modifier = Modifier.fillMaxWidth(),
                )
            }
                    item {
                        MindCompactTextField(
                            value = description,
                            onValueChange = { description = it },
                            label = "Description (optional)",
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Variants",
                                style = MaterialTheme.typography.labelLarge,
                            )
                            MindSegmentedPillSelector(
                                options = VariantOption.entries,
                                selectedOption = variantOption,
                                onSelectOption = { option ->
                                    when (option) {
                                        VariantOption.LIGHT -> {
                                            if (darkVariant != null) {
                                                cachedDarkVariant = darkVariant
                                            }
                                            if (lightVariant == null) {
                                                lightVariant = cachedLightVariant ?: initialPreset.light ?: BundledThemePresets.Adwaita.light
                                            }
                                            darkVariant = null
                                            editingDark = false
                                        }
                                        VariantOption.DARK -> {
                                            if (lightVariant != null) {
                                                cachedLightVariant = lightVariant
                                            }
                                            if (darkVariant == null) {
                                                darkVariant = cachedDarkVariant ?: initialPreset.dark ?: BundledThemePresets.Adwaita.dark
                                            }
                                            lightVariant = null
                                            editingDark = true
                                        }
                                        VariantOption.BOTH -> {
                                            if (lightVariant == null) {
                                                lightVariant = cachedLightVariant ?: initialPreset.light ?: BundledThemePresets.Adwaita.light
                                            }
                                            if (darkVariant == null) {
                                                darkVariant = cachedDarkVariant ?: initialPreset.dark ?: BundledThemePresets.Adwaita.dark
                                            }
                                        }
                                    }
                                },
                                labelFor = { it.label },
                            )
                        }
                    }

                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (variantOption == VariantOption.BOTH) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(
                                        selected = !editingDark,
                                        onClick = { editingDark = false },
                                        shape = CircleShape,
                                        label = { Text("Light") },
                                    )
                                    FilterChip(
                                        selected = editingDark,
                                        onClick = { editingDark = true },
                                        shape = CircleShape,
                                        label = { Text("Dark") },
                                    )
                                }
                            } else {
                                Spacer(Modifier.size(1.dp))
                            }
                            TextButton(onClick = { showResetConfirm = true }) {
                                Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.size(4.dp))
                                Text("Reset Variant")
                            }
                        }
                    }

                ThemeColorCategory.entries.forEach { category ->
                    val categoryTokens = ThemeColorToken.entries.filter { it.category == category }
                    if (categoryTokens.isEmpty()) return@forEach

                    val isExpanded = category in expandedCategories
                    item(key = "cat_${category.name}") {
                        HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    expandedCategories = if (category in expandedCategories) {
                                        expandedCategories - category
                                    } else {
                                        expandedCategories + category
                                    }
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = if (isExpanded) {
                                    Icons.Rounded.KeyboardArrowDown
                                } else {
                                    Icons.AutoMirrored.Rounded.KeyboardArrowRight
                                },
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "${category.label} (${categoryTokens.size})",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    if (isExpanded) {
                        item(key = "preview_${category.name}") {
                            ThemeSectionPreview(
                                category = category,
                                resolvedTheme = previewResolved,
                                modifier = Modifier.padding(vertical = 4.dp),
                            )
                        }
                        items(categoryTokens, key = { it.key }) { token ->
                            val argb = activeVariant.colors.get(token)
                            val parentToken = derivedTokenParents[token]
                            val isInherited = parentToken != null && token !in activeOverrides

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { editingToken = token }
                                    .padding(vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(Color(argb))
                                        .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = token.label,
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                    if (parentToken != null) {
                                        Text(
                                            text = if (isInherited) {
                                                "Inherited from ${parentToken.label}"
                                            } else {
                                                "Overridden (tap to edit or inherit)"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                Text(
                                    text = ThemeColors.formatHexColor(argb),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                item { Spacer(Modifier.height(16.dp)) }
            }
        }

    editingToken?.let { token ->
        val currentArgb = activeVariant.colors.get(token)
        val defaultArgb = resetBaseColors.get(token)
        val parentToken = derivedTokenParents[token]
        val isInherited = parentToken != null && token !in activeOverrides
        ColorPickerDialog(
            title = token.label,
            initialArgb = currentArgb,
            resetArgb = defaultArgb,
            parentLabel = parentToken?.label,
            isInherited = isInherited,
            onInheritFromParent = if (parentToken != null) {
                {
                    val parentArgb = activeVariant.colors.get(parentToken)
                    val updatedColors = activeVariant.colors.withToken(token, parentArgb)
                    if (editingDark) {
                        darkVariant = ThemeVariant(updatedColors)
                        overriddenDark = overriddenDark - token
                    } else {
                        lightVariant = ThemeVariant(updatedColors)
                        overriddenLight = overriddenLight - token
                    }
                    editingToken = null
                }
            } else {
                null
            },
            onApply = { newArgb ->
                var updatedColors = activeVariant.colors.withToken(token, newArgb)
                val overrides = if (editingDark) overriddenDark else overriddenLight
                val nextOverrides = if (parentToken != null) overrides + token else overrides

                parentToDerivedTokens[token]?.forEach { child ->
                    if (child !in nextOverrides) {
                        updatedColors = updatedColors.withToken(child, newArgb)
                    }
                }

                if (editingDark) {
                    darkVariant = ThemeVariant(updatedColors)
                    overriddenDark = nextOverrides
                } else {
                    lightVariant = ThemeVariant(updatedColors)
                    overriddenLight = nextOverrides
                }
                editingToken = null
            },
            onDismiss = { editingToken = null },
        )
    }

    if (showResetConfirm) {
        val variantLabel = if (editingDark) "Dark" else "Light"
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = { Text("Reset $variantLabel variant?") },
            text = { Text("This will restore all colors in the $variantLabel variant to their defaults.") },
            confirmButton = {
                Button(
                    colors = mindFilledButtonColors(),
                    onClick = {
                        if (editingDark) {
                        darkVariant = ThemeVariant(resetBaseColors)
                        overriddenDark = initialOverridesFor(darkVariant)
                    } else {
                        lightVariant = ThemeVariant(resetBaseColors)
                        overriddenLight = initialOverridesFor(lightVariant)
                    }
                    showResetConfirm = false
                }) {
                    Text("Reset")
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) {
                    Text("Cancel")
                }
            },
        )
    }

    if (showDiscardConfirm) {
        AlertDialog(
            onDismissRequest = { showDiscardConfirm = false },
            title = { Text("Discard unsaved changes?") },
            text = { Text("You have unsaved edits to this theme. Discard them and go back?") },
            confirmButton = {
                Button(
                    colors = mindFilledButtonColors(),
                    onClick = {
                        showDiscardConfirm = false
                        onCancel()
                    },
                ) {
                    Text("Discard")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardConfirm = false }) {
                    Text("Keep editing")
                }
            },
        )
    }
}

@Composable
private fun ColorPickerDialog(
    title: String,
    initialArgb: Long,
    resetArgb: Long,
    parentLabel: String? = null,
    isInherited: Boolean = false,
    onInheritFromParent: (() -> Unit)? = null,
    onApply: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val redState = remember(initialArgb) {
        SliderState(value = ((initialArgb ushr 16) and 0xFF) / 255f)
    }
    val greenState = remember(initialArgb) {
        SliderState(value = ((initialArgb ushr 8) and 0xFF) / 255f)
    }
    val blueState = remember(initialArgb) {
        SliderState(value = (initialArgb and 0xFF) / 255f)
    }
    var hexText by remember(initialArgb) { mutableStateOf(ThemeColors.formatHexColor(initialArgb)) }

    fun syncHexFromRgb() {
        val currentAlpha = ((ThemeColors.parseHexColor(hexText) ?: initialArgb) ushr 24) and 0xFFL
        val r = (redState.value * 255f).roundToInt().coerceIn(0, 255)
        val g = (greenState.value * 255f).roundToInt().coerceIn(0, 255)
        val b = (blueState.value * 255f).roundToInt().coerceIn(0, 255)
        val argb = (currentAlpha shl 24) or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong()
        hexText = ThemeColors.formatHexColor(argb)
    }

    val parsedArgb = ThemeColors.parseHexColor(hexText)
    val effectiveArgb = parsedArgb ?: initialArgb

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (parentLabel != null && onInheritFromParent != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (isInherited) "Inheriting $parentLabel" else "Overriding $parentLabel",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (!isInherited) {
                            TextButton(onClick = onInheritFromParent) {
                                Text("Use $parentLabel")
                            }
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color(effectiveArgb))
                            .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
                    )
                    MindCompactTextField(
                        value = hexText,
                        onValueChange = { input ->
                            hexText = input
                            ThemeColors.parseHexColor(input)?.let { argb ->
                                redState.value = ((argb ushr 16) and 0xFF) / 255f
                                greenState.value = ((argb ushr 8) and 0xFF) / 255f
                                blueState.value = (argb and 0xFF) / 255f
                            }
                        },
                        label = "Hex (#RRGGBB)",
                        isError = parsedArgb == null,
                        modifier = Modifier.weight(1f),
                    )
                }

                Text("Red: ${(redState.value * 255f).roundToInt()}", style = MaterialTheme.typography.labelSmall)
                Slider(
                    state = redState,
                    onValueChange = {
                        redState.value = it
                        syncHexFromRgb()
                    },
                )
                Text("Green: ${(greenState.value * 255f).roundToInt()}", style = MaterialTheme.typography.labelSmall)
                Slider(
                    state = greenState,
                    onValueChange = {
                        greenState.value = it
                        syncHexFromRgb()
                    },
                )
                Text("Blue: ${(blueState.value * 255f).roundToInt()}", style = MaterialTheme.typography.labelSmall)
                Slider(
                    state = blueState,
                    onValueChange = {
                        blueState.value = it
                        syncHexFromRgb()
                    },
                )
            }
        },
        confirmButton = {
            Button(
                enabled = parsedArgb != null,
                colors = mindFilledButtonColors(),
                onClick = { parsedArgb?.let(onApply) },
            ) {
                Text("Apply")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    onClick = {
                        redState.value = ((resetArgb ushr 16) and 0xFF) / 255f
                        greenState.value = ((resetArgb ushr 8) and 0xFF) / 255f
                        blueState.value = (resetArgb and 0xFF) / 255f
                        hexText = ThemeColors.formatHexColor(resetArgb)
                    },
                ) {
                    Text("Reset")
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
            }
        },
    )
}
