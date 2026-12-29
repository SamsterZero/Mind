package com.mysteriouszero.mind.feature.theme.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.mysteriouszero.mind.feature.theme.model.ResolvedTheme
import com.mysteriouszero.mind.feature.theme.model.ThemeColorCategory
import com.mysteriouszero.mind.feature.theme.model.ThemeColorToken
import com.mysteriouszero.mind.feature.theme.model.ThemeColors
import com.mysteriouszero.mind.feature.theme.model.ThemePreset
import com.mysteriouszero.mind.feature.theme.model.ThemeVariant
import com.mysteriouszero.mind.feature.theme.presets.BundledThemePresets

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThemeEditorScreen(
    initialPreset: ThemePreset,
    onSave: (ThemePreset) -> Unit,
    onCancel: () -> Unit,
) {
    var name by remember(initialPreset.id) { mutableStateOf(initialPreset.name) }
    var description by remember(initialPreset.id) { mutableStateOf(initialPreset.description.orEmpty()) }
    var lightVariant by remember(initialPreset.id) { mutableStateOf(initialPreset.light) }
    var darkVariant by remember(initialPreset.id) { mutableStateOf(initialPreset.dark) }
    var editingDark by remember(initialPreset.id) {
        mutableStateOf(initialPreset.dark != null || initialPreset.light == null)
    }
    var editingToken by remember { mutableStateOf<ThemeColorToken?>(null) }

    val draftPreset = ThemePreset(
        id = initialPreset.id,
        name = name.trim().ifBlank { "Untitled Theme" },
        description = description.trim().ifBlank { null },
        schemaVersion = initialPreset.schemaVersion,
        light = lightVariant,
        dark = darkVariant,
        isBuiltIn = false,
    )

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

    val previewResolved = ResolvedTheme(
        preset = draftPreset,
        variant = activeVariant,
        isDark = if (editingDark) darkVariant != null else lightVariant == null,
    )

    val canSave = name.isNotBlank() && (lightVariant != null || darkVariant != null)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Edit Theme") },
                navigationIcon = {
                    IconButton(onClick = onCancel) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Cancel")
                    }
                },
                actions = {
                    TextButton(onClick = onCancel) {
                        Text("Cancel")
                    }
                    Button(
                        enabled = canSave,
                        onClick = { onSave(draftPreset) },
                        modifier = Modifier.padding(end = 8.dp),
                    ) {
                        Text("Save")
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Theme name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Light Variant", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = lightVariant != null,
                        onCheckedChange = { enabled ->
                            if (enabled) {
                                lightVariant = initialPreset.light ?: BundledThemePresets.Adwaita.light
                                editingDark = false
                            } else if (darkVariant != null) {
                                lightVariant = null
                                editingDark = true
                            }
                        },
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Dark Variant", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = darkVariant != null,
                        onCheckedChange = { enabled ->
                            if (enabled) {
                                darkVariant = initialPreset.dark ?: BundledThemePresets.Adwaita.dark
                                editingDark = true
                            } else if (lightVariant != null) {
                                darkVariant = null
                                editingDark = false
                            }
                        },
                    )
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (lightVariant != null) {
                            FilterChip(
                                selected = !editingDark,
                                onClick = { editingDark = false },
                                shape = CircleShape,
                                label = { Text("Light") },
                            )
                        }
                        if (darkVariant != null) {
                            FilterChip(
                                selected = editingDark,
                                onClick = { editingDark = true },
                                shape = CircleShape,
                                label = { Text("Dark") },
                            )
                        }
                    }
                    TextButton(
                        onClick = {
                            if (editingDark) {
                                darkVariant = ThemeVariant(resetBaseColors)
                            } else {
                                lightVariant = ThemeVariant(resetBaseColors)
                            }
                        },
                    ) {
                        Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.size(4.dp))
                        Text("Reset Variant")
                    }
                }
            }

            item {
                ThemePreviewCard(resolvedTheme = previewResolved)
            }

            ThemeColorCategory.entries.forEach { category ->
                item {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    Text(
                        text = category.label,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                val tokens = ThemeColorToken.entries.filter { it.category == category }
                items(tokens, key = { it.key }) { token ->
                    val argb = activeVariant.colors.get(token)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { editingToken = token }
                            .padding(vertical = 8.dp),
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
                        Text(
                            text = token.label,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = ThemeColors.formatHexColor(argb),
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            item { Spacer(Modifier.height(24.dp)) }
        }
    }

    editingToken?.let { token ->
        val currentArgb = activeVariant.colors.get(token)
        val defaultArgb = resetBaseColors.get(token)
        ColorPickerDialog(
            title = token.label,
            initialArgb = currentArgb,
            resetArgb = defaultArgb,
            onApply = { newArgb ->
                val updatedColors = activeVariant.colors.withToken(token, newArgb)
                if (editingDark) {
                    darkVariant = ThemeVariant(updatedColors)
                } else {
                    lightVariant = ThemeVariant(updatedColors)
                }
                editingToken = null
            },
            onDismiss = { editingToken = null },
        )
    }
}

@Composable
private fun ColorPickerDialog(
    title: String,
    initialArgb: Long,
    resetArgb: Long,
    onApply: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    var red by remember(initialArgb) { mutableFloatStateOf(((initialArgb ushr 16) and 0xFF).toFloat()) }
    var green by remember(initialArgb) { mutableFloatStateOf(((initialArgb ushr 8) and 0xFF).toFloat()) }
    var blue by remember(initialArgb) { mutableFloatStateOf((initialArgb and 0xFF).toFloat()) }
    var hexText by remember(initialArgb) { mutableStateOf(ThemeColors.formatHexColor(initialArgb)) }

    fun syncHexFromRgb() {
        val r = red.toInt().coerceIn(0, 255)
        val g = green.toInt().coerceIn(0, 255)
        val b = blue.toInt().coerceIn(0, 255)
        val argb = (0xFFL shl 24) or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong()
        hexText = ThemeColors.formatHexColor(argb)
    }

    val parsedArgb = ThemeColors.parseHexColor(hexText)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color(parsedArgb ?: initialArgb))
                            .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
                    )
                    OutlinedTextField(
                        value = hexText,
                        onValueChange = { input ->
                            hexText = input
                            ThemeColors.parseHexColor(input)?.let { argb ->
                                red = ((argb ushr 16) and 0xFF).toFloat()
                                green = ((argb ushr 8) and 0xFF).toFloat()
                                blue = (argb and 0xFF).toFloat()
                            }
                        },
                        label = { Text("Hex (#RRGGBB)") },
                        isError = parsedArgb == null,
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }

                Text("Red: ${red.toInt()}", style = MaterialTheme.typography.labelSmall)
                Slider(
                    value = red,
                    onValueChange = {
                        red = it
                        syncHexFromRgb()
                    },
                    valueRange = 0f..255f,
                )
                Text("Green: ${green.toInt()}", style = MaterialTheme.typography.labelSmall)
                Slider(
                    value = green,
                    onValueChange = {
                        green = it
                        syncHexFromRgb()
                    },
                    valueRange = 0f..255f,
                )
                Text("Blue: ${blue.toInt()}", style = MaterialTheme.typography.labelSmall)
                Slider(
                    value = blue,
                    onValueChange = {
                        blue = it
                        syncHexFromRgb()
                    },
                    valueRange = 0f..255f,
                )
            }
        },
        confirmButton = {
            Button(
                enabled = parsedArgb != null,
                onClick = { parsedArgb?.let(onApply) },
            ) {
                Text("Apply")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    onClick = {
                        red = ((resetArgb ushr 16) and 0xFF).toFloat()
                        green = ((resetArgb ushr 8) and 0xFF).toFloat()
                        blue = (resetArgb and 0xFF).toFloat()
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
