package com.mysteriouszero.mind.feature.theme.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mysteriouszero.mind.feature.theme.model.ThemePreset

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThemeManagerScreen(
    presets: List<ThemePreset>,
    selectedPresetId: String,
    feedbackMessage: String?,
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
    var pendingBuiltInCopy by remember { mutableStateOf<ThemePreset?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(feedbackMessage) {
        if (feedbackMessage != null) {
            snackbarHostState.showSnackbar(feedbackMessage)
            onClearFeedback()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Manage Themes") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = onImportTheme) {
                        Icon(Icons.Rounded.Upload, contentDescription = "Import theme JSON")
                    }
                    IconButton(onClick = onCreateTheme) {
                        Icon(Icons.Rounded.Add, contentDescription = "Create theme")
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
                    onSelect = { onSelectPreset(preset.id) },
                    onEdit = { pendingBuiltInCopy = preset },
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

    pendingBuiltInCopy?.let { builtIn ->
        AlertDialog(
            onDismissRequest = { pendingBuiltInCopy = null },
            title = { Text("Built-in Theme") },
            text = {
                Text("'${builtIn.name}' is a protected built-in preset. Create a custom copy to edit its colors?")
            },
            confirmButton = {
                Button(onClick = {
                    onDuplicateTheme(builtIn)
                    pendingBuiltInCopy = null
                }) {
                    Text("Create Custom Copy")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingBuiltInCopy = null }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun ThemePresetRow(
    preset: ThemePreset,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onExport: () -> Unit,
    onDelete: (() -> Unit)?,
) {
    val swatch = (preset.dark ?: preset.light)?.colors
    Surface(
        shape = MaterialTheme.shapes.small,
        tonalElevation = if (isSelected) 3.dp else 1.dp,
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
            if (swatch != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    Box(modifier = Modifier.size(12.dp).clip(CircleShape).background(Color(swatch.background)))
                    Box(modifier = Modifier.size(12.dp).clip(CircleShape).background(Color(swatch.primary)))
                    Box(modifier = Modifier.size(12.dp).clip(CircleShape).background(Color(swatch.keyword)))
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
            IconButton(onClick = onEdit, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Rounded.Edit, contentDescription = "Edit ${preset.name}", modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onDuplicate, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = "Duplicate ${preset.name}", modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onExport, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Rounded.Download, contentDescription = "Export ${preset.name}", modifier = Modifier.size(18.dp))
            }
            if (onDelete != null) {
                IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
                    Icon(
                        Icons.Rounded.Delete,
                        contentDescription = "Delete ${preset.name}",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}
