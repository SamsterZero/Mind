package com.mysteriouszero.mind.feature.database.domain

import com.mysteriouszero.mind.database.api.RelationshipCardinality
import com.mysteriouszero.mind.database.api.SchemaDiagram
import com.mysteriouszero.mind.database.api.SchemaRelationship
import com.mysteriouszero.mind.database.api.SchemaTableNode
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.sqrt

data class ErdPoint(
    val x: Float,
    val y: Float,
)

data class ErdRect(
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
)

enum class AnchorSide {
    LEFT,
    RIGHT,
}

enum class ErdEndSymbol {
    MANDATORY_ONE,
    OPTIONAL_ONE,
    MANDATORY_MANY,
    OPTIONAL_MANY,
}

data class ErdViewportTransform(
    val scale: Float,
    val panX: Float,
    val panY: Float,
)

data class ErdLayoutMetrics(
    val cardWidth: Float = 220f,
    val headerHeight: Float = 38f,
    val rowHeight: Float = 22f,
    val footerPadding: Float = 14f,
    val horizontalGap: Float = 88f,
    val verticalGap: Float = 56f,
    val margin: Float = 32f,
    val maxVisibleRows: Int = 10,
)

data class ErdConnectorRoute(
    val relationship: SchemaRelationship,
    val waypoints: List<ErdPoint>,
    val startSide: AnchorSide,
    val endSide: AnchorSide,
    val startSymbol: ErdEndSymbol,
    val endSymbol: ErdEndSymbol,
    val labelPoint: ErdPoint,
    val labelText: String,
)

/**
 * Pure-Kotlin ERD layout, junction detection, and crow's-foot connector routing.
 * Completely independent of Android/Compose and specific database drivers.
 */
object ErdLayoutEngine {

    fun detectJunctionEntities(diagram: SchemaDiagram): Set<String> {
        val relsByFrom = diagram.relationships.groupBy { it.resolvedFromEntityId }
        val junctions = HashSet<String>()
        for (node in diagram.tables) {
            val outgoing = relsByFrom[node.entityId].orEmpty().filterNot { it.isSelfReferencing }
            if (outgoing.size < 2) continue
            val fkCols = outgoing.flatMap { it.fromColumns }.toSet()
            val pkCols = node.fields.filter { it.isPrimaryKey }.map { it.name }.toSet()
            if (pkCols.isNotEmpty() && pkCols.all { it in fkCols }) {
                junctions.add(node.entityId)
            }
        }
        return junctions
    }

    fun estimateNodeHeight(node: SchemaTableNode, metrics: ErdLayoutMetrics): Float {
        val shownRows = minOf(node.fields.size, metrics.maxVisibleRows) +
            if (node.fields.size > metrics.maxVisibleRows) 1 else 0
        return metrics.headerHeight + shownRows.coerceAtLeast(1) * metrics.rowHeight + metrics.footerPadding
    }

    fun columnAnchorY(
        node: SchemaTableNode,
        columnName: String?,
        rect: ErdRect,
        metrics: ErdLayoutMetrics,
    ): Float {
        if (columnName != null) {
            val idx = node.fields.indexOfFirst { it.name == columnName }
            if (idx in 0 until metrics.maxVisibleRows) {
                return rect.y + metrics.headerHeight + (idx + 0.5f) * metrics.rowHeight
            }
        }
        return rect.y + rect.height / 2f
    }

