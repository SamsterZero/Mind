package com.mysteriouszero.mind.feature.theme.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.mysteriouszero.mind.feature.theme.engine.ThemeResolver
import com.mysteriouszero.mind.feature.theme.model.AppearanceMode
import com.mysteriouszero.mind.feature.theme.model.ThemePreset
import com.mysteriouszero.mind.feature.theme.model.ThemeSelectionState
import com.mysteriouszero.mind.feature.theme.presets.BundledThemePresets

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThemeSettingsScreen(
    presets: List<ThemePreset>,
    selection: ThemeSelectionState,
    onSelectAppearanceMode: (AppearanceMode) -> Unit,
    onSelectPreset: (String) -> Unit,
    onOpenThemeManager: () -> Unit,
    onBack: () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val activePreset = presets.firstOrNull { it.id == selection.selectedPresetId }
        ?: BundledThemePresets.defaultPreset
    val resolved = ThemeResolver.resolve(
        preset = activePreset,
        mode = selection.appearanceMode,
        systemIsDark = systemDark,
        fallbackPreset = BundledThemePresets.defaultPreset,
    )
    var dropdownExpanded by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = "Appearance",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Appearance Mode",
                    style = MaterialTheme.typography.labelLarge,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AppearanceMode.entries.forEach { mode ->
                        FilterChip(
                            selected = selection.appearanceMode == mode,
                            onClick = { onSelectAppearanceMode(mode) },
                            shape = CircleShape,
                            label = { Text(mode.label) },
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Theme Preset",
                    style = MaterialTheme.typography.labelLarge,
                )
                ExposedDropdownMenuBox(
                    expanded = dropdownExpanded,
                    onExpandedChange = { dropdownExpanded = it },
                ) {
                    OutlinedTextField(
                        value = activePreset.name,
                        onValueChange = {},
                        readOnly = true,
                        singleLine = true,
                        supportingText = {
                            val variants = buildList {
                                if (activePreset.hasLight) add("Light")
                                if (activePreset.hasDark) add("Dark")
                            }.joinToString(" + ")
                            Text(
                                "Variants: $variants • Active: ${if (resolved.isDark) "Dark" else "Light"}",
                            )
                        },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = dropdownExpanded) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
                    )
                    DropdownMenu(
                        expanded = dropdownExpanded,
                        onDismissRequest = { dropdownExpanded = false },
                    ) {
                        presets.forEach { preset ->
                            val swatchColors = (preset.dark ?: preset.light)?.colors
                            DropdownMenuItem(
                                text = {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        if (swatchColors != null) {
                                            Box(
                                                modifier = Modifier
                                                    .size(12.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(swatchColors.primary)),
                                            )
                                        }
                                        Column {
                                            Text(preset.name, style = MaterialTheme.typography.bodyMedium)
                                            val tag = buildList {
                                                if (preset.hasLight) add("Light")
                                                if (preset.hasDark) add("Dark")
                                                if (!preset.isBuiltIn) add("Custom")
                                            }.joinToString(" • ")
                                            Text(
                                                tag,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                },
                                onClick = {
                                    onSelectPreset(preset.id)
                                    dropdownExpanded = false
                                },
                            )
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = onOpenThemeManager,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Rounded.Palette, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text("Manage Themes")
            }

            HorizontalDivider()

            Text(
                text = "Live Preview",
                style = MaterialTheme.typography.labelLarge,
            )
            ThemePreviewCard(resolvedTheme = resolved)
            Spacer(Modifier.height(12.dp))
        }
    }
}
