package com.mysteriouszero.mind.feature.database.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.mysteriouszero.mind.feature.database.domain.DatabaseObject
import com.mysteriouszero.mind.feature.database.domain.RelationshipCardinality
import com.mysteriouszero.mind.feature.database.domain.SchemaDiagram
import com.mysteriouszero.mind.feature.database.domain.SchemaTableNode
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.sqrt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ErdDiagramSheet(
    connectionName: String,
    diagram: SchemaDiagram?,
    isLoading: Boolean,
    onRefresh: () -> Unit,
    onNavigateToTable: (DatabaseObject) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var scale by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    var selectedTableName by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(540.dp)
                .padding(bottom = 12.dp),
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
                        text = "ER Diagram",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    val counts = diagram?.let {
                        "${it.tables.size} table(s) • ${it.relationships.size} relationship(s)"
                    } ?: connectionName
                    Text(
                        text = counts,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = {
                        scale = 1f
                        panOffset = Offset.Zero
                    }) {
                        Icon(
                            imageVector = Icons.Rounded.CenterFocusStrong,
                            contentDescription = "Reset diagram view",
                        )
                    }
                    IconButton(onClick = onRefresh) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh diagram",
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close diagram",
                        )
                    }
                }
            }

            if (isLoading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            HorizontalDivider()

            if (diagram == null || diagram.tables.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (isLoading) "Loading schema diagram..." else "No tables available to diagram.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                return@ModalBottomSheet
            }

            val density = LocalDensity.current
            val cardWidthDp = 200.dp
            val cardWidthPx = with(density) { cardWidthDp.toPx() }
            val hSpacingPx = with(density) { 56.dp.toPx() }
            val vSpacingPx = with(density) { 44.dp.toPx() }
            val headerHeightPx = with(density) { 38.dp.toPx() }
            val rowHeightPx = with(density) { 22.dp.toPx() }

            val layout = remember(diagram, cardWidthPx, hSpacingPx, vSpacingPx) {
                computeErdLayout(
                    tables = diagram.tables,
                    cardWidthPx = cardWidthPx,
                    hSpacingPx = hSpacingPx,
                    vSpacingPx = vSpacingPx,
                    headerHeightPx = headerHeightPx,
                    rowHeightPx = rowHeightPx,
                )
            }

            val fkColumnsByTable = remember(diagram) {
                diagram.relationships.groupBy { it.fromTable }.mapValues { (_, rels) ->
                    rels.flatMap { it.fromColumns }.toSet()
                }
            }

            val lineColor = MaterialTheme.colorScheme.outline
            val activeLineColor = MaterialTheme.colorScheme.primary

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clipToBounds()
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            scale = (scale * zoom).coerceIn(0.45f, 2.2f)
                            panOffset += pan
                        }
                    },
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            translationX = panOffset.x
                            translationY = panOffset.y
                            scaleX = scale
                            scaleY = scale
                        },
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        for (rel in diagram.relationships) {
                            val fromRect = layout[rel.fromTable] ?: continue
                            val toRect = layout[rel.toTable] ?: continue
                            val start = Offset(
                                x = fromRect.x + fromRect.width / 2f,
                                y = fromRect.y + fromRect.height / 2f,
                            )
                            val end = Offset(
                                x = toRect.x + toRect.width / 2f,
                                y = toRect.y + toRect.height / 2f,
                            )
                            val isHighlighted = selectedTableName == rel.fromTable || selectedTableName == rel.toTable
                            drawLine(
                                color = if (isHighlighted) activeLineColor else lineColor,
                                start = start,
                                end = end,
                                strokeWidth = if (isHighlighted) 4f else 2.5f,
                                pathEffect = if (rel.fromTable == rel.toTable) {
                                    PathEffect.dashPathEffect(floatArrayOf(10f, 6f))
                                } else {
                                    null
                                },
                            )
                            drawCircle(
                                color = if (isHighlighted) activeLineColor else lineColor,
                                radius = 6f,
                                center = start,
                            )
                            drawCircle(
                                color = if (isHighlighted) activeLineColor else lineColor,
                                radius = 6f,
                                center = end,
                            )
                        }
                    }

                    for (node in diagram.tables) {
                        val rect = layout[node.obj.name] ?: continue
                        val isSelected = selectedTableName == node.obj.name
                        val fkCols = fkColumnsByTable[node.obj.name].orEmpty()
                        ErdTableCard(
                            node = node,
                            fkColumns = fkCols,
                            isSelected = isSelected,
                            modifier = Modifier
                                .offset { IntOffset(rect.x.roundToInt(), rect.y.roundToInt()) }
                                .width(cardWidthDp),
                            onClick = {
                                if (isSelected) {
                                    onNavigateToTable(node.obj)
                                } else {
                                    selectedTableName = node.obj.name
                                }
                            },
                        )
                    }
                }
            }

            selectedTableName?.let { activeName ->
                val rels = diagram.relationships.filter {
                    it.fromTable == activeName || it.toTable == activeName
                }
                Surface(tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        val relSummary = if (rels.isEmpty()) {
                            "No foreign keys • Tap table again to inspect"
                        } else {
                            rels.joinToString(" | ") { r ->
                                val card = when (r.cardinality) {
                                    RelationshipCardinality.ONE_TO_ONE -> "1:1"
                                    RelationshipCardinality.ONE_TO_MANY -> "1:N"
                                    RelationshipCardinality.MANY_TO_MANY -> "N:M"
                                }
                                "${r.fromTable}(${r.fromColumns.joinToString(",")}) -> ${r.toTable} [$card]"
                            }
                        }
                        Text(
                            text = relSummary,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ErdTableCard(
    node: SchemaTableNode,
    fkColumns: Set<String>,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val borderColor = if (isSelected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }
    Surface(
        shape = MaterialTheme.shapes.small,
        tonalElevation = if (isSelected) 4.dp else 2.dp,
        modifier = modifier
            .border(if (isSelected) 2.dp else 1.dp, borderColor, MaterialTheme.shapes.small)
            .clickable(onClick = onClick),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                    )
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = node.obj.name,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                node.rowCountEstimate?.let { count ->
                    Text(
                        text = "$count",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            HorizontalDivider()
            Column(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                val visibleFields = node.fields.take(10)
                for (field in visibleFields) {
                    val badges = buildString {
                        if (field.isPrimaryKey) append("PK")
                        if (field.name in fkColumns) {
                            if (isNotEmpty()) append("/")
                            append("FK")
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (badges.isNotEmpty()) "${field.name} [$badges]" else field.name,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = field.type.ifBlank { "ANY" },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
                if (node.fields.size > visibleFields.size) {
                    Text(
                        text = "+${node.fields.size - visibleFields.size} more",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

private data class ErdNodeRect(
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
)

private fun computeErdLayout(
    tables: List<SchemaTableNode>,
    cardWidthPx: Float,
    hSpacingPx: Float,
    vSpacingPx: Float,
    headerHeightPx: Float,
    rowHeightPx: Float,
): Map<String, ErdNodeRect> {
    if (tables.isEmpty()) return emptyMap()
    val cols = ceil(sqrt(tables.size.toDouble())).toInt().coerceAtLeast(1)
    val result = LinkedHashMap<String, ErdNodeRect>(tables.size)

    var currentY = 24f
    var rowMaxHeight = 0f
    tables.forEachIndexed { index, node ->
        val col = index % cols
        if (index > 0 && col == 0) {
            currentY += rowMaxHeight + vSpacingPx
            rowMaxHeight = 0f
        }
        val x = 24f + col * (cardWidthPx + hSpacingPx)
        val visibleRows = minOf(node.fields.size, 10) + if (node.fields.size > 10) 1 else 0
        val height = headerHeightPx + visibleRows.coerceAtLeast(1) * rowHeightPx + 16f
        rowMaxHeight = maxOf(rowMaxHeight, height)
        result[node.obj.name] = ErdNodeRect(x = x, y = currentY, width = cardWidthPx, height = height)
    }
    return result
}
