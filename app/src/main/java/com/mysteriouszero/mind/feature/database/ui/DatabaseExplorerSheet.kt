package com.mysteriouszero.mind.feature.database.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.rememberModalBottomSheetState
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
import com.mysteriouszero.mind.feature.database.domain.CreateIndexRequest
import com.mysteriouszero.mind.feature.database.domain.CsvImportOptions
import com.mysteriouszero.mind.feature.database.domain.DataExchangeFormat
import com.mysteriouszero.mind.feature.database.domain.DataImportResult
import com.mysteriouszero.mind.feature.database.domain.DataRecord
import com.mysteriouszero.mind.feature.database.domain.DataValue
import com.mysteriouszero.mind.feature.database.domain.DatabaseCapabilities
import com.mysteriouszero.mind.feature.database.domain.DatabaseEngine
import com.mysteriouszero.mind.feature.database.domain.DatabaseIndexInfo
import com.mysteriouszero.mind.feature.database.domain.DatabaseObject
import com.mysteriouszero.mind.feature.database.domain.DatabaseObjectDetails
import com.mysteriouszero.mind.feature.database.domain.DatabaseObjectField
import com.mysteriouszero.mind.feature.database.domain.DatabaseObjectKind
import com.mysteriouszero.mind.feature.database.domain.ImportAtomicityPolicy
import com.mysteriouszero.mind.feature.database.domain.ObjectDataPage
import com.mysteriouszero.mind.feature.database.domain.RecordKey

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DatabaseExplorerSheet(
    engine: DatabaseEngine,
    capabilities: DatabaseCapabilities,
    connectionName: String,
    objects: List<DatabaseObject>,
    isLoadingSchema: Boolean,
    schemaError: String? = null,
    selectedDetails: DatabaseObjectDetails?,
    browsingPage: ObjectDataPage?,
    isLoadingData: Boolean,
    dataError: String?,
    onRefreshSchema: () -> Unit,
    onInspectObject: (DatabaseObject) -> Unit,
    onBrowseObject: (DatabaseObject, Int) -> Unit,
    onCloseDataBrowser: () -> Unit,
    onInsertName: (String) -> Unit,
    onGenerateQuery: (DatabaseObject) -> Unit,
    onInsertRecord: (DatabaseObject, Map<String, DataValue>) -> Unit,
    onUpdateRecord: (DatabaseObject, RecordKey, Map<String, DataValue>) -> Unit,
    onDeleteRecord: (DatabaseObject, RecordKey) -> Unit,
    isImportingData: Boolean = false,
    lastImportResult: DataImportResult? = null,
    onDismissImportResult: () -> Unit = {},
    onExportObject: ((DatabaseObject, DataExchangeFormat) -> Unit)? = null,
    onImportObject: ((DatabaseObject, DataExchangeFormat, ImportAtomicityPolicy, CsvImportOptions) -> Unit)? = null,
    indexes: List<DatabaseIndexInfo> = emptyList(),
    onOpenErd: (() -> Unit)? = null,
    onOpenTools: (() -> Unit)? = null,
    onCreateIndex: ((CreateIndexRequest) -> Unit)? = null,
    onDropIndex: ((String) -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var pendingImportDialog by remember { mutableStateOf<Pair<DatabaseObject, DataExchangeFormat>?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 260.dp, max = 560.dp)
                .padding(bottom = 16.dp),
        ) {
            if (browsingPage != null) {
                DataBrowserContent(
                    page = browsingPage,
                    isLoading = isLoadingData,
                    canMutate = capabilities.supportsDataMutation && browsingPage.isEditable,
                    dataError = dataError,
                    onBack = onCloseDataBrowser,
                    onPageChange = { newPage -> onBrowseObject(browsingPage.obj, newPage) },
                    onInsertRecord = { values -> onInsertRecord(browsingPage.obj, values) },
                    onUpdateRecord = { key, values -> onUpdateRecord(browsingPage.obj, key, values) },
                    onDeleteRecord = { key -> onDeleteRecord(browsingPage.obj, key) },
                )
            } else {
                ObjectExplorerContent(
                    engine = engine,
                    capabilities = capabilities,
                    connectionName = connectionName,
                    objects = objects,
                    isLoading = isLoadingSchema,
                    schemaError = schemaError,
                    selectedDetails = selectedDetails,
                    onRefresh = onRefreshSchema,
                    onInspectObject = onInspectObject,
                    onBrowseObject = { obj -> onBrowseObject(obj, 0) },
                    onInsertName = onInsertName,
                    onGenerateQuery = onGenerateQuery,
                    isImportingData = isImportingData,
                    onExportObject = onExportObject,
                    onImportObject = onImportObject?.let {
                        { obj, fmt -> pendingImportDialog = obj to fmt }
                    },
                    indexes = indexes,
                    onOpenErd = onOpenErd,
                    onOpenTools = onOpenTools,
                    onCreateIndex = onCreateIndex,
                    onDropIndex = onDropIndex,
                )
            }
        }
    }

    pendingImportDialog?.let { (targetObj, format) ->
        ImportOptionsDialog(
            objectName = targetObj.name,
            format = format,
            supportsAtomic = capabilities.supportsAtomicBatchImport,
            onConfirm = { atomicity, csvOptions ->
                pendingImportDialog = null
                onImportObject?.invoke(targetObj, format, atomicity, csvOptions)
            },
            onDismiss = { pendingImportDialog = null },
        )
    }

    lastImportResult?.let { result ->
        AlertDialog(
            onDismissRequest = onDismissImportResult,
            title = { Text(if (result.rolledBack) "Import rolled back" else "Import complete") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val summary = if (result.rolledBack) {
                        "Transaction rolled back: 0 row(s) inserted; ${result.failedCount} row(s) discarded."
                    } else {
                        "Inserted ${result.insertedCount} row(s), failed ${result.failedCount} row(s)."
                    }
                    Text(summary)
                    if (result.errors.isNotEmpty()) {
                        Text(
                            text = result.errors.joinToString("\n"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = onDismissImportResult) {
                    Text("OK")
                }
            },
        )
    }
}

@Composable
private fun ImportOptionsDialog(
    objectName: String,
    format: DataExchangeFormat,
    supportsAtomic: Boolean,
    onConfirm: (ImportAtomicityPolicy, CsvImportOptions) -> Unit,
    onDismiss: () -> Unit,
) {
    var atomic by remember { mutableStateOf(supportsAtomic) }
    var emptyAsNull by remember { mutableStateOf(false) }
    var useNullToken by remember { mutableStateOf(false) }
    var nullToken by remember { mutableStateOf("\\N") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Import ${format.label} into $objectName") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable(enabled = supportsAtomic) { atomic = !atomic },
                ) {
                    Checkbox(
                        checked = atomic,
                        onCheckedChange = { atomic = it },
                        enabled = supportsAtomic,
                    )
                    Text(
                        text = if (supportsAtomic) {
                            "Atomic transaction (roll back all on error)"
                        } else {
                            "Atomic transaction (unsupported by driver)"
                        },
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (format == DataExchangeFormat.CSV) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { emptyAsNull = !emptyAsNull },
                    ) {
                        Checkbox(checked = emptyAsNull, onCheckedChange = { emptyAsNull = it })
                        Text(
                            text = "Treat empty cells as SQL NULL",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { useNullToken = !useNullToken },
                    ) {
                        Checkbox(checked = useNullToken, onCheckedChange = { useNullToken = it })
                        Text(
                            text = "Convert explicit NULL token",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    if (useNullToken) {
                        OutlinedTextField(
                            value = nullToken,
                            onValueChange = { nullToken = it },
                            label = { Text("NULL token") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val policy = if (atomic) ImportAtomicityPolicy.ATOMIC else ImportAtomicityPolicy.PARTIAL_BEST_EFFORT
                    val csvOpts = CsvImportOptions(
                        emptyStringAsNull = emptyAsNull,
                        nullToken = if (useNullToken && nullToken.isNotEmpty()) nullToken else null,
                    )
                    onConfirm(policy, csvOpts)
                },
            ) {
                Text("Choose file")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

@Composable
private fun ObjectExplorerContent(
    engine: DatabaseEngine,
    capabilities: DatabaseCapabilities,
    connectionName: String,
    objects: List<DatabaseObject>,
    isLoading: Boolean,
    schemaError: String?,
    selectedDetails: DatabaseObjectDetails?,
    onRefresh: () -> Unit,
    onInspectObject: (DatabaseObject) -> Unit,
    onBrowseObject: (DatabaseObject) -> Unit,
    onInsertName: (String) -> Unit,
    onGenerateQuery: (DatabaseObject) -> Unit,
    isImportingData: Boolean = false,
    onExportObject: ((DatabaseObject, DataExchangeFormat) -> Unit)? = null,
    onImportObject: ((DatabaseObject, DataExchangeFormat) -> Unit)? = null,
    indexes: List<DatabaseIndexInfo> = emptyList(),
    onOpenErd: (() -> Unit)? = null,
    onOpenTools: (() -> Unit)? = null,
    onCreateIndex: ((CreateIndexRequest) -> Unit)? = null,
    onDropIndex: ((String) -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Object Explorer",
                style = MaterialTheme.typography.titleMedium,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                DatabaseEngineIcon(engineId = engine.id, size = 14.dp)
                Text(
                    text = connectionName,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (capabilities.supportsMaintenance && onOpenTools != null) {
                IconButton(onClick = onOpenTools) {
                    Icon(Icons.Rounded.Build, contentDescription = "Database tools")
                }
            }
            if (capabilities.supportsSchemaDiagram && onOpenErd != null) {
                IconButton(onClick = onOpenErd) {
                    Icon(Icons.Rounded.AccountTree, contentDescription = "ER Diagram")
                }
            }
            IconButton(onClick = onRefresh) {
                Icon(Icons.Rounded.Refresh, contentDescription = "Refresh schema")
            }
        }
    }

    if (isLoading || isImportingData) {
        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
    }
    if (schemaError != null) {
        Text(
            text = schemaError,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        )
    }
    HorizontalDivider()

    if (objects.isEmpty() && !isLoading) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "No objects found in this database.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }

    val grouped = remember(objects) {
        objects.groupBy { it.kind }
    }

    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
    ) {
        for ((kind, itemsForKind) in grouped) {
            item(key = "header_${kind.name}") {
                Text(
                    text = kindGroupLabel(kind),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            items(itemsForKind, key = { "${it.kind.name}_${it.schema}_${it.name}" }) { obj ->
                val isSelected = selectedDetails?.obj == obj
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onInspectObject(obj) }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.TableChart,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = obj.name,
                            style = MaterialTheme.typography.bodyMedium,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier.weight(1f),
                        )
                        if (isSelected) {
                            selectedDetails.rowCountEstimate?.let { count ->
                                Text(
                                    text = "$count rows",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    if (isSelected) {
                        ObjectDetailsPanel(
                            details = selectedDetails,
                            capabilities = capabilities,
                            supportsSql = engine.defaultQueryLanguage.startsWith("sql"),
                            indexes = indexes,
                            onBrowse = { onBrowseObject(obj) },
                            onInsertName = { onInsertName(obj.name) },
                            onGenerateQuery = { onGenerateQuery(obj) },
                            onExport = onExportObject?.let { cb -> { fmt -> cb(obj, fmt) } },
                            onImport = onImportObject?.let { cb -> { fmt -> cb(obj, fmt) } },
                            onCreateIndex = onCreateIndex,
                            onDropIndex = onDropIndex,
                        )
                    }
                }
                HorizontalDivider(thickness = 0.5.dp)
            }
        }
    }
}

@Composable
private fun ObjectDetailsPanel(
    details: DatabaseObjectDetails,
    capabilities: DatabaseCapabilities,
    supportsSql: Boolean,
    indexes: List<DatabaseIndexInfo> = emptyList(),
    onBrowse: () -> Unit,
    onInsertName: () -> Unit,
    onGenerateQuery: () -> Unit,
    onExport: ((DataExchangeFormat) -> Unit)? = null,
    onImport: ((DataExchangeFormat) -> Unit)? = null,
    onCreateIndex: ((CreateIndexRequest) -> Unit)? = null,
    onDropIndex: ((String) -> Unit)? = null,
) {
    var showCreateIndexDialog by remember { mutableStateOf(false) }
    var indexPendingDrop by remember { mutableStateOf<String?>(null) }
    Surface(
        shape = MaterialTheme.shapes.small,
        tonalElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for (field in details.fields) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = buildString {
                            append(field.name)
                            if (field.isPrimaryKey) append(" [PK]")
                            if (field.isGenerated) append(" [GEN]")
                            if (field.isHidden) append(" [HIDDEN]")
                        },
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = FontFamily.Monospace,
                    )
                    Text(
                        text = buildString {
                            append(field.type.ifBlank { "ANY" })
                            if (!field.nullable) append(" NOT NULL")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val browsable = capabilities.supportsDataBrowsing &&
                    details.obj.kind != DatabaseObjectKind.INDEX &&
                    details.obj.kind != DatabaseObjectKind.TRIGGER
                if (browsable) {
                    OutlinedButton(onClick = onBrowse) {
                        Text("Browse")
                    }
                }
                OutlinedButton(onClick = onInsertName) {
                    Text("Insert")
                }
                if (supportsSql &&
                    details.obj.kind != DatabaseObjectKind.INDEX &&
                    details.obj.kind != DatabaseObjectKind.TRIGGER
                ) {
                    OutlinedButton(onClick = onGenerateQuery) {
                        Text("SELECT")
                    }
                }
            }
            if (details.obj.kind == DatabaseObjectKind.TRIGGER && details.definitionSql != null) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                Text(
                    text = details.definitionSql,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (details.obj.kind == DatabaseObjectKind.INDEX && capabilities.supportsIndexInspection) {
                val indexInfo = indexes.firstOrNull { it.name == details.obj.name }
                if (indexInfo != null) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                    Text(
                        text = buildString {
                            append("Table: ${indexInfo.tableName}")
                            if (indexInfo.isUnique) append(" • UNIQUE")
                            if (indexInfo.isPartial) append(" • PARTIAL")
                            indexInfo.origin?.let { append(" • $it") }
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    indexInfo.definitionSql?.let { sql ->
                        Text(
                            text = sql,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (capabilities.supportsIndexManagement && onDropIndex != null && indexInfo.origin != "pk") {
                        OutlinedButton(onClick = { indexPendingDrop = indexInfo.name }) {
                            Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Drop Index")
                        }
                    }
                }
            }
            if (details.obj.kind == DatabaseObjectKind.TABLE && capabilities.supportsIndexInspection) {
                val tableIndexes = indexes.filter { it.tableName == details.obj.name }
                HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Indexes (${tableIndexes.size})",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    if (capabilities.supportsIndexManagement && onCreateIndex != null) {
                        TextButton(onClick = { showCreateIndexDialog = true }) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(2.dp))
                            Text("Create Index")
                        }
                    }
                }
                for (idx in tableIndexes) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = buildString {
                                    append(idx.name)
                                    if (idx.isUnique) append(" [UNIQUE]")
                                    if (idx.isPartial) append(" [PARTIAL]")
                                },
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            )
                            Text(
                                text = "(${idx.columns.joinToString(", ")})",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (capabilities.supportsIndexManagement && onDropIndex != null && idx.origin != "pk") {
                            IconButton(
                                onClick = { indexPendingDrop = idx.name },
                                modifier = Modifier.size(28.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Delete,
                                    contentDescription = "Drop ${idx.name}",
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }
            }
            val browsableForExchange = capabilities.supportsDataBrowsing &&
                (details.obj.kind == DatabaseObjectKind.TABLE ||
                    details.obj.kind == DatabaseObjectKind.VIEW ||
                    details.obj.kind == DatabaseObjectKind.MATERIALIZED_VIEW)
            val mutableForExchange = capabilities.supportsDataMutation &&
                details.obj.kind == DatabaseObjectKind.TABLE
            if ((browsableForExchange && onExport != null) || (mutableForExchange && onImport != null)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (browsableForExchange && onExport != null) {
                        var exportOpen by remember { mutableStateOf(false) }
                        Box {
                            OutlinedButton(onClick = { exportOpen = true }) {
                                Icon(
                                    imageVector = Icons.Rounded.Download,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("Export")
                            }
                            DropdownMenu(
                                expanded = exportOpen,
                                onDismissRequest = { exportOpen = false },
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Export CSV") },
                                    onClick = {
                                        exportOpen = false
                                        onExport(DataExchangeFormat.CSV)
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Export JSON") },
                                    onClick = {
                                        exportOpen = false
                                        onExport(DataExchangeFormat.JSON)
                                    },
                                )
                            }
                        }
                    }
                    if (mutableForExchange && onImport != null) {
                        var importOpen by remember { mutableStateOf(false) }
                        Box {
                            OutlinedButton(onClick = { importOpen = true }) {
                                Icon(
                                    imageVector = Icons.Rounded.Upload,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("Import")
                            }
                            DropdownMenu(
                                expanded = importOpen,
                                onDismissRequest = { importOpen = false },
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Import CSV") },
                                    onClick = {
                                        importOpen = false
                                        onImport(DataExchangeFormat.CSV)
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Import JSON") },
                                    onClick = {
                                        importOpen = false
                                        onImport(DataExchangeFormat.JSON)
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateIndexDialog && onCreateIndex != null) {
        CreateIndexDialog(
            tableName = details.obj.name,
            availableColumns = details.fields.map { it.name },
            onConfirm = { request ->
                showCreateIndexDialog = false
                onCreateIndex(request)
            },
            onDismiss = { showCreateIndexDialog = false },
        )
    }

    indexPendingDrop?.let { targetIndex ->
        AlertDialog(
            onDismissRequest = { indexPendingDrop = null },
            title = { Text("Drop index") },
            text = { Text("Drop index '$targetIndex'? This cannot be undone.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        val name = targetIndex
                        indexPendingDrop = null
                        onDropIndex?.invoke(name)
                    },
                ) {
                    Text("Drop", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { indexPendingDrop = null }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun CreateIndexDialog(
    tableName: String,
    availableColumns: List<String>,
    onConfirm: (CreateIndexRequest) -> Unit,
    onDismiss: () -> Unit,
) {
    var indexName by remember { mutableStateOf("idx_${tableName}_") }
    var selectedColumns by remember { mutableStateOf<List<String>>(emptyList()) }
    var isUnique by remember { mutableStateOf(false) }
    var whereClause by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create Index on $tableName") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = indexName,
                    onValueChange = { indexName = it },
                    label = { Text("Index name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = "Columns (tap in order):",
                    style = MaterialTheme.typography.labelMedium,
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 150.dp),
                ) {
                    for (col in availableColumns) {
                        val order = selectedColumns.indexOf(col)
                        val checked = order >= 0
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selectedColumns = if (checked) {
                                        selectedColumns - col
                                    } else {
                                        selectedColumns + col
                                    }
                                },
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = {
                                    selectedColumns = if (it) {
                                        selectedColumns + col
                                    } else {
                                        selectedColumns - col
                                    }
                                },
                            )
                            Text(
                                text = if (checked) "$col (#${order + 1})" else col,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            )
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable { isUnique = !isUnique },
                ) {
                    Checkbox(checked = isUnique, onCheckedChange = { isUnique = it })
                    Text("Unique index", style = MaterialTheme.typography.bodySmall)
                }
                OutlinedTextField(
                    value = whereClause,
                    onValueChange = { whereClause = it },
                    label = { Text("Partial WHERE clause (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onConfirm(
                        CreateIndexRequest(
                            indexName = indexName.trim(),
                            tableName = tableName,
                            columns = selectedColumns,
                            isUnique = isUnique,
                            whereClause = whereClause.trim().ifEmpty { null },
                        ),
                    )
                },
                enabled = indexName.isNotBlank() && selectedColumns.isNotEmpty(),
            ) {
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

@Composable
private fun DataBrowserContent(
    page: ObjectDataPage,
    isLoading: Boolean,
    canMutate: Boolean,
    dataError: String?,
    onBack: () -> Unit,
    onPageChange: (Int) -> Unit,
    onInsertRecord: (Map<String, DataValue>) -> Unit,
    onUpdateRecord: (RecordKey, Map<String, DataValue>) -> Unit,
    onDeleteRecord: (RecordKey) -> Unit,
) {
    var showInsertDialog by remember { mutableStateOf(false) }
    var editingRecord by remember { mutableStateOf<DataRecord?>(null) }
    var pendingDeleteKey by remember { mutableStateOf<RecordKey?>(null) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to explorer")
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = page.obj.name,
                style = MaterialTheme.typography.titleMedium,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "Page ${page.page + 1} • ${page.rows.size} row(s)" +
                    if (!page.isEditable) " • Read-only" else "",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(
            onClick = { onPageChange(page.page - 1) },
            enabled = page.page > 0 && !isLoading,
        ) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "Previous page")
        }
        IconButton(
            onClick = { onPageChange(page.page + 1) },
            enabled = page.hasMore && !isLoading,
        ) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "Next page")
        }
        if (canMutate) {
            IconButton(onClick = { showInsertDialog = true }) {
                Icon(Icons.Rounded.Add, contentDescription = "Insert record")
            }
        }
    }

    if (isLoading) {
        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
    }
    if (dataError != null) {
        Text(
            text = dataError,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
    }
    HorizontalDivider()

    val hScroll = rememberScrollState()
    val cellWidth = 128.dp

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(hScroll),
    ) {
        Row(
            modifier = Modifier
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .padding(vertical = 6.dp, horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (canMutate) {
                Spacer(modifier = Modifier.width(72.dp))
            }
            for (col in page.columns) {
                Text(
                    text = col.name,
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
            itemsIndexed(page.rows) { index, record ->
                Row(
                    modifier = Modifier
                        .background(
                            if (index % 2 == 0) {
                                MaterialTheme.colorScheme.surface
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLowest
                            },
                        )
                        .padding(vertical = 4.dp, horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (canMutate) {
                        Row(modifier = Modifier.width(72.dp)) {
                            IconButton(
                                onClick = { editingRecord = record },
                                enabled = record.key != null,
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = "Edit record",
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            IconButton(
                                onClick = { pendingDeleteKey = record.key },
                                enabled = record.key != null,
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Delete,
                                    contentDescription = "Delete record",
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                    for (cell in record.values) {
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

    if (showInsertDialog) {
        RecordEditorDialog(
            title = "Insert into ${page.obj.name}",
            columns = page.columns,
            initialValues = null,
            onSave = { values ->
                showInsertDialog = false
                onInsertRecord(values)
            },
            onDismiss = { showInsertDialog = false },
        )
    }

    editingRecord?.let { rec ->
        val key = rec.key
        if (key != null) {
            RecordEditorDialog(
                title = "Edit ${page.obj.name}",
                columns = page.columns,
                initialValues = rec.values,
                onSave = { values ->
                    editingRecord = null
                    onUpdateRecord(key, values)
                },
                onDismiss = { editingRecord = null },
            )
        }
    }

    pendingDeleteKey?.let { key ->
        AlertDialog(
            onDismissRequest = { pendingDeleteKey = null },
            title = { Text("Delete record?") },
            text = { Text("This action cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    pendingDeleteKey = null
                    onDeleteRecord(key)
                }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteKey = null }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun RecordEditorDialog(
    title: String,
    columns: List<DatabaseObjectField>,
    initialValues: List<CellValue>?,
    onSave: (Map<String, DataValue>) -> Unit,
    onDismiss: () -> Unit,
) {
    val textValues = remember(columns, initialValues) {
        mutableStateOf(
            columns.mapIndexed { idx, col ->
                val cell = initialValues?.getOrNull(idx)
                val initialText = when (cell) {
                    null, CellValue.Null, is CellValue.Blob -> ""
                    else -> cell.displayText()
                }
                col.name to initialText
            }.toMap(),
        )
    }
    val nullFlags = remember(columns, initialValues) {
        mutableStateOf(
            columns.mapIndexed { idx, col ->
                val cell = initialValues?.getOrNull(idx)
                val isNull = when {
                    initialValues != null -> cell is CellValue.Null
                    else -> col.nullable && col.defaultValue == null
                }
                col.name to isNull
            }.toMap(),
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            LazyColumn(
                modifier = Modifier.heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(columns) { col ->
                    val isNull = nullFlags.value[col.name] == true
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = if (isNull) "NULL" else textValues.value[col.name].orEmpty(),
                            onValueChange = { updated ->
                                textValues.value = textValues.value + (col.name to updated)
                            },
                            label = {
                                Text(
                                    buildString {
                                        append(col.name)
                                        if (col.type.isNotBlank()) append(" (${col.type})")
                                    },
                                )
                            },
                            enabled = !isNull,
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = isNull,
                                onCheckedChange = { checked ->
                                    nullFlags.value = nullFlags.value + (col.name to checked)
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
                val payload = linkedMapOf<String, DataValue>()
                for (col in columns) {
                    if (nullFlags.value[col.name] == true) {
                        payload[col.name] = DataValue.Null
                    } else {
                        val raw = textValues.value[col.name].orEmpty()
                        payload[col.name] = parseValueForColumn(raw, col.type)
                    }
                }
                onSave(payload)
            }) {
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

private fun parseValueForColumn(raw: String, columnType: String): DataValue {
    val upper = columnType.uppercase()
    return when {
        upper.contains("INT") -> raw.toLongOrNull()?.let { DataValue.Integer(it) }
            ?: DataValue.Text(raw)
        upper.contains("REAL") || upper.contains("FLOA") || upper.contains("DOUB") ->
            raw.toDoubleOrNull()?.let { DataValue.Real(it) } ?: DataValue.Text(raw)
        upper.contains("TEXT") || upper.contains("CHAR") || upper.contains("CLOB") ->
            DataValue.Text(raw)
        else -> raw.toLongOrNull()?.let { DataValue.Integer(it) }
            ?: raw.toDoubleOrNull()?.let { DataValue.Real(it) }
            ?: DataValue.Text(raw)
    }
}

private fun kindGroupLabel(kind: DatabaseObjectKind): String = when (kind) {
    DatabaseObjectKind.TABLE -> "Tables"
    DatabaseObjectKind.VIEW -> "Views"
    DatabaseObjectKind.MATERIALIZED_VIEW -> "Materialized Views"
    DatabaseObjectKind.INDEX -> "Indexes"
    DatabaseObjectKind.TRIGGER -> "Triggers"
    DatabaseObjectKind.SEQUENCE -> "Sequences"
    DatabaseObjectKind.FUNCTION -> "Functions"
    DatabaseObjectKind.PROCEDURE -> "Procedures"
    DatabaseObjectKind.COLLECTION -> "Collections"
    DatabaseObjectKind.KEYSPACE -> "Keyspaces"
    DatabaseObjectKind.OTHER -> "Objects"
}
