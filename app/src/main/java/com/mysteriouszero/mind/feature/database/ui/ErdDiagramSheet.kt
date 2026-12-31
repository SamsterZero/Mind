package com.mysteriouszero.mind.feature.database.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mysteriouszero.mind.feature.database.domain.AnchorSide
import com.mysteriouszero.mind.feature.database.domain.DatabaseObject
import com.mysteriouszero.mind.feature.database.domain.ErdEndSymbol
import com.mysteriouszero.mind.feature.database.domain.ErdLayoutEngine
import com.mysteriouszero.mind.feature.database.domain.ErdLayoutMetrics
import com.mysteriouszero.mind.feature.database.domain.ErdPoint
import com.mysteriouszero.mind.feature.database.domain.RelationshipCardinality
import com.mysteriouszero.mind.feature.database.domain.SchemaDiagram
import com.mysteriouszero.mind.feature.database.domain.SchemaTableNode
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ErdDiagramSheet(
    connectionName: String,
    diagram: SchemaDiagram?,
    isLoading: Boolean,
    savedPositions: Map<String, ErdPoint> = emptyMap(),
    onSavePositions: (Map<String, ErdPoint>) -> Unit = {},
    onResetLayout: () -> Unit = {},
    onRefresh: () -> Unit,
    onNavigateToTable: (DatabaseObject) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        ErdDiagramView(
            connectionName = connectionName,
            diagram = diagram,
            isLoading = isLoading,
            savedPositions = savedPositions,
            onSavePositions = onSavePositions,
            onResetLayout = onResetLayout,
            onRefresh = onRefresh,
            onNavigateToTable = onNavigateToTable,
            onClose = onDismiss,
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = 8.dp),
        )
    }
}

