package com.mysteriouszero.mind.feature.database.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mysteriouszero.mind.core.designsystem.LocalMindColors
import com.mysteriouszero.mind.core.designsystem.MindCompactTextField
import com.mysteriouszero.mind.feature.database.domain.CreateIndexFormState
import com.mysteriouszero.mind.feature.database.domain.CreateIndexRequest
import com.mysteriouszero.mind.feature.database.domain.DatabaseEngine
import com.mysteriouszero.mind.feature.database.domain.DatabaseObjectField

@Composable
fun CreateIndexDialog(
    tableName: String,
    availableFields: List<DatabaseObjectField>,
    engine: DatabaseEngine? = null,
    onConfirm: (CreateIndexRequest) -> Unit,
    onDismiss: () -> Unit,
) {
    val engineId = (engine?.id ?: "sqlite").lowercase()
    var formState by remember(tableName, engineId) {
        mutableStateOf(CreateIndexFormState(tableName = tableName, engineId = engineId))
    }
    val isPhoneLayout = LocalConfiguration.current.screenWidthDp < 600
    val supportsPartialWhere = engineId != "mysql" && engineId != "mariadb"
    val validation = formState.validation
    val previewSql = com.mysteriouszero.mind.feature.database.domain.CreateIndexSqlBuilder.buildPreviewSql(
        formState.toRequest().copy(ifNotExists = false),
        engineId,
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = !isPhoneLayout,
        ),
    ) {
        val containerModifier = if (isPhoneLayout) {
            Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .imePadding()
        } else {
            Modifier
                .padding(24.dp)
                .widthIn(min = 420.dp, max = 560.dp)
                .heightIn(max = 760.dp)
        }

        Surface(
            modifier = containerModifier,
            shape = if (isPhoneLayout) RoundedCornerShape(0.dp) else MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = if (isPhoneLayout) 0.dp else 6.dp,
        ) {
            Column(modifier = if (isPhoneLayout) Modifier.fillMaxSize() else Modifier.fillMaxWidth()) {
                CreateIndexHeader(
                    tableName = tableName,
                    isPhoneLayout = isPhoneLayout,
                    onDismiss = onDismiss,
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Column(
                    modifier = Modifier
                        .then(if (isPhoneLayout) Modifier.weight(1f) else Modifier.weight(1f, fill = false))
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    IndexNameField(
                        formState = formState,
                        errorMessage = validation.indexNameError,
                        onValueChange = { formState = formState.updateIndexName(it) },
                        onResetAuto = { formState = formState.resetToAutoName() },
                    )

                    ColumnSelectionSection(
                        availableFields = availableFields,
                        selectedColumns = formState.selectedColumns,
                        columnsError = validation.columnsError,
                        onToggleColumn = { colName ->
                            formState = formState.toggleColumn(colName)
                        },
                    )

                    UniqueIndexToggleRow(
                        isUnique = formState.isUnique,
                        onToggle = { formState = formState.copy(isUnique = !formState.isUnique) },
                    )

                    if (supportsPartialWhere) {
                        MindCompactTextField(
                            value = formState.filterClause,
                            onValueChange = { formState = formState.copy(filterClause = it) },
                            label = "Filter (optional)",
                            placeholder = "active = 1",
                            supportingText = "Optional WHERE condition for a partial index, e.g. active = 1",
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    SqlPreviewBox(previewSql = previewSql)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(onClick = onDismiss) {
                            Text("Cancel")
                        }
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = { onConfirm(formState.toRequest()) },
                            enabled = formState.canCreate,
                        ) {
                            Text("Create")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CreateIndexHeader(
    tableName: String,
    isPhoneLayout: Boolean,
    onDismiss: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = if (isPhoneLayout) 8.dp else 20.dp,
                end = if (isPhoneLayout) 16.dp else 20.dp,
                top = if (isPhoneLayout) 8.dp else 18.dp,
                bottom = if (isPhoneLayout) 8.dp else 14.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (isPhoneLayout) {
            IconButton(onClick = onDismiss) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Close",
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Create Index",
                style = MaterialTheme.typography.titleLarge,
            )
            Text(
                text = "Table: $tableName",
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun IndexNameField(
    formState: CreateIndexFormState,
    errorMessage: String?,
    onValueChange: (String) -> Unit,
    onResetAuto: () -> Unit,
) {
    MindCompactTextField(
        value = formState.indexName,
        onValueChange = onValueChange,
        label = "Index name",
        isError = errorMessage != null,
        supportingText = when {
            errorMessage != null -> errorMessage
            formState.isManualName -> "Custom name (tap reset for automatic naming)"
            else -> "Auto-generated from table and selected columns"
        },
        trailingIcon = if (formState.isManualName) {
            {
                IconButton(
                    onClick = onResetAuto,
                    modifier = Modifier.size(28.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Use automatic index name",
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        } else {
            null
        },
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun ColumnSelectionSection(
    availableFields: List<DatabaseObjectField>,
    selectedColumns: List<String>,
    columnsError: String?,
    onToggleColumn: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Columns (tap in order)",
                style = MaterialTheme.typography.labelLarge,
            )
            if (columnsError != null) {
                Text(
                    text = columnsError,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                )
            } else {
                Text(
                    text = "${selectedColumns.size} selected",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }

        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(
                width = 1.dp,
                color = if (columnsError != null) {
                    MaterialTheme.colorScheme.error.copy(alpha = 0.6f)
                } else {
                    MaterialTheme.colorScheme.outlineVariant
                },
            ),
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (availableFields.isEmpty()) {
                Text(
                    text = "No columns available for this table.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    availableFields.forEachIndexed { index, field ->
                        val order = selectedColumns.indexOf(field.name)
                        val checked = order >= 0
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onToggleColumn(field.name) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = null,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = field.name,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Normal,
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (field.type.isNotBlank()) {
                                    Text(
                                        text = field.type,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            if (checked) {
                                OrderBadge(order = order + 1)
                            }
                        }
                        if (index < availableFields.lastIndex) {
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OrderBadge(order: Int) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        modifier = Modifier.size(24.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = order.toString(),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            )
        }
    }
}

@Composable
private fun UniqueIndexToggleRow(
    isUnique: Boolean,
    onToggle: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onToggle),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Unique index",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                )
                Text(
                    text = "Enforce uniqueness across the selected columns",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = isUnique,
                onCheckedChange = null,
            )
        }
    }
}

@Composable
private fun SqlPreviewBox(previewSql: String) {
    val mindColors = LocalMindColors.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "SQL Preview",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = mindColors.editorBackground,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = previewSql,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                color = mindColors.editorForeground,
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            )
        }
    }
}
