package com.mysteriouszero.mind.feature.database.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mysteriouszero.mind.feature.database.domain.CellValue
import com.mysteriouszero.mind.feature.database.domain.DatabaseConnectionInfo
import com.mysteriouszero.mind.feature.database.domain.QueryExecutionSummary
import com.mysteriouszero.mind.feature.database.domain.QueryResult

@Composable
fun QueryResultsPanel(
    isExecuting: Boolean,
    summary: QueryExecutionSummary?,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        tonalElevation = 3.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 120.dp, max = 280.dp),
        ) {
            HorizontalDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                val statusText = when {
                    isExecuting -> "Executing query..."
                    summary == null -> "Results"
                    summary.primaryResult is QueryResult.Error -> "Query error • ${summary.totalDurationMs} ms"
                    summary.primaryResult is QueryResult.Rows -> {
                        val rowsRes = summary.primaryResult as QueryResult.Rows
                        val trunc = if (rowsRes.truncated) "+" else ""
                        "${rowsRes.rows.size}$trunc row(s) • ${summary.totalDurationMs} ms"
                    }
                    summary.primaryResult is QueryResult.Update -> {
                        val upd = summary.primaryResult as QueryResult.Update
                        "${upd.message} • ${summary.totalDurationMs} ms"
                    }
                    else -> "Executed • ${summary.totalDurationMs} ms"
                }

                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (summary?.hasError == true && !isExecuting) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isExecuting) {
                        TextButton(onClick = onCancel) {
                            Text("Cancel")
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close results")
                    }
                }
            }

            if (isExecuting) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            } else {
                when (val primary = summary?.primaryResult) {
                    is QueryResult.Error -> {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = primary.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                            Text(
                                text = "At offset ${primary.startOffset}: ${primary.statementSql}",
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
                        ResultsTable(columns = primary.columns, rows = primary.rows)
                    }
                    is QueryResult.Update -> {
                        Box(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = "${primary.message} (${summary.results.size} statement(s))",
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
                .background(MaterialTheme.colorScheme.surfaceVariant)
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
                                MaterialTheme.colorScheme.surface
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLowest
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
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.onSurface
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
    activeConnection: DatabaseConnectionInfo?,
    availableDatabases: List<String>,
    onSelectDatabase: (String) -> Unit,
    onSelectInMemory: () -> Unit,
    onDismiss: () -> Unit,
) {
    var newDbName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("SQLite Database") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Active: ${activeConnection?.displayName ?: "None"}",
                    style = MaterialTheme.typography.labelMedium,
                )
                TextButton(onClick = {
                    onSelectInMemory()
                    onDismiss()
                }) {
                    Text("Use :memory: database")
                }
                for (dbName in availableDatabases) {
                    TextButton(onClick = {
                        onSelectDatabase(dbName)
                        onDismiss()
                    }) {
                        Text(dbName)
                    }
                }
                OutlinedTextField(
                    value = newDbName,
                    onValueChange = { newDbName = it },
                    label = { Text("New or existing .db name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (newDbName.isNotBlank()) {
                        onSelectDatabase(newDbName)
                        onDismiss()
                    }
                },
                enabled = newDbName.isNotBlank(),
            ) {
                Text("Open / Create")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        },
    )
}