    fun reconcilePositions(
        diagram: SchemaDiagram,
        savedPositions: Map<String, ErdPoint>,
        metrics: ErdLayoutMetrics,
    ): Map<String, ErdPoint> {
        if (diagram.tables.isEmpty()) return emptyMap()
        if (savedPositions.isEmpty()) {
            return autoLayout(diagram, metrics)
        }
        val result = LinkedHashMap<String, ErdPoint>(diagram.tables.size)
        val missing = ArrayList<SchemaTableNode>()
        var maxBottom = metrics.margin
        for (node in diagram.tables) {
            val saved = savedPositions[node.entityId]
            if (saved != null) {
                val clamped = clampPosition(
                    saved,
                    minX = WORKSPACE_MIN_BOUND,
                    minY = WORKSPACE_MIN_BOUND,
                    maxX = WORKSPACE_MAX_BOUND,
                    maxY = WORKSPACE_MAX_BOUND,
                )
                result[node.entityId] = clamped
                maxBottom = maxOf(maxBottom, clamped.y + estimateNodeHeight(node, metrics))
            } else {
                missing.add(node)
            }
        }
        if (missing.isNotEmpty()) {
            val startY = maxBottom + metrics.verticalGap
            val cols = ceil(sqrt(missing.size.toDouble())).toInt().coerceAtLeast(1)
            var currentY = startY
            var rowMaxH = 0f
            missing.forEachIndexed { index, node ->
                val col = index % cols
                if (index > 0 && col == 0) {
                    currentY += rowMaxH + metrics.verticalGap
                    rowMaxH = 0f
                }
                val x = metrics.margin + col * (metrics.cardWidth + metrics.horizontalGap)
                val h = estimateNodeHeight(node, metrics)
                rowMaxH = maxOf(rowMaxH, h)
                result[node.entityId] = ErdPoint(x, currentY)
            }
        }
        return result
    }

    fun autoLayout(
        diagram: SchemaDiagram,
        metrics: ErdLayoutMetrics,
    ): Map<String, ErdPoint> {
        if (diagram.tables.isEmpty()) return emptyMap()
        val junctions = detectJunctionEntities(diagram)
        val referencedTargets = diagram.relationships
            .filterNot { it.isSelfReferencing }
            .map { it.resolvedToEntityId }
            .toSet()
        val referencingSources = diagram.relationships
            .filterNot { it.isSelfReferencing }
            .map { it.resolvedFromEntityId }
            .toSet()

        // Order: pure parent tables -> mixed tables -> leaf child tables -> junction entities
        val ordered = diagram.tables.sortedWith(
            compareBy<SchemaTableNode> { node ->
                when {
                    node.entityId in junctions -> 3
                    node.entityId in referencedTargets && node.entityId !in referencingSources -> 0
                    node.entityId in referencedTargets -> 1
                    else -> 2
                }
            }.thenBy { it.obj.name },
        )

        val cols = ceil(sqrt(ordered.size.toDouble())).toInt().coerceAtLeast(1)
        val result = LinkedHashMap<String, ErdPoint>(ordered.size)
        var currentY = metrics.margin
        var rowMaxHeight = 0f

        ordered.forEachIndexed { index, node ->
            val col = index % cols
            if (index > 0 && col == 0) {
                currentY += rowMaxHeight + metrics.verticalGap
                rowMaxHeight = 0f
            }
            val x = metrics.margin + col * (metrics.cardWidth + metrics.horizontalGap)
            val h = estimateNodeHeight(node, metrics)
            rowMaxHeight = maxOf(rowMaxHeight, h)
            result[node.entityId] = ErdPoint(x, currentY)
        }
        return result
    }

    fun buildRects(
        diagram: SchemaDiagram,
        positions: Map<String, ErdPoint>,
        metrics: ErdLayoutMetrics,
    ): Map<String, ErdRect> {
        val rects = LinkedHashMap<String, ErdRect>(diagram.tables.size)
        for (node in diagram.tables) {
            val pos = positions[node.entityId] ?: continue
            rects[node.entityId] = ErdRect(
                x = pos.x,
                y = pos.y,
                width = metrics.cardWidth,
                height = estimateNodeHeight(node, metrics),
            )
        }
        return rects
    }

