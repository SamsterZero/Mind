package com.mysteriouszero.mind.feature.database.domain

import com.mysteriouszero.mind.database.api.DatabaseObject
import com.mysteriouszero.mind.database.api.DatabaseObjectField
import com.mysteriouszero.mind.database.api.DatabaseObjectKind
import com.mysteriouszero.mind.database.api.RelationshipCardinality
import com.mysteriouszero.mind.database.api.SchemaDiagram
import com.mysteriouszero.mind.database.api.SchemaRelationship
import com.mysteriouszero.mind.database.api.SchemaTableNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ErdLayoutEngineTest {

    private val metrics = ErdLayoutMetrics()

    private fun tableNode(name: String, vararg fields: DatabaseObjectField): SchemaTableNode {
        val obj = DatabaseObject(name = name, kind = DatabaseObjectKind.TABLE)
        return SchemaTableNode(obj = obj, fields = fields.toList(), entityId = obj.stableId)
    }

    @Test
    fun `detects junction entities for many to many relationships`() {
        val users = tableNode("users", DatabaseObjectField("id", "INTEGER", isPrimaryKey = true))
        val roles = tableNode("roles", DatabaseObjectField("id", "INTEGER", isPrimaryKey = true))
        val userRoles = tableNode(
            "user_roles",
            DatabaseObjectField("user_id", "INTEGER", nullable = false, isPrimaryKey = true),
            DatabaseObjectField("role_id", "INTEGER", nullable = false, isPrimaryKey = true),
        )
        val diagram = SchemaDiagram(
            tables = listOf(users, roles, userRoles),
            relationships = listOf(
                SchemaRelationship(
                    fromEntityId = userRoles.entityId,
                    toEntityId = users.entityId,
                    fromTable = "user_roles",
                    fromColumns = listOf("user_id"),
                    toTable = "users",
                    toColumns = listOf("id"),
                    cardinality = RelationshipCardinality.ONE_TO_MANY,
                    isFromOptional = false,
                ),
                SchemaRelationship(
                    fromEntityId = userRoles.entityId,
                    toEntityId = roles.entityId,
                    fromTable = "user_roles",
                    fromColumns = listOf("role_id"),
                    toTable = "roles",
                    toColumns = listOf("id"),
                    cardinality = RelationshipCardinality.ONE_TO_MANY,
                    isFromOptional = false,
                ),
            ),
        )

        val junctions = ErdLayoutEngine.detectJunctionEntities(diagram)
        assertEquals(setOf(userRoles.entityId), junctions)
    }

    @Test
    fun `resolves crow foot symbols for 1 to 1, 1 to N, mandatory and optional participation`() {
        val users = tableNode("users", DatabaseObjectField("id", "INTEGER", isPrimaryKey = true))
        val profiles = tableNode(
            "profiles",
            DatabaseObjectField("user_id", "INTEGER", nullable = false, isPrimaryKey = true),
        )
        val orders = tableNode(
            "orders",
            DatabaseObjectField("id", "INTEGER", isPrimaryKey = true),
            DatabaseObjectField("user_id", "INTEGER", nullable = true),
        )
        val diagram = SchemaDiagram(
            tables = listOf(users, profiles, orders),
            relationships = listOf(
                SchemaRelationship(
                    fromEntityId = profiles.entityId,
                    toEntityId = users.entityId,
                    fromTable = "profiles",
                    fromColumns = listOf("user_id"),
                    toTable = "users",
                    toColumns = listOf("id"),
                    cardinality = RelationshipCardinality.ONE_TO_ONE,
                    isFromOptional = false,
                ),
                SchemaRelationship(
                    fromEntityId = orders.entityId,
                    toEntityId = users.entityId,
                    fromTable = "orders",
                    fromColumns = listOf("user_id"),
                    toTable = "users",
                    toColumns = listOf("id"),
                    cardinality = RelationshipCardinality.ONE_TO_MANY,
                    isFromOptional = true,
                ),
            ),
        )

        val positions = ErdLayoutEngine.autoLayout(diagram, metrics)
        val rects = ErdLayoutEngine.buildRects(diagram, positions, metrics)
        val routes = ErdLayoutEngine.computeConnectorRoutes(diagram, rects, metrics)

        assertEquals(2, routes.size)
        assertEquals(ErdEndSymbol.MANDATORY_ONE, routes[0].startSymbol)
        assertEquals(ErdEndSymbol.MANDATORY_ONE, routes[0].endSymbol)
        assertEquals("1:1", routes[0].labelText)

        assertEquals(ErdEndSymbol.OPTIONAL_MANY, routes[1].startSymbol)
        assertEquals(ErdEndSymbol.MANDATORY_ONE, routes[1].endSymbol)
        assertEquals("1:N", routes[1].labelText)
    }

    @Test
    fun `routes self referencing foreign keys as readable external loops`() {
        val employees = tableNode(
            "employees",
            DatabaseObjectField("id", "INTEGER", isPrimaryKey = true),
            DatabaseObjectField("manager_id", "INTEGER", nullable = true),
        )
        val diagram = SchemaDiagram(
            tables = listOf(employees),
            relationships = listOf(
                SchemaRelationship(
                    fromEntityId = employees.entityId,
                    toEntityId = employees.entityId,
                    fromTable = "employees",
                    fromColumns = listOf("manager_id"),
                    toTable = "employees",
                    toColumns = listOf("id"),
                    cardinality = RelationshipCardinality.ONE_TO_MANY,
                    isFromOptional = true,
                ),
            ),
        )

        val positions = mapOf(employees.entityId to ErdPoint(32f, 32f))
        val rects = ErdLayoutEngine.buildRects(diagram, positions, metrics)
        val routes = ErdLayoutEngine.computeConnectorRoutes(diagram, rects, metrics)

        assertEquals(1, routes.size)
        val route = routes.first()
        assertEquals(4, route.waypoints.size)
        assertEquals(AnchorSide.RIGHT, route.startSide)
        assertEquals(AnchorSide.RIGHT, route.endSide)
        val rightEdge = 32f + metrics.cardWidth
        assertTrue(route.waypoints[1].x > rightEdge)
        assertNotEquals(route.waypoints.first().y, route.waypoints.last().y)
    }

    @Test
    fun `separates multiple relationships between the same two entities and updates on drag`() {
        val users = tableNode("users", DatabaseObjectField("id", "INTEGER", isPrimaryKey = true))
        val messages = tableNode(
            "messages",
            DatabaseObjectField("id", "INTEGER", isPrimaryKey = true),
            DatabaseObjectField("sender_id", "INTEGER", nullable = false),
            DatabaseObjectField("recipient_id", "INTEGER", nullable = false),
        )
        val diagram = SchemaDiagram(
            tables = listOf(users, messages),
            relationships = listOf(
                SchemaRelationship(
                    id = "sender",
                    fromEntityId = messages.entityId,
                    toEntityId = users.entityId,
                    fromTable = "messages",
                    fromColumns = listOf("sender_id"),
                    toTable = "users",
                    toColumns = listOf("id"),
                ),
                SchemaRelationship(
                    id = "recipient",
                    fromEntityId = messages.entityId,
                    toEntityId = users.entityId,
                    fromTable = "messages",
                    fromColumns = listOf("recipient_id"),
                    toTable = "users",
                    toColumns = listOf("id"),
                ),
            ),
        )

        val pos1 = mapOf(users.entityId to ErdPoint(0f, 0f), messages.entityId to ErdPoint(400f, 40f))
        val routes1 = ErdLayoutEngine.computeConnectorRoutes(
            diagram,
            ErdLayoutEngine.buildRects(diagram, pos1, metrics),
            metrics,
        )
        assertEquals(2, routes1.size)
        // Distinct lane X coordinates so lines do not overlap
        assertNotEquals(routes1[0].waypoints[1].x, routes1[1].waypoints[1].x)
        // Anchors attach to left edge of messages (400) and right edge of users (0 + cardWidth)
        assertEquals(400f, routes1[0].waypoints.first().x)
        assertEquals(metrics.cardWidth, routes1[0].waypoints.last().x)

        // Simulate dragging messages to (520f, 120f)
        val pos2 = mapOf(users.entityId to ErdPoint(0f, 0f), messages.entityId to ErdPoint(520f, 120f))
        val routes2 = ErdLayoutEngine.computeConnectorRoutes(
            diagram,
            ErdLayoutEngine.buildRects(diagram, pos2, metrics),
            metrics,
        )
        assertEquals(520f, routes2[0].waypoints.first().x)
        assertTrue(routes2[0].waypoints.first().y > routes1[0].waypoints.first().y)
    }

    @Test
    fun `reconcilePositions preserves saved positions and fits large diagrams`() {
        val tables = (1..20).map { i ->
            tableNode("table_$i", DatabaseObjectField("id", "INTEGER", isPrimaryKey = true))
        }
        val diagram = SchemaDiagram(tables = tables, relationships = emptyList())
        val saved = mapOf(tables[0].entityId to ErdPoint(150f, 250f))

        val reconciled = ErdLayoutEngine.reconcilePositions(diagram, saved, metrics)
        assertEquals(20, reconciled.size)
        assertEquals(ErdPoint(150f, 250f), reconciled[tables[0].entityId])

        val fit = ErdLayoutEngine.fitToViewport(
            diagram = diagram,
            positions = reconciled,
            viewportWidth = 800f,
            viewportHeight = 600f,
            metrics = metrics,
        )
        assertTrue(fit.scale in 0.35f..1.5f)
    }

    @Test
    fun `clamping near canvas boundary keeps connectors attached to valid entity edges`() {
        val users = tableNode("users", DatabaseObjectField("id", "INTEGER", isPrimaryKey = true))
        val orders = tableNode(
            "orders",
            DatabaseObjectField("id", "INTEGER", isPrimaryKey = true),
            DatabaseObjectField("user_id", "INTEGER", nullable = false),
        )
        val diagram = SchemaDiagram(
            tables = listOf(users, orders),
            relationships = listOf(
                SchemaRelationship(
                    fromEntityId = orders.entityId,
                    toEntityId = users.entityId,
                    fromTable = "orders",
                    fromColumns = listOf("user_id"),
                    toTable = "users",
                    toColumns = listOf("id"),
                    cardinality = RelationshipCardinality.ONE_TO_MANY,
                    isFromOptional = false,
                ),
            ),
        )

        val clamped = ErdLayoutEngine.clampPosition(ErdPoint(-120f, -45f))
        assertEquals(ErdPoint(0f, 0f), clamped)

        val positions = mapOf(users.entityId to clamped, orders.entityId to ErdPoint(350f, 20f))
        val rects = ErdLayoutEngine.buildRects(diagram, positions, metrics)
        val routes = ErdLayoutEngine.computeConnectorRoutes(diagram, rects, metrics)

        assertEquals(1, routes.size)
        val route = routes.first()
        assertEquals(350f, route.waypoints.first().x)
        assertEquals(metrics.cardWidth, route.waypoints.last().x)
        assertEquals(ErdEndSymbol.MANDATORY_MANY, route.startSymbol)
        assertEquals(ErdEndSymbol.MANDATORY_ONE, route.endSymbol)
    }

    @Test
    fun `separates three overlapping relationships between the same two entities`() {
        val users = tableNode("users", DatabaseObjectField("id", "INTEGER", isPrimaryKey = true))
        val audit = tableNode(
            "audit_log",
            DatabaseObjectField("id", "INTEGER", isPrimaryKey = true),
            DatabaseObjectField("created_by", "INTEGER", nullable = false),
            DatabaseObjectField("updated_by", "INTEGER", nullable = true),
            DatabaseObjectField("approved_by", "INTEGER", nullable = true),
        )
        val diagram = SchemaDiagram(
            tables = listOf(users, audit),
            relationships = listOf("created_by", "updated_by", "approved_by").map { col ->
                SchemaRelationship(
                    id = col,
                    fromEntityId = audit.entityId,
                    toEntityId = users.entityId,
                    fromTable = "audit_log",
                    fromColumns = listOf(col),
                    toTable = "users",
                    toColumns = listOf("id"),
                )
            },
        )
        val positions = mapOf(users.entityId to ErdPoint(0f, 0f), audit.entityId to ErdPoint(420f, 0f))
        val routes = ErdLayoutEngine.computeConnectorRoutes(
            diagram,
            ErdLayoutEngine.buildRects(diagram, positions, metrics),
            metrics,
        )
        assertEquals(3, routes.size)
        val distinctMidXs = routes.map { it.waypoints[1].x }.toSet()
        assertEquals(3, distinctMidXs.size)
    }

    @Test
    fun `reconcilePositions preserves negative coordinates within workspace bounds`() {
        val users = tableNode("users", DatabaseObjectField("id", "INTEGER", isPrimaryKey = true))
        val orders = tableNode("orders", DatabaseObjectField("id", "INTEGER", isPrimaryKey = true))
        val diagram = SchemaDiagram(tables = listOf(users, orders), relationships = emptyList())
        val saved = mapOf(
            users.entityId to ErdPoint(-120f, -180f),
            orders.entityId to ErdPoint(420f, -60f),
        )

        val reconciled = ErdLayoutEngine.reconcilePositions(diagram, saved, metrics)

        assertEquals(ErdPoint(-120f, -180f), reconciled[users.entityId])
        assertEquals(ErdPoint(420f, -60f), reconciled[orders.entityId])
    }
}
