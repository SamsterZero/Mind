package com.mysteriouszero.mind.feature.theme.ui

import android.content.Context
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.mysteriouszero.mind.core.designsystem.LiquidGlassTopAppBar
import com.mysteriouszero.mind.core.designsystem.liquidGlassBackdropSource
import com.mysteriouszero.mind.core.designsystem.rememberLiquidGlassBackdropState
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mysteriouszero.mind.feature.theme.model.ThemePreset
import com.mysteriouszero.mind.feature.theme.presets.BundledThemePresets

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThemeManagerScreen(
    presets: List<ThemePreset>,
    selectedPresetId: String,
    feedbackMessage: String?,
    isDarkMode: Boolean = false,
    onClearFeedback: () -> Unit,
    onSelectPreset: (String) -> Unit,
    onCreateTheme: () -> Unit,
    onEditTheme: (ThemePreset) -> Unit,
    onDuplicateTheme: (ThemePreset) -> Unit,
    onDeleteTheme: (ThemePreset) -> Unit,
    onImportTheme: () -> Unit,
    onExportTheme: (ThemePreset) -> Unit,
    onBack: () -> Unit,
) {
    val builtIns = presets.filter { it.isBuiltIn }
    val customs = presets.filter { !it.isBuiltIn }
    var pendingDelete by remember { mutableStateOf<ThemePreset?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(feedbackMessage) {
        if (feedbackMessage != null) {
            snackbarHostState.showSnackbar(feedbackMessage)
            onClearFeedback()
        }
    }

    val backdropState = rememberLiquidGlassBackdropState()

    Scaffold(
        contentWindowInsets = ScaffoldDefaults.contentWindowInsets.exclude(WindowInsets.navigationBars),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            LiquidGlassTopAppBar(
                backdropState = backdropState,
                title = { Text("Manage Themes") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    TextButton(onClick = onImportTheme) {
                        Icon(
                            imageVector = Icons.Rounded.Upload,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.size(4.dp))
                        Text("Import")
                    }
                    IconButton(onClick = onCreateTheme) {
                        Icon(Icons.Rounded.Add, contentDescription = "Create theme")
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
                top = padding.calculateTopPadding() + 8.dp,
                bottom = 16.dp + navBottomPadding,
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Text(
                    text = "Custom Themes",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            if (customs.isEmpty()) {
                item {
                    Text(
                        text = "No custom themes yet. Tap + to create one or duplicate a built-in preset.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                }
            } else {
                items(customs, key = { it.id }) { preset ->
                    ThemePresetRow(
                        preset = preset,
                        isSelected = preset.id == selectedPresetId,
                        isDarkMode = isDarkMode,
                        onSelect = { onSelectPreset(preset.id) },
                        onEdit = { onEditTheme(preset) },
                        onDuplicate = { onDuplicateTheme(preset) },
                        onExport = { onExportTheme(preset) },
                        onDelete = { pendingDelete = preset },
                    )
                }
            }

            item {
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                Text(
                    text = "Built-in Themes",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            items(builtIns, key = { it.id }) { preset ->
                ThemePresetRow(
                    preset = preset,
                    isSelected = preset.id == selectedPresetId,
                    isDarkMode = isDarkMode,
                    onSelect = { onSelectPreset(preset.id) },
                    onEdit = null,
                    onDuplicate = { onDuplicateTheme(preset) },
                    onExport = { onExportTheme(preset) },
                    onDelete = null,
                )
            }
        }
    }

    pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete '${target.name}'?") },
            text = {
                Text("This custom theme will be permanently deleted. If currently active, Mind will fall back to Adwaita.")
            },
            confirmButton = {
                Button(onClick = {
                    onDeleteTheme(target)
                    pendingDelete = null
                }) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text("Cancel")
                }
            },
        )
    }
}

internal fun resolvePresetSwatchDots(
    preset: ThemePreset,
    isDarkMode: Boolean,
    context: Context,
): Triple<Color, Color, Color>? {
    if (preset.id == BundledThemePresets.Dynamic.id && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val scheme = if (isDarkMode) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        return Triple(scheme.background, scheme.primary, scheme.tertiary)
    }
    val variant = if (isDarkMode) (preset.dark ?: preset.light) else (preset.light ?: preset.dark)
    val colors = variant?.colors ?: return null
    val third = if (colors.keyword != colors.primary) colors.keyword else colors.accent
    return Triple(Color(colors.background), Color(colors.primary), Color(third))
}

@Composable
private fun ThemePresetRow(
    preset: ThemePreset,
    isSelected: Boolean,
    isDarkMode: Boolean,
    onSelect: () -> Unit,
    onEdit: (() -> Unit)?,
    onDuplicate: () -> Unit,
    onExport: () -> Unit,
    onDelete: (() -> Unit)?,
) {
    val context = LocalContext.current
    val dots = remember(preset, isDarkMode) {
        resolvePresetSwatchDots(preset, isDarkMode, context)
    }
    var menuExpanded by remember(preset.id) { mutableStateOf(false) }

    Surface(
        shape = MaterialTheme.shapes.small,
        tonalElevation = if (isSelected) 3.dp else 1.dp,
        border = if (isSelected) {
            BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
        } else {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
        },
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (dots != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    Box(modifier = Modifier.size(12.dp).clip(CircleShape).background(dots.first))
                    Box(modifier = Modifier.size(12.dp).clip(CircleShape).background(dots.second))
                    Box(modifier = Modifier.size(12.dp).clip(CircleShape).background(dots.third))
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = preset.name,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    )
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Active",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
                val variantsLabel = buildList {
                    if (preset.hasLight) add("Light")
                    if (preset.hasDark) add("Dark")
                }.joinToString(" • ")
                Text(
                    text = variantsLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (onEdit != null) {
                IconButton(onClick = onEdit, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Rounded.Edit, contentDescription = "Edit ${preset.name}", modifier = Modifier.size(18.dp))
                }
            }
            Box {
                IconButton(onClick = { menuExpanded = true }, modifier = Modifier.size(34.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "More actions for ${preset.name}",
                        modifier = Modifier.size(18.dp),
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    DropdownMenuItem(
                        text = { Text("Duplicate") },
                        leadingIcon = {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null)
                        },
                        onClick = {
                            menuExpanded = false
                            onDuplicate()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Export") },
                        leadingIcon = {
                            Icon(Icons.Rounded.Download, contentDescription = null)
                        },
                        onClick = {
                            menuExpanded = false
                            onExport()
                        },
                    )
                    if (onDelete != null) {
                        DropdownMenuItem(
                            text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = {
                                Icon(
                                    Icons.Rounded.Delete,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onDelete()
                            },
                        )
                    }
                }
            }
        }
    }
}