    fun fitToViewport(
        diagram: SchemaDiagram,
        positions: Map<String, ErdPoint>,
        viewportWidth: Float,
        viewportHeight: Float,
        metrics: ErdLayoutMetrics,
        minScale: Float = 0.35f,
        maxScale: Float = 1.5f,
    ): ErdViewportTransform {
        if (viewportWidth <= 0f || viewportHeight <= 0f || diagram.tables.isEmpty()) {
            return ErdViewportTransform(1f, 0f, 0f)
        }
        val rects = buildRects(diagram, positions, metrics).values
        if (rects.isEmpty()) return ErdViewportTransform(1f, 0f, 0f)

        val minX = rects.minOf { it.x }
        val minY = rects.minOf { it.y }
        val maxX = rects.maxOf { it.x + it.width }
        val maxY = rects.maxOf { it.y + it.height }
        val contentW = (maxX - minX).coerceAtLeast(1f)
        val contentH = (maxY - minY).coerceAtLeast(1f)
        val pad = 32f
        val availW = (viewportWidth - pad * 2).coerceAtLeast(64f)
        val availH = (viewportHeight - pad * 2).coerceAtLeast(64f)
        val scale = minOf(availW / contentW, availH / contentH).coerceIn(minScale, maxScale)

        val scaledW = contentW * scale
        val scaledH = contentH * scale
        val panX = (viewportWidth - scaledW) / 2f - minX * scale
        val panY = (viewportHeight - scaledH) / 2f - minY * scale
        return ErdViewportTransform(scale = scale, panX = panX, panY = panY)
    }

    const val WORKSPACE_MIN_BOUND = -4000f
    const val WORKSPACE_MAX_BOUND = 8000f

    fun clampPosition(
        point: ErdPoint,
        minX: Float = 0f,
        minY: Float = 0f,
        maxX: Float = 4000f,
        maxY: Float = 4000f,
    ): ErdPoint = ErdPoint(
        x = point.x.coerceIn(minX, maxX),
        y = point.y.coerceIn(minY, maxY),
    )

