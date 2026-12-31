package com.mysteriouszero.mind.feature.database.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material3.PrimaryTabRow
import com.mysteriouszero.mind.core.designsystem.MindCompactTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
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
import com.mysteriouszero.mind.feature.database.domain.SqlDialect
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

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
    val sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden)
    var selectedTab by remember { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }
    var currentConnectionOnly by remember { mutableStateOf(false) }
    var sqlPendingSave by remember { mutableStateOf<String?>(null) }
    var fullErrorDialogEntry by remember { mutableStateOf<QueryHistoryEntry?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        dragHandle = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    modifier = Modifier.size(width = 32.dp, height = 4.dp),
                    shape = RoundedCornerShape(2.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                ) {}
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = 12.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 0.dp),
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
                    modifier = Modifier.height(38.dp),
                    text = { Text("History (${history.size})") },
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    modifier = Modifier.height(38.dp),
                    text = { Text("Saved (${savedQueries.size})") },
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                MindCompactTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = "Search SQL or title...",
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    trailingIcon = if (searchQuery.isNotEmpty()) {
                        {
                            IconButton(
                                onClick = { searchQuery = "" },
                                modifier = Modifier.size(28.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Clear search",
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    } else {
                        null
                    },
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
                    val currentDay = java.time.LocalDate.now()
                    val groupedHistory = remember(filtered, currentDay) {
                        val nowMillis = System.currentTimeMillis()
                        filtered.groupBy { formatHistoryDayBucket(it.executedAtMillis, nowMillis) }
                    }
                    LazyColumn(modifier = Modifier.fillMaxWidth()) {
                        for ((dayHeader, entriesForDay) in groupedHistory) {
                            item(key = "day_$dayHeader") {
                                Text(
                                    text = dayHeader,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 6.dp),
                                )
                            }
                            items(entriesForDay, key = { it.id }) { entry ->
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
                                    onShowFullError = { fullErrorDialogEntry = entry },
                                )
                                HorizontalDivider(thickness = 0.5.dp)
                            }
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

    fullErrorDialogEntry?.let { errEntry ->
        AlertDialog(
            onDismissRequest = { fullErrorDialogEntry = null },
            title = { Text("Query Error") },
            text = {
                Box(
                    modifier = Modifier
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    SelectionContainer {
                        Text(
                            text = errEntry.summaryText,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { fullErrorDialogEntry = null }) {
                    Text("Close")
                }
            },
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
    onShowFullError: () -> Unit,
) {
    val timeLabel = remember(entry.executedAtMillis) {
        formatHistoryTime(entry.executedAtMillis)
    }
    val previewSql = remember(entry.sql, entry.engineId) {
        formatSqlPreview(entry.sql, entry.engineId)
    }
    val cleanedSummary = remember(entry.summaryText, entry.succeeded) {
        if (entry.succeeded) entry.summaryText else cleanHistoryErrorText(entry.summaryText)
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onLoad)
            .padding(horizontal = 16.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            text = previewSql,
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
                text = "$timeLabel • ${entry.connectionName} • ${entry.durationMs} ms • $cleanedSummary",
                style = MaterialTheme.typography.labelSmall,
                color = if (entry.succeeded) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.error
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .then(
                        if (!entry.succeeded) {
                            Modifier.clickable(onClick = onShowFullError)
                        } else {
                            Modifier
                        },
                    ),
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
            .padding(horizontal = 16.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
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
                DatabaseEngineIcon(
                    engineId = item.engineId,
                    size = 16.dp,
                )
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
        val previewSql = remember(item.sql, item.engineId) {
            formatSqlPreview(item.sql, item.engineId)
        }
        Text(
            text = previewSql,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private val sqliteErrorCodeRegex = Regex("""\s*\(code\s+\d+\s+[A-Z0-9_]+\)\s*:?\s*""")
private val historyDateFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.getDefault())
private val historyTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())

internal fun formatHistoryDayBucket(
    executedAtMillis: Long,
    nowMillis: Long = System.currentTimeMillis(),
    zoneId: ZoneId = ZoneId.systemDefault(),
): String {
    val today = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()
    val entryDate = Instant.ofEpochMilli(executedAtMillis).atZone(zoneId).toLocalDate()
    return when (entryDate) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> historyDateFormatter.format(entryDate)
    }
}

internal fun formatHistoryTime(
    executedAtMillis: Long,
    zoneId: ZoneId = ZoneId.systemDefault(),
): String {
    val time = Instant.ofEpochMilli(executedAtMillis).atZone(zoneId).toLocalTime()
    return historyTimeFormatter.format(time)
}

internal fun cleanHistoryErrorText(summary: String): String =
    summary.replace(sqliteErrorCodeRegex, ": ").trim().trimStart(':').trim()

internal fun formatSqlPreview(sql: String, engineId: String = "sqlite"): String {
    val dialect = SqlDialect.fromEngineId(engineId)
    val supportsNestedBlockComments = dialect == SqlDialect.POSTGRESQL
    val normalized = buildString(sql.length) {
        var i = 0
        val len = sql.length
        var pendingSpace = false
        while (i < len) {
            val c = sql[i]
            when {
                c.isWhitespace() -> {
                    if (isNotEmpty()) pendingSpace = true
                    i++
                }
                dialect == SqlDialect.POSTGRESQL && (c == 'E' || c == 'e') && i + 1 < len && sql[i + 1] == '\'' -> {
                    if (pendingSpace) {
                        append(' ')
                        pendingSpace = false
                    }
                    append(c)
                    append(sql[i + 1])
                    i += 2
                    while (i < len) {
                        val sc = sql[i]
                        if (sc == '\\' && i + 1 < len) {
                            append(sc)
                            append(sql[i + 1])
                            i += 2
                        } else if (sc == '\'') {
                            append(sc)
                            if (i + 1 < len && sql[i + 1] == '\'') {
                                append(sql[i + 1])
                                i += 2
                            } else {
                                i++
                                break
                            }
                        } else {
                            append(sc)
                            i++
                        }
                    }
                }
                c == '\'' || c == '"' || (c == '`' && dialect != SqlDialect.POSTGRESQL) -> {
                    if (pendingSpace) {
                        append(' ')
                        pendingSpace = false
                    }
                    val quote = c
                    val allowBackslash = dialect.isMysqlFamily && (c == '\'' || c == '"')
                    append(c)
                    i++
                    while (i < len) {
                        val sc = sql[i]
                        if (allowBackslash && sc == '\\' && i + 1 < len) {
                            append(sc)
                            append(sql[i + 1])
                            i += 2
                        } else if (sc == quote) {
                            append(sc)
                            if (i + 1 < len && sql[i + 1] == quote) {
                                append(sql[i + 1])
                                i += 2
                            } else {
                                i++
                                break
                            }
                        } else {
                            append(sc)
                            i++
                        }
                    }
                }
                c == '[' && dialect == SqlDialect.SQLITE -> {
                    if (pendingSpace) {
                        append(' ')
                        pendingSpace = false
                    }
                    append(c)
                    i++
                    while (i < len) {
                        val bc = sql[i]
                        append(bc)
                        i++
                        if (bc == ']') break
                    }
                }
                c == '$' && dialect == SqlDialect.POSTGRESQL -> {
                    val tag = matchDollarTagPreview(sql, i)
                    if (tag != null) {
                        if (pendingSpace) {
                            append(' ')
                            pendingSpace = false
                        }
                        val closeIdx = sql.indexOf(tag, i + tag.length)
                        val endIdx = if (closeIdx >= 0) closeIdx + tag.length else len
                        append(sql, i, endIdx)
                        i = endIdx
                    } else {
                        if (pendingSpace) {
                            append(' ')
                            pendingSpace = false
                        }
                        append(c)
                        i++
                    }
                }
                c == '-' && i + 1 < len && sql[i + 1] == '-' && (
                    !dialect.isMysqlFamily ||
                        i + 2 >= len ||
                        sql[i + 2].isWhitespace() ||
                        sql[i + 2].isISOControl()
                    ) -> {
                    i += 2
                    while (i < len && sql[i] != '\n') i++
                    if (isNotEmpty()) pendingSpace = true
                }
                dialect.isMysqlFamily && c == '#' -> {
                    i++
                    while (i < len && sql[i] != '\n') i++
                    if (isNotEmpty()) pendingSpace = true
                }
                c == '/' && i + 1 < len && sql[i + 1] == '*' -> {
                    if (dialect.isMysqlFamily && i + 2 < len && sql[i + 2] == '!') {
                        if (pendingSpace) {
                            append(' ')
                            pendingSpace = false
                        }
                        append("/*!")
                        i += 3
                    } else {
                        i += 2
                        var depth = 1
                        while (i < len && depth > 0) {
                            if (supportsNestedBlockComments && sql[i] == '/' && i + 1 < len && sql[i + 1] == '*') {
                                depth++
                                i += 2
                            } else if (sql[i] == '*' && i + 1 < len && sql[i + 1] == '/') {
                                depth--
                                i += 2
                            } else {
                                i++
                            }
                        }
                        if (isNotEmpty()) pendingSpace = true
                    }
                }
                else -> {
                    if (pendingSpace) {
                        append(' ')
                        pendingSpace = false
                    }
                    append(c)
                    i++
                }
            }
        }
    }.trim()
    return normalized.ifEmpty { sql.replace(Regex("""\s+"""), " ").trim() }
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
                MindCompactTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = "Query title",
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

private fun matchDollarTagPreview(sql: String, start: Int): String? {
    if (start >= sql.length || sql[start] != '$') return null
    var i = start + 1
    if (i < sql.length && sql[i] == '$') return "$$"
    if (i >= sql.length || !(sql[i].isLetter() || sql[i] == '_')) return null
    i++
    while (i < sql.length && (sql[i].isLetterOrDigit() || sql[i] == '_')) i++
    return if (i < sql.length && sql[i] == '$') sql.substring(start, i + 1) else null
}