@Composable
fun ErdDiagramView(
    connectionName: String,
    diagram: SchemaDiagram?,
    isLoading: Boolean,
    savedPositions: Map<String, ErdPoint> = emptyMap(),
    onSavePositions: (Map<String, ErdPoint>) -> Unit = {},
    onResetLayout: () -> Unit = {},
    onRefresh: () -> Unit,
    onNavigateToTable: (DatabaseObject) -> Unit,
    onClose: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    var selectedEntityId by remember { mutableStateOf<String?>(null) }

    val density = LocalDensity.current
    val metrics = remember(density) {
        with(density) {
            ErdLayoutMetrics(
                cardWidth = 216.dp.toPx(),
                headerHeight = 38.dp.toPx(),
                rowHeight = 22.dp.toPx(),
                footerPadding = 14.dp.toPx(),
                horizontalGap = 96.dp.toPx(),
                verticalGap = 56.dp.toPx(),
                margin = 32.dp.toPx(),
            )
        }
    }

    var positions by remember { mutableStateOf<Map<String, ErdPoint>>(emptyMap()) }
    var hasFittedInitial by remember { mutableStateOf(false) }
    var isDraggingEntity by remember { mutableStateOf(false) }

    LaunchedEffect(diagram, savedPositions) {
        if (!isDraggingEntity && diagram != null && diagram.tables.isNotEmpty()) {
            val reconciled = ErdLayoutEngine.reconcilePositions(diagram, savedPositions, metrics)
            positions = reconciled
            if (!hasFittedInitial && viewportSize.width > 0 && viewportSize.height > 0) {
                val fit = ErdLayoutEngine.fitToViewport(
                    diagram = diagram,
                    positions = reconciled,
                    viewportWidth = viewportSize.width.toFloat(),
                    viewportHeight = viewportSize.height.toFloat(),
                    metrics = metrics,
                )
                scale = fit.scale
                panOffset = Offset(fit.panX, fit.panY)
                hasFittedInitial = true
            }
        }
    }

    Column(
        modifier = modifier.fillMaxSize(),
    ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "ER Diagram",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    val counts = diagram?.let {
                        "${it.tables.size} table(s) • ${it.relationships.size} FK(s) • ${(scale * 100).roundToInt()}%"
                    } ?: connectionName
                    Text(
                        text = counts,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { scale = (scale * 0.85f).coerceIn(0.35f, 2.5f) },
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(Icons.Rounded.ZoomOut, contentDescription = "Zoom out", modifier = Modifier.size(18.dp))
                    }
                    IconButton(
                        onClick = { scale = (scale * 1.18f).coerceIn(0.35f, 2.5f) },
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(Icons.Rounded.ZoomIn, contentDescription = "Zoom in", modifier = Modifier.size(18.dp))
                    }
                    IconButton(
                        onClick = {
                            if (diagram != null && viewportSize.width > 0 && viewportSize.height > 0) {
                                val fit = ErdLayoutEngine.fitToViewport(
                                    diagram = diagram,
                                    positions = positions,
                                    viewportWidth = viewportSize.width.toFloat(),
                                    viewportHeight = viewportSize.height.toFloat(),
                                    metrics = metrics,
                                )
                                scale = fit.scale
                                panOffset = Offset(fit.panX, fit.panY)
                            } else {
                                scale = 1f
                                panOffset = Offset.Zero
                            }
                        },
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CenterFocusStrong,
                            contentDescription = "Fit to screen",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    IconButton(
                        onClick = {
                            if (diagram != null) {
                                val auto = ErdLayoutEngine.autoLayout(diagram, metrics)
                                positions = auto
                                onSavePositions(auto)
                                if (viewportSize.width > 0 && viewportSize.height > 0) {
                                    val fit = ErdLayoutEngine.fitToViewport(
                                        diagram = diagram,
                                        positions = auto,
                                        viewportWidth = viewportSize.width.toFloat(),
                                        viewportHeight = viewportSize.height.toFloat(),
                                        metrics = metrics,
                                    )
                                    scale = fit.scale
                                    panOffset = Offset(fit.panX, fit.panY)
                                }
                            }
                        },
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoFixHigh,
                            contentDescription = "Auto layout",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    IconButton(
                        onClick = {
                            onResetLayout()
                            if (diagram != null) {
                                val fresh = ErdLayoutEngine.autoLayout(diagram, metrics)
                                positions = fresh
                                if (viewportSize.width > 0 && viewportSize.height > 0) {
                                    val fit = ErdLayoutEngine.fitToViewport(
                                        diagram = diagram,
                                        positions = fresh,
                                        viewportWidth = viewportSize.width.toFloat(),
                                        viewportHeight = viewportSize.height.toFloat(),
                                        metrics = metrics,
                                    )
                                    scale = fit.scale
                                    panOffset = Offset(fit.panX, fit.panY)
                                }
                            }
                        },
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.RestartAlt,
                            contentDescription = "Reset layout",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    IconButton(onClick = onRefresh, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh diagram", modifier = Modifier.size(18.dp))
                    }
                    if (onClose != null) {
                        IconButton(onClick = onClose, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close diagram", modifier = Modifier.size(18.dp))
                        }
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
                return
            }

            val junctions = remember(diagram) { ErdLayoutEngine.detectJunctionEntities(diagram) }
            val rects = remember(diagram, positions, metrics) {
                ErdLayoutEngine.buildRects(diagram, positions, metrics)
            }
            val routes = remember(diagram, rects, metrics) {
                ErdLayoutEngine.computeConnectorRoutes(diagram, rects, metrics)
            }
            val fkColumnsByEntity = remember(diagram) {
                diagram.relationships.groupBy { it.resolvedFromEntityId }.mapValues { (_, rels) ->
                    rels.flatMap { it.fromColumns }.toSet()
                }
            }

            val mindColors = com.mysteriouszero.mind.core.designsystem.LocalMindColors.current
            val lineColor = mindColors.relationshipLine.copy(alpha = 0.72f)
            val activeLineColor = mindColors.primary
            val pkMarkerColor = mindColors.primary
            val fkMarkerColor = mindColors.accent
            val surfaceBg = mindColors.background
            val labelBg = mindColors.entityBackground
            val textMeasurer = rememberTextMeasurer()
            val labelTextStyle = MaterialTheme.typography.labelSmall.copy(
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                color = mindColors.relationshipLabel,
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clipToBounds()
                    .background(surfaceBg)
                    .onSizeChanged { newSize ->
                        val wasEmpty = viewportSize == IntSize.Zero
                        viewportSize = newSize
                        if (wasEmpty && !hasFittedInitial && positions.isNotEmpty() &&
                            newSize.width > 0 && newSize.height > 0
                        ) {
                            val fit = ErdLayoutEngine.fitToViewport(
                                diagram = diagram,
                                positions = positions,
                                viewportWidth = newSize.width.toFloat(),
                                viewportHeight = newSize.height.toFloat(),
                                metrics = metrics,
                            )
                            scale = fit.scale
                            panOffset = Offset(fit.panX, fit.panY)
                            hasFittedInitial = true
                        }
                    }
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent()
                                if (event.type == PointerEventType.Scroll) {
                                    val delta = event.changes.firstOrNull()?.scrollDelta?.y ?: 0f
                                    if (delta != 0f) {
                                        val factor = if (delta < 0f) 1.12f else 0.89f
                                        val oldScale = scale
                                        val newScale = (oldScale * factor).coerceIn(0.35f, 2.5f)
                                        val cursor = event.changes.first().position
                                        val ratio = newScale / oldScale
                                        panOffset = Offset(
                                            x = cursor.x - (cursor.x - panOffset.x) * ratio,
                                            y = cursor.y - (cursor.y - panOffset.y) * ratio,
                                        )
                                        scale = newScale
                                    }
                                }
                            }
                        }
                    }
                    .pointerInput(Unit) {
                        detectTransformGestures { centroid, pan, zoom, _ ->
                            val oldScale = scale
                            val newScale = (oldScale * zoom).coerceIn(0.35f, 2.5f)
                            val ratio = newScale / oldScale
                            panOffset = Offset(
                                x = centroid.x - (centroid.x - panOffset.x) * ratio + pan.x,
                                y = centroid.y - (centroid.y - panOffset.y) * ratio + pan.y,
                            )
                            scale = newScale
                        }
                    },
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            transformOrigin = TransformOrigin(0f, 0f)
                            translationX = panOffset.x
                            translationY = panOffset.y
                            scaleX = scale
                            scaleY = scale
                        },
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        for (route in routes) {
                            if (route.waypoints.size < 2) continue
                            val rel = route.relationship
                            val isHighlighted = selectedEntityId == rel.resolvedFromEntityId ||
                                selectedEntityId == rel.resolvedToEntityId
                            val strokeColor = if (isHighlighted) activeLineColor else lineColor
                            val strokeWidth = if (isHighlighted) 3.5f else 2.2f

                            val path = Path().apply {
                                val first = route.waypoints.first()
                                moveTo(first.x, first.y)
                                for (pt in route.waypoints.drop(1)) {
                                    lineTo(pt.x, pt.y)
                                }
                            }
                            drawPath(
                                path = path,
                                color = strokeColor,
                                style = Stroke(
                                    width = strokeWidth,
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round,
                                ),
                            )

                            val startPt = route.waypoints.first()
                            val endPt = route.waypoints.last()
                            drawCrowsFootSymbol(
                                anchor = Offset(startPt.x, startPt.y),
                                side = route.startSide,
                                symbol = route.startSymbol,
                                color = strokeColor,
                                endpointColor = fkMarkerColor,
                                isPrimaryKeyEnd = false,
                                strokeWidth = strokeWidth,
                                bgColor = surfaceBg,
                            )
                            drawCrowsFootSymbol(
                                anchor = Offset(endPt.x, endPt.y),
                                side = route.endSide,
                                symbol = route.endSymbol,
                                color = strokeColor,
                                endpointColor = pkMarkerColor,
                                isPrimaryKeyEnd = true,
                                strokeWidth = strokeWidth,
                                bgColor = surfaceBg,
                            )

                            val measured = textMeasurer.measure(route.labelText, style = labelTextStyle)
                            val lblTopLeft = Offset(
                                x = route.labelPoint.x - measured.size.width / 2f,
                                y = route.labelPoint.y - measured.size.height / 2f,
                            )
                            drawRect(
                                color = labelBg,
                                topLeft = lblTopLeft - Offset(3f, 1f),
                                size = androidx.compose.ui.geometry.Size(
                                    measured.size.width + 6f,
                                    measured.size.height + 2f,
                                ),
                            )
                            drawText(
                                textLayoutResult = measured,
                                color = mindColors.relationshipLabel,
                                topLeft = lblTopLeft,
                            )
                        }
                    }

                    val cardWidthDp = with(density) { metrics.cardWidth.toDp() }
                    for (node in diagram.tables) {
                        val rect = rects[node.entityId] ?: continue
                        val isSelected = selectedEntityId == node.entityId
                        val isJunction = node.entityId in junctions
                        val fkCols = fkColumnsByEntity[node.entityId].orEmpty()
                        ErdTableCard(
                            node = node,
                            fkColumns = fkCols,
                            isJunction = isJunction,
                            isSelected = isSelected,
                            modifier = Modifier
                                .offset { IntOffset(rect.x.roundToInt(), rect.y.roundToInt()) }
                                .width(cardWidthDp)
                                .pointerInput(node.entityId) {
                                    val touchSlop = viewConfiguration.touchSlop
                                    awaitEachGesture {
                                        val down = awaitFirstDown(requireUnconsumed = false)
                                        var totalDelta = Offset.Zero
                                        var dragging = false
                                        var cancelledByMultiTouch = false

                                        while (true) {
                                            val event = awaitPointerEvent()
                                            val pressedCount = event.changes.count { it.pressed }
                                            if (pressedCount > 1) {
                                                // Yield to parent two-finger pinch/pan gesture
                                                cancelledByMultiTouch = true
                                                if (dragging) {
                                                    isDraggingEntity = false
                                                    onSavePositions(positions)
                                                }
                                                break
                                            }
                                            val change = event.changes.firstOrNull { it.id == down.id }
                                                ?: event.changes.firstOrNull()
                                                ?: break
                                            if (!change.pressed) {
                                                break
                                            }
                                            // Note: change.positionChange() is already in the card's local
                                            // (diagram) coordinate space because Compose applies the parent
                                            // graphicsLayer scale inverse before delivering pointer events.
                                            val delta = change.positionChange()
                                            totalDelta += delta
                                            if (!dragging && totalDelta.getDistance() > touchSlop) {
                                                dragging = true
                                                isDraggingEntity = true
                                                selectedEntityId = node.entityId
                                                // Apply accumulated slop delta once so the card stays attached
                                                val current = positions[node.entityId]
                                                if (current != null) {
                                                    val updated = ErdLayoutEngine.clampPosition(
                                                        ErdPoint(
                                                            x = current.x + totalDelta.x,
                                                            y = current.y + totalDelta.y,
                                                        ),
                                                        minX = ErdLayoutEngine.WORKSPACE_MIN_BOUND,
                                                        minY = ErdLayoutEngine.WORKSPACE_MIN_BOUND,
                                                        maxX = ErdLayoutEngine.WORKSPACE_MAX_BOUND,
                                                        maxY = ErdLayoutEngine.WORKSPACE_MAX_BOUND,
                                                    )
                                                    positions = positions.toMutableMap().apply {
                                                        put(node.entityId, updated)
                                                    }
                                                }
                                                change.consume()
                                            } else if (dragging) {
                                                change.consume()
                                                if (delta != Offset.Zero) {
                                                    val current = positions[node.entityId]
                                                    if (current != null) {
                                                        val updated = ErdLayoutEngine.clampPosition(
                                                            ErdPoint(
                                                                x = current.x + delta.x,
                                                                y = current.y + delta.y,
                                                            ),
                                                            minX = ErdLayoutEngine.WORKSPACE_MIN_BOUND,
                                                            minY = ErdLayoutEngine.WORKSPACE_MIN_BOUND,
                                                            maxX = ErdLayoutEngine.WORKSPACE_MAX_BOUND,
                                                            maxY = ErdLayoutEngine.WORKSPACE_MAX_BOUND,
                                                        )
                                                        positions = positions.toMutableMap().apply {
                                                            put(node.entityId, updated)
                                                        }
                                                    }
                                                }
                                            }
                                        }

                                        if (dragging) {
                                            isDraggingEntity = false
                                            onSavePositions(positions)
                                        } else if (!cancelledByMultiTouch) {
                                            if (selectedEntityId == node.entityId) {
                                                onNavigateToTable(node.obj)
                                            } else {
                                                selectedEntityId = node.entityId
                                            }
                                        }
                                    }
                                },
                        )
                    }
                }
            }

            selectedEntityId?.let { activeId ->
                val rels = diagram.relationships.filter {
                    it.resolvedFromEntityId == activeId || it.resolvedToEntityId == activeId
                }
                val isJunction = activeId in junctions
                Surface(tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        val relSummary = buildString {
                            if (isJunction) append("[Junction N:M] ")
                            if (rels.isEmpty()) {
                                append("No foreign keys • Drag to move • Tap again to inspect")
                            } else {
                                append(
                                    rels.joinToString(" | ") { r ->
                                        val card = when (r.cardinality) {
                                            RelationshipCardinality.ONE_TO_ONE -> "1:1"
                                            RelationshipCardinality.ONE_TO_MANY -> "1:N"
                                            RelationshipCardinality.MANY_TO_MANY -> "N:M"
                                        }
                                        val opt = if (r.isFromOptional) "0.." else "1.."
                                        "${r.fromTable}(${r.fromColumns.joinToString(",")}) [$opt] -> ${r.toTable} [$card]"
                                    },
                                )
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

private fun DrawScope.drawCrowsFootSymbol(
    anchor: Offset,
    side: AnchorSide,
    symbol: ErdEndSymbol,
    color: Color,
    endpointColor: Color,
    isPrimaryKeyEnd: Boolean,
    strokeWidth: Float,
    bgColor: Color,
) {
    val dir = if (side == AnchorSide.RIGHT) 1f else -1f
    val halfSpread = 7.5f

    // Distinct PK vs FK anchor indicator right on the entity edge
    if (isPrimaryKeyEnd) {
        drawRect(
            color = endpointColor,
            topLeft = Offset(anchor.x - 4f, anchor.y - 4f),
            size = androidx.compose.ui.geometry.Size(8f, 8f),
        )
    } else {
        drawCircle(
            color = endpointColor,
            radius = 4f,
            center = anchor,
        )
    }

    when (symbol) {
        ErdEndSymbol.MANDATORY_ONE -> {
            val x1 = anchor.x + dir * 9f
            val x2 = anchor.x + dir * 15f
            drawLine(color, Offset(x1, anchor.y - halfSpread), Offset(x1, anchor.y + halfSpread), strokeWidth)
            drawLine(color, Offset(x2, anchor.y - halfSpread), Offset(x2, anchor.y + halfSpread), strokeWidth)
        }
        ErdEndSymbol.OPTIONAL_ONE -> {
            val xBar = anchor.x + dir * 9f
            drawLine(color, Offset(xBar, anchor.y - halfSpread), Offset(xBar, anchor.y + halfSpread), strokeWidth)
            val circleCenter = Offset(anchor.x + dir * 18f, anchor.y)
            drawCircle(color = bgColor, radius = 4.5f, center = circleCenter)
            drawCircle(color = color, radius = 4.5f, center = circleCenter, style = Stroke(width = strokeWidth))
        }
        ErdEndSymbol.MANDATORY_MANY -> {
            val tipX = anchor.x + dir * 14f
            drawLine(color, Offset(tipX, anchor.y), Offset(anchor.x, anchor.y - halfSpread), strokeWidth)
            drawLine(color, Offset(tipX, anchor.y), Offset(anchor.x, anchor.y + halfSpread), strokeWidth)
            val barX = anchor.x + dir * 17f
            drawLine(color, Offset(barX, anchor.y - halfSpread), Offset(barX, anchor.y + halfSpread), strokeWidth)
        }
        ErdEndSymbol.OPTIONAL_MANY -> {
            val tipX = anchor.x + dir * 14f
            drawLine(color, Offset(tipX, anchor.y), Offset(anchor.x, anchor.y - halfSpread), strokeWidth)
            drawLine(color, Offset(tipX, anchor.y), Offset(anchor.x, anchor.y + halfSpread), strokeWidth)
            val circleCenter = Offset(anchor.x + dir * 21f, anchor.y)
            drawCircle(color = bgColor, radius = 4.5f, center = circleCenter)
            drawCircle(color = color, radius = 4.5f, center = circleCenter, style = Stroke(width = strokeWidth))
        }
    }
}

@Composable
private fun ErdTableCard(
    node: SchemaTableNode,
    fkColumns: Set<String>,
    isJunction: Boolean,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
) {
    val mindColors = com.mysteriouszero.mind.core.designsystem.LocalMindColors.current
    val borderColor = if (isSelected) {
        mindColors.primary
    } else {
        mindColors.entityBorder
    }
    Surface(
        shape = MaterialTheme.shapes.small,
        color = mindColors.entityBackground,
        tonalElevation = if (isSelected) 4.dp else 2.dp,
        modifier = modifier.border(
            width = if (isSelected) 2.dp else 1.dp,
            color = borderColor,
            shape = MaterialTheme.shapes.small,
        ),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        if (isSelected) {
                            mindColors.navigationSelected
                        } else {
                            mindColors.entityHeader
                        },
                    )
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = if (isJunction) "${node.obj.name} [N:M]" else node.obj.name,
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
                    val badgeColor = when {
                        field.isPrimaryKey && field.name in fkColumns -> MaterialTheme.colorScheme.secondary
                        field.isPrimaryKey -> MaterialTheme.colorScheme.primary
                        field.name in fkColumns -> MaterialTheme.colorScheme.tertiary
                        else -> MaterialTheme.colorScheme.onSurface
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (badges.isNotEmpty()) "${field.name} [$badges]" else field.name,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = if (badges.isNotEmpty()) FontWeight.SemiBold else FontWeight.Normal,
                            ),
                            color = badgeColor,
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
