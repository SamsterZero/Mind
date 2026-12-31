package com.mysteriouszero.mind.feature.database.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.mysteriouszero.mind.core.designsystem.MindCompactTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mysteriouszero.mind.core.designsystem.LocalMindColors
import com.mysteriouszero.mind.feature.database.domain.CellValue
import com.mysteriouszero.mind.feature.database.domain.DataExchangeFormat
import com.mysteriouszero.mind.feature.database.domain.DatabaseCapabilities
import com.mysteriouszero.mind.feature.database.domain.DatabaseConnectionInfo
import com.mysteriouszero.mind.feature.database.domain.DatabaseEngine
import com.mysteriouszero.mind.feature.database.domain.QueryExecutionSummary
import com.mysteriouszero.mind.feature.database.domain.QueryResult
import com.mysteriouszero.mind.feature.database.domain.RecentConnection
import com.mysteriouszero.mind.feature.database.domain.cleanDatabaseDisplayName
import com.mysteriouszero.mind.feature.database.domain.SqlParameterValue

@Composable
fun QueryResultsPanel(
    isExecuting: Boolean,
    summary: QueryExecutionSummary?,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
    onExportResult: ((QueryResult.Rows, DataExchangeFormat) -> Unit)? = null,
    maxHeight: Dp = 600.dp,
    modifier: Modifier = Modifier,
) {
    val results = summary?.results.orEmpty()
    var selectedIndex by remember(summary) { mutableIntStateOf((results.lastIndex).coerceAtLeast(0)) }
    val currentResult = results.getOrNull(selectedIndex)
    val density = LocalDensity.current
    val minHeight = 140.dp.coerceAtMost(maxHeight)
    val defaultHeight = 260.dp.coerceIn(minHeight, maxHeight)
    var panelHeight by remember { mutableStateOf(defaultHeight) }
    val clampedHeight = panelHeight.coerceIn(minHeight, maxHeight)
    val currentClampedHeight by rememberUpdatedState(clampedHeight)
    val isFullScreen = clampedHeight >= maxHeight - 8.dp

    Surface(
        modifier = modifier.fillMaxWidth(),
        tonalElevation = 3.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(clampedHeight),
        ) {
            HorizontalDivider()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(minHeight, maxHeight) {
                        detectVerticalDragGestures { change, dragAmount ->
                            change.consume()
                            val deltaDp = with(density) { dragAmount.toDp() }
                            panelHeight = (currentClampedHeight - deltaDp).coerceIn(minHeight, maxHeight)
                        }
                    },
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 2.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 36.dp, height = 4.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)),
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                val statusText = when {
                    isExecuting -> "Executing query..."
                    currentResult == null -> "Results"
                    currentResult is QueryResult.Error -> "Error • ${currentResult.durationMs} ms"
                    currentResult is QueryResult.Rows -> {
                        val trunc = if (currentResult.truncated) "+" else ""
                        "${currentResult.rows.size}$trunc row(s) • ${currentResult.durationMs} ms"
                    }
                    currentResult is QueryResult.Update -> {
                        "${currentResult.message} • ${currentResult.durationMs} ms"
                    }
                    else -> "Executed • ${summary?.totalDurationMs ?: 0} ms"
                }

                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (currentResult is QueryResult.Error && !isExecuting) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    modifier = Modifier.weight(1f),
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!isExecuting && results.size > 1) {
                        IconButton(
                            onClick = { if (selectedIndex > 0) selectedIndex-- },
                            enabled = selectedIndex > 0,
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                contentDescription = "Previous statement result",
                            )
                        }
                        Text(
                            text = "${selectedIndex + 1}/${results.size}",
                            style = MaterialTheme.typography.labelSmall,
                        )
                        IconButton(
                            onClick = { if (selectedIndex < results.lastIndex) selectedIndex++ },
                            enabled = selectedIndex < results.lastIndex,
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = "Next statement result",
                            )
                        }
                    }
                    if (isExecuting) {
                        TextButton(onClick = onCancel) {
                            Text("Cancel")
                        }
                    } else if (currentResult is QueryResult.Rows && onExportResult != null) {
                        var exportMenuOpen by remember { mutableStateOf(false) }
                        Box {
                            IconButton(onClick = { exportMenuOpen = true }) {
                                Icon(
                                    imageVector = Icons.Rounded.Download,
                                    contentDescription = "Export results",
                                )
                            }
                            DropdownMenu(
                                expanded = exportMenuOpen,
                                onDismissRequest = { exportMenuOpen = false },
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Export CSV") },
                                    onClick = {
                                        exportMenuOpen = false
                                        onExportResult(currentResult, DataExchangeFormat.CSV)
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Export JSON") },
                                    onClick = {
                                        exportMenuOpen = false
                                        onExportResult(currentResult, DataExchangeFormat.JSON)
                                    },
                                )
                            }
                        }
                    }
                    IconButton(
                        onClick = {
                            panelHeight = if (isFullScreen) defaultHeight else maxHeight
                        },
                    ) {
                        Icon(
                            imageVector = if (isFullScreen) {
                                Icons.Rounded.CloseFullscreen
                            } else {
                                Icons.Rounded.OpenInFull
                            },
                            contentDescription = if (isFullScreen) "Restore results size" else "Expand results to full screen",
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close results")
                    }
                }
            }
            }

            if (isExecuting) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            } else {
                when (currentResult) {
                    is QueryResult.Error -> {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = currentResult.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                            val locationLabel = if (currentResult.errorOffset != null) {
                                "Statement at offset ${currentResult.statementStartOffset} (error at ${currentResult.errorOffset}):"
                            } else {
                                "Statement starting at offset ${currentResult.statementStartOffset}:"
                            }
                            Text(
                                text = "$locationLabel ${currentResult.statementSql}",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    }
                    is QueryResult.Rows -> {
                        ResultsTable(columns = currentResult.columns, rows = currentResult.rows)
                    }
                    is QueryResult.Update -> {
                        Box(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = "${currentResult.message} (total ${summary?.totalDurationMs ?: 0} ms)",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                    null -> Unit
                }
            }
        }
    }
}

