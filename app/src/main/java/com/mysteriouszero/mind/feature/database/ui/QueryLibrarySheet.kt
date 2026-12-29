package com.mysteriouszero.mind.feature.database.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mysteriouszero.mind.feature.database.domain.QueryHistoryEntry
import com.mysteriouszero.mind.feature.database.domain.SavedQuery

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueryLibrarySheet(
    history: List<QueryHistoryEntry>,
    savedQueries: List<SavedQuery>,
    activeConnectionId: String?,
    activeConnectionName: String?,
    currentEditorSql: String,
    onLoadSql: (String) -> Unit,
    onOpenInNewTab: (title: String?, sql: String) -> Unit,
    onSaveQuery: (title: String, sql: String, scopeToConnection: Boolean) -> Unit,
    onDeleteSavedQuery: (String) -> Unit,
    onDeleteHistoryEntry: (String) -> Unit,
    onClearHistory: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedTab by remember { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }
    var currentConnectionOnly by remember { mutableStateOf(false) }
    var sqlPendingSave by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 280.dp, max = 560.dp)
                .padding(bottom = 16.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Query Library",
                    style = MaterialTheme.typography.titleMedium,
                )
                if (selectedTab == 0 && history.isNotEmpty()) {
                    TextButton(onClick = onClearHistory) {
                        Text("Clear history")
                    }
                }
            }

            PrimaryTabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("History (${history.size})") },
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("Saved (${savedQueries.size})") },
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search SQL or title...") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                        )
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Clear search",
                                )
                            }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilterChip(
                        selected = currentConnectionOnly,
                        onClick = { currentConnectionOnly = !currentConnectionOnly },
                        label = {
                            Text(activeConnectionName ?: "Current connection")
                        },
                        enabled = activeConnectionId != null,
                    )
                    if (selectedTab == 1 && currentEditorSql.isNotBlank()) {
                        OutlinedButton(onClick = { sqlPendingSave = currentEditorSql }) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.size(4.dp))
                            Text("Save current")
                        }
                    }
                }
            }

            HorizontalDivider()

            val q = searchQuery.trim().lowercase()
            if (selectedTab == 0) {
                val filtered = history.filter { entry ->
                    val matchesConn = !currentConnectionOnly || entry.connectionId == activeConnectionId
                    val matchesText = q.isEmpty() ||
                        entry.sql.lowercase().contains(q) ||
                        entry.connectionName.lowercase().contains(q) ||
                        entry.summaryText.lowercase().contains(q)
                    matchesConn && matchesText
                }
                if (filtered.isEmpty()) {
                    Text(
                        text = if (history.isEmpty()) {
                            "No query history yet. Run a query to record it here."
                        } else {
                            "No history entries match your filter."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                } else {
                    LazyColumn(modifier = Modifier.fillMaxWidth()) {
                        items(filtered, key = { it.id }) { entry ->
                            HistoryItemRow(
                                entry = entry,
                                onLoad = {
                                    onLoadSql(entry.sql)
                                    onDismiss()
                                },
                                onOpenInNewTab = {
                                    onOpenInNewTab(null, entry.sql)
                                    onDismiss()
                                },
                                onSave = { sqlPendingSave = entry.sql },
                                onDelete = { onDeleteHistoryEntry(entry.id) },
                            )
                            HorizontalDivider()
                        }
                    }
                }
            } else {
                val filtered = savedQueries.filter { item ->
                    val matchesConn = !currentConnectionOnly ||
                        item.connectionId == null ||
                        item.connectionId == activeConnectionId
                    val matchesText = q.isEmpty() ||
                        item.title.lowercase().contains(q) ||
                        item.sql.lowercase().contains(q)
                    matchesConn && matchesText
                }
                if (filtered.isEmpty()) {
                    Text(
                        text = if (savedQueries.isEmpty()) {
                            "No saved queries yet. Tap \"Save current\" to bookmark a query."
                        } else {
                            "No saved queries match your filter."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                } else {
                    LazyColumn(modifier = Modifier.fillMaxWidth()) {
                        items(filtered, key = { it.id }) { item ->
                            SavedQueryItemRow(
                                item = item,
                                onLoad = {
                                    onLoadSql(item.sql)
                                    onDismiss()
                                },
                                onOpenInNewTab = {
                                    onOpenInNewTab(item.title, item.sql)
                                    onDismiss()
                                },
                                onDelete = { onDeleteSavedQuery(item.id) },
                            )
                            HorizontalDivider()
                        }
                    }
                }
            }
        }
    }

    sqlPendingSave?.let { sqlToSave ->
        SaveQueryDialog(
            activeConnectionName = activeConnectionName,
            onConfirm = { title, scopeToConn ->
                onSaveQuery(title, sqlToSave, scopeToConn)
                sqlPendingSave = null
            },
            onDismiss = { sqlPendingSave = null },
        )
    }
}

@Composable
private fun HistoryItemRow(
    entry: QueryHistoryEntry,
    onLoad: () -> Unit,
    onOpenInNewTab: () -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onLoad)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = entry.sql.replace('\n', ' ').trim(),
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "${entry.connectionName} • ${entry.durationMs} ms • ${entry.summaryText}",
                style = MaterialTheme.typography.labelSmall,
                color = if (entry.succeeded) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.error
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onOpenInNewTab, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = "Open in new tab",
                        modifier = Modifier.size(18.dp),
                    )
                }
                IconButton(onClick = onSave, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.BookmarkAdd,
                        contentDescription = "Save query",
                        modifier = Modifier.size(18.dp),
                    )
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = "Delete history entry",
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SavedQueryItemRow(
    item: SavedQuery,
    onLoad: () -> Unit,
    onOpenInNewTab: () -> Unit,
    onDelete: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onLoad)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Surface(
                    shape = MaterialTheme.shapes.extraSmall,
                    tonalElevation = 2.dp,
                ) {
                    Text(
                        text = item.engineId.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onOpenInNewTab, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = "Open in new tab",
                        modifier = Modifier.size(18.dp),
                    )
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = "Delete saved query",
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
        Text(
            text = item.sql.replace('\n', ' ').trim(),
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SaveQueryDialog(
    activeConnectionName: String?,
    onConfirm: (title: String, scopeToConnection: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var title by remember { mutableStateOf("") }
    var scopeToConn by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Save query") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Query title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (activeConnectionName != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { scopeToConn = !scopeToConn },
                    ) {
                        Checkbox(
                            checked = scopeToConn,
                            onCheckedChange = { scopeToConn = it },
                        )
                        Text(
                            text = "Scope to $activeConnectionName",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(title, scopeToConn) },
                enabled = title.isNotBlank(),
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}
