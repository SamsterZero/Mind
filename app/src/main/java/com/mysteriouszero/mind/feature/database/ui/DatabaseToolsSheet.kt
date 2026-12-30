package com.mysteriouszero.mind.feature.database.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.mysteriouszero.mind.core.designsystem.MindCompactTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.mysteriouszero.mind.feature.database.domain.AttachedDatabaseInfo
import com.mysteriouszero.mind.feature.database.domain.DatabaseProperties
import com.mysteriouszero.mind.feature.database.domain.ForeignKeyViolation
import com.mysteriouszero.mind.feature.database.domain.IntegrityCheckResult

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DatabaseToolsSheet(
    connectionName: String,
    isInMemory: Boolean,
    properties: DatabaseProperties?,
    integrityResult: IntegrityCheckResult?,
    fkViolations: List<ForeignKeyViolation>?,
    attachedDatabases: List<AttachedDatabaseInfo>,
    isRunning: Boolean,
    statusMessage: String?,
    onRunIntegrityCheck: () -> Unit,
    onRunForeignKeyCheck: () -> Unit,
    onRunVacuum: () -> Unit,
    onRunAnalyze: () -> Unit,
    onRunReindex: () -> Unit,
    onBackupDatabase: () -> Unit,
    onRestoreDatabase: () -> Unit,
    onAttachDatabase: (alias: String) -> Unit,
    onDetachDatabase: (alias: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden)
    var showRestoreConfirm by remember { mutableStateOf(false) }
    var showAttachDialog by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Database Tools", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = connectionName,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close tools")
                }
            }

            if (isRunning) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            statusMessage?.let { msg ->
                Surface(
                    shape = MaterialTheme.shapes.small,
                    tonalElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            }

            HorizontalDivider()

            // Properties
            Text("Properties", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            if (properties != null) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    tonalElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        PropertyRow("SQLite version", properties.engineVersion)
                        for ((k, v) in properties.details) {
                            PropertyRow(k, v)
                        }
                    }
                }
            }

            // Diagnostics
            Text("Diagnostics", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onRunIntegrityCheck, enabled = !isRunning) {
                    Text("Integrity Check")
                }
                OutlinedButton(onClick = onRunForeignKeyCheck, enabled = !isRunning) {
                    Text("FK Check")
                }
            }
            integrityResult?.let { res ->
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = if (res.isOk) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.errorContainer
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = if (res.isOk) {
                            "Integrity check passed (ok)."
                        } else {
                            "Integrity issues:\n${res.messages.joinToString("\n")}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            }
            fkViolations?.let { violations ->
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = if (violations.isEmpty()) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.errorContainer
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = if (violations.isEmpty()) {
                            "Foreign key check passed (0 violations)."
                        } else {
                            violations.joinToString("\n") { v ->
                                "FK violation in ${v.table} (rowid=${v.rowId}) -> ${v.parentTable} (fk#${v.fkIndex})"
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            }

            // Maintenance
            Text("Maintenance", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onRunVacuum, enabled = !isRunning) {
                    Text("VACUUM")
                }
                OutlinedButton(onClick = onRunAnalyze, enabled = !isRunning) {
                    Text("ANALYZE")
                }
                OutlinedButton(onClick = onRunReindex, enabled = !isRunning) {
                    Text("REINDEX")
                }
            }

            // Backup & Restore
            if (!isInMemory) {
                Text("Backup & Restore", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onBackupDatabase, enabled = !isRunning) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.size(4.dp))
                        Text("Backup .db")
                    }
                    OutlinedButton(onClick = { showRestoreConfirm = true }, enabled = !isRunning) {
                        Icon(Icons.Rounded.Upload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.size(4.dp))
                        Text("Restore .db")
                    }
                }
            }

            // Attached Databases
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    "Attached Databases",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                TextButton(onClick = { showAttachDialog = true }, enabled = !isRunning) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(4.dp))
                    Text("Attach")
                }
            }
            for (att in attachedDatabases) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "${att.name} (${att.file.ifBlank { ":memory:" }})",
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        modifier = Modifier.weight(1f),
                    )
                    if (att.name != "main" && att.name != "temp") {
                        TextButton(onClick = { onDetachDatabase(att.name) }) {
                            Text("Detach")
                        }
                    }
                }
            }
        }
    }

    if (showRestoreConfirm) {
        AlertDialog(
            onDismissRequest = { showRestoreConfirm = false },
            title = { Text("Restore database?") },
            text = { Text("Restoring from a backup file will overwrite '$connectionName'. This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    showRestoreConfirm = false
                    onRestoreDatabase()
                }) {
                    Text("Choose backup", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRestoreConfirm = false }) {
                    Text("Cancel")
                }
            },
        )
    }

    if (showAttachDialog) {
        var alias by remember { mutableStateOf("aux") }
        AlertDialog(
            onDismissRequest = { showAttachDialog = false },
            title = { Text("Attach SQLite Database") },
            text = {
                MindCompactTextField(
                    value = alias,
                    onValueChange = { alias = it },
                    label = "Schema alias",
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val clean = alias.trim()
                        showAttachDialog = false
                        if (clean.isNotEmpty()) {
                            onAttachDatabase(clean)
                        }
                    },
                    enabled = alias.isNotBlank(),
                ) {
                    Text("Choose .db file")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAttachDialog = false }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun PropertyRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
        )
    }
}