@Composable
private fun ResultsTable(
    columns: List<String>,
    rows: List<List<CellValue>>,
) {
    val mindColors = LocalMindColors.current
    val hScroll = rememberScrollState()
    val cellWidth = 132.dp

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(hScroll),
    ) {
        // Header
        Row(
            modifier = Modifier
                .background(mindColors.tableHeader)
                .padding(vertical = 6.dp, horizontal = 8.dp),
        ) {
            for (col in columns) {
                Text(
                    text = col,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .width(cellWidth)
                        .padding(horizontal = 4.dp),
                )
            }
        }
        HorizontalDivider()

        LazyColumn(modifier = Modifier.fillMaxWidth()) {
            itemsIndexed(rows) { index, row ->
                Row(
                    modifier = Modifier
                        .background(
                            if (index % 2 == 0) {
                                mindColors.tableRow
                            } else {
                                mindColors.alternateTableRow
                            },
                        )
                        .padding(vertical = 5.dp, horizontal = 8.dp),
                ) {
                    for (cell in row) {
                        val isNull = cell is CellValue.Null
                        Text(
                            text = cell.displayText(),
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            fontStyle = if (isNull) FontStyle.Italic else FontStyle.Normal,
                            color = if (isNull) {
                                mindColors.nullValue
                            } else {
                                mindColors.onSurface
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .width(cellWidth)
                                .padding(horizontal = 4.dp),
                        )
                    }
                }
                HorizontalDivider(thickness = 0.5.dp)
            }
        }
    }
}