    fun computeConnectorRoutes(
        diagram: SchemaDiagram,
        rects: Map<String, ErdRect>,
        metrics: ErdLayoutMetrics,
    ): List<ErdConnectorRoute> {
        val nodesById = diagram.tables.associateBy { it.entityId }
        val groupedByPair = diagram.relationships.groupBy { rel ->
            val a = rel.resolvedFromEntityId
            val b = rel.resolvedToEntityId
            if (a <= b) a to b else b to a
        }

        val routes = ArrayList<ErdConnectorRoute>(diagram.relationships.size)
        for ((_, group) in groupedByPair) {
            val count = group.size
            group.forEachIndexed { laneIndex, rel ->
                val fromId = rel.resolvedFromEntityId
                val toId = rel.resolvedToEntityId
                val fromNode = nodesById[fromId] ?: return@forEachIndexed
                val toNode = nodesById[toId] ?: return@forEachIndexed
                val fromRect = rects[fromId] ?: return@forEachIndexed
                val toRect = rects[toId] ?: return@forEachIndexed

                val laneOffset = (laneIndex - (count - 1) / 2f) * 18f
                val startY = columnAnchorY(fromNode, rel.fromColumns.firstOrNull(), fromRect, metrics)
                val endY = columnAnchorY(toNode, rel.toColumns.firstOrNull(), toRect, metrics)

                val (startSymbol, endSymbol) = resolveEndSymbols(rel)
                val cardText = when (rel.cardinality) {
                    RelationshipCardinality.ONE_TO_ONE -> "1:1"
                    RelationshipCardinality.ONE_TO_MANY -> "1:N"
                    RelationshipCardinality.MANY_TO_MANY -> "N:M"
                }

                if (rel.isSelfReferencing) {
                    val loopOutX = fromRect.x + fromRect.width + 36f + laneIndex * 22f
                    val startPt = ErdPoint(fromRect.x + fromRect.width, startY)
                    val safeEndY = if (abs(endY - startY) < 12f) {
                        (endY - 18f).coerceAtLeast(fromRect.y + 12f)
                    } else {
                        endY
                    }
                    val endPt = ErdPoint(fromRect.x + fromRect.width, safeEndY)
                    val waypoints = listOf(
                        startPt,
                        ErdPoint(loopOutX, startPt.y),
                        ErdPoint(loopOutX, endPt.y),
                        endPt,
                    )
                    routes.add(
                        ErdConnectorRoute(
                            relationship = rel,
                            waypoints = waypoints,
                            startSide = AnchorSide.RIGHT,
                            endSide = AnchorSide.RIGHT,
                            startSymbol = startSymbol,
                            endSymbol = endSymbol,
                            labelPoint = ErdPoint(loopOutX + 6f, (startPt.y + endPt.y) / 2f),
                            labelText = cardText,
                        ),
                    )
                    return@forEachIndexed
                }

                val fromCenterX = fromRect.x + fromRect.width / 2f
                val toCenterX = toRect.x + toRect.width / 2f
                val horizontalOverlap = abs(fromCenterX - toCenterX) < (fromRect.width * 0.65f)

                val startSide: AnchorSide
                val endSide: AnchorSide
                val waypoints: List<ErdPoint>
                val labelPt: ErdPoint

                if (horizontalOverlap) {
                    // Vertically stacked: route cleanly around the right side
                    startSide = AnchorSide.RIGHT
                    endSide = AnchorSide.RIGHT
                    val startPt = ErdPoint(fromRect.x + fromRect.width, startY)
                    val endPt = ErdPoint(toRect.x + toRect.width, endY)
                    val channelX = maxOf(startPt.x, endPt.x) + 34f + laneOffset
                    waypoints = listOf(
                        startPt,
                        ErdPoint(channelX, startY),
                        ErdPoint(channelX, endY),
                        endPt,
                    )
                    labelPt = ErdPoint(channelX + 6f, (startY + endY) / 2f)
                } else if (fromCenterX < toCenterX) {
                    startSide = AnchorSide.RIGHT
                    endSide = AnchorSide.LEFT
                    val startPt = ErdPoint(fromRect.x + fromRect.width, startY)
                    val endPt = ErdPoint(toRect.x, endY)
                    val midX = (startPt.x + endPt.x) / 2f + laneOffset
                    waypoints = listOf(
                        startPt,
                        ErdPoint(midX, startY),
                        ErdPoint(midX, endY),
                        endPt,
                    )
                    labelPt = ErdPoint(midX, (startY + endY) / 2f)
                } else {
                    startSide = AnchorSide.LEFT
                    endSide = AnchorSide.RIGHT
                    val startPt = ErdPoint(fromRect.x, startY)
                    val endPt = ErdPoint(toRect.x + toRect.width, endY)
                    val midX = (startPt.x + endPt.x) / 2f + laneOffset
                    waypoints = listOf(
                        startPt,
                        ErdPoint(midX, startY),
                        ErdPoint(midX, endY),
                        endPt,
                    )
                    labelPt = ErdPoint(midX, (startY + endY) / 2f)
                }

                routes.add(
                    ErdConnectorRoute(
                        relationship = rel,
                        waypoints = waypoints,
                        startSide = startSide,
                        endSide = endSide,
                        startSymbol = startSymbol,
                        endSymbol = endSymbol,
                        labelPoint = labelPt,
                        labelText = cardText,
                    ),
                )
            }
        }
        return routes
    }

    private fun resolveEndSymbols(rel: SchemaRelationship): Pair<ErdEndSymbol, ErdEndSymbol> {
        val toSymbol = if (rel.isToOptional) ErdEndSymbol.OPTIONAL_ONE else ErdEndSymbol.MANDATORY_ONE
        val fromSymbol = when (rel.cardinality) {
            RelationshipCardinality.ONE_TO_ONE -> {
                if (rel.isFromOptional) ErdEndSymbol.OPTIONAL_ONE else ErdEndSymbol.MANDATORY_ONE
            }
            RelationshipCardinality.ONE_TO_MANY,
            RelationshipCardinality.MANY_TO_MANY -> {
                if (rel.isFromOptional) ErdEndSymbol.OPTIONAL_MANY else ErdEndSymbol.MANDATORY_MANY
            }
        }
        return fromSymbol to toSymbol
    }
}