@Composable
fun DatabaseSelectorDialog(
    engine: DatabaseEngine? = null,
    capabilities: DatabaseCapabilities? = null,
    activeConnection: DatabaseConnectionInfo?,
    recentConnections: List<RecentConnection>,
    onCreateDatabaseFile: (suggestedFileName: String) -> Unit,
    onOpenDatabaseFile: () -> Unit,
    onConnectRemote: () -> Unit = {},
    onSelectRecent: (RecentConnection) -> Unit,
    onRemoveRecent: (String) -> Unit,
    onSelectInMemory: () -> Unit,
    onDisconnect: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (engine != null) {
                    DatabaseEngineIcon(engineId = engine.id, size = 22.dp)
                }
                Text("Database Connection")
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Active: ${activeConnection?.displayName?.let(::cleanDatabaseDisplayName) ?: "None"}",
                    style = MaterialTheme.typography.labelMedium,
                )
                if (capabilities != null) {
                    val capsSummary = buildList {
                        if (capabilities.supportsTransactions) add("Transactions")
                        if (capabilities.supportsParameters) add("Params")
                        if (capabilities.supportsSchemaInspection) add("Schema")
                        if (capabilities.supportsDataBrowsing) add("Browse")
                        if (capabilities.supportsDataMutation) add("CRUD")
                    }.joinToString(" • ")
                    if (capsSummary.isNotEmpty()) {
                        Text(
                            text = capsSummary,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                HorizontalDivider()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = {
                            onDismiss()
                            onConnectRemote()
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(6.dp))
                        Text("Connect")
                    }
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onOpenDatabaseFile()
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(6.dp))
                        Text("Open")
                    }
                }
                OutlinedButton(
                    onClick = {
                        onSelectInMemory()
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Rounded.Memory, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(8.dp))
                    Text("In-Memory Scratchpad (:memory:)")
                }
                if (recentConnections.isNotEmpty()) {
                    HorizontalDivider()
                    Text(
                        text = "Recent",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    for (recent in recentConnections.take(5)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            TextButton(
                                onClick = {
                                    onSelectRecent(recent)
                                    onDismiss()
                                },
                                modifier = Modifier.weight(1f),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    DatabaseEngineIcon(engineId = recent.engineId, size = 18.dp)
                                    Text(
                                        text = cleanDatabaseDisplayName(recent.displayName),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                            IconButton(
                                onClick = { onRemoveRecent(recent.id) },
                                modifier = Modifier.size(30.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Remove ${recent.displayName}",
                                    modifier = Modifier.size(15.dp),
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (activeConnection != null) {
                TextButton(onClick = {
                    onDisconnect()
                    onDismiss()
                }) {
                    Text("Disconnect", color = MaterialTheme.colorScheme.error)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        },
    )
}

@Composable
fun ParameterInputDialog(
    parameterNames: List<String>,
    onRun: (Map<String, SqlParameterValue>) -> Unit,
    onDismiss: () -> Unit,
) {
    val textValues = remember(parameterNames) {
        mutableStateOf(parameterNames.associateWith { "" })
    }
    val nullFlags = remember(parameterNames) {
        mutableStateOf(parameterNames.associateWith { false })
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Query Parameters") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (param in parameterNames) {
                    val isNull = nullFlags.value[param] == true
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        MindCompactTextField(
                            value = if (isNull) "NULL" else textValues.value[param].orEmpty(),
                            onValueChange = { updated ->
                                textValues.value = textValues.value + (param to updated)
                            },
                            label = param,
                            enabled = !isNull,
                            modifier = Modifier.weight(1f),
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = isNull,
                                onCheckedChange = { checked ->
                                    nullFlags.value = nullFlags.value + (param to checked)
                                },
                            )
                            Text("NULL", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val bound = parameterNames.associateWith { name ->
                    if (nullFlags.value[name] == true) {
                        SqlParameterValue.Null
                    } else {
                        val raw = textValues.value[name].orEmpty()
                        raw.toLongOrNull()?.let { SqlParameterValue.Integer(it) }
                            ?: raw.toDoubleOrNull()?.let { SqlParameterValue.Real(it) }
                            ?: SqlParameterValue.Text(raw)
                    }
                }
                onRun(bound)
            }) {
                Text("Run")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}
