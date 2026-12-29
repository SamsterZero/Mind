package com.mysteriouszero.mind.feature.database.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeLeft
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mysteriouszero.mind.core.designsystem.MindTheme
import com.mysteriouszero.mind.feature.database.data.SqliteExecutor
import com.mysteriouszero.mind.feature.database.domain.ErdLayoutEngine
import com.mysteriouszero.mind.feature.database.domain.ErdLayoutMetrics
import com.mysteriouszero.mind.feature.database.domain.ErdPoint
import com.mysteriouszero.mind.feature.database.domain.RelationshipCardinality
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ErdDiagramInstrumentedTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun sqliteSchemaDiagramAndInteractiveErdDragZoomAndPersistence() = runBlocking {
        val executor = SqliteExecutor()
        try {
            executor.openInMemory("erd_test")
            executor.executeScript(
                """
                PRAGMA foreign_keys = ON;
                CREATE TABLE users (id INTEGER PRIMARY KEY, email TEXT NOT NULL);
                CREATE TABLE profiles (user_id INTEGER PRIMARY KEY NOT NULL REFERENCES users(id));
                CREATE TABLE orders (id INTEGER PRIMARY KEY, user_id INTEGER REFERENCES users(id));
                CREATE TABLE roles (id INTEGER PRIMARY KEY, name TEXT NOT NULL);
                CREATE TABLE user_roles (
                    user_id INTEGER NOT NULL REFERENCES users(id),
                    role_id INTEGER NOT NULL REFERENCES roles(id),
                    PRIMARY KEY (user_id, role_id)
                );
                CREATE TABLE employees (
                    id INTEGER PRIMARY KEY,
                    manager_id INTEGER REFERENCES employees(id)
                );
                CREATE TABLE messages (
                    id INTEGER PRIMARY KEY,
                    sender_id INTEGER NOT NULL REFERENCES users(id),
                    recipient_id INTEGER NOT NULL REFERENCES users(id)
                );
                """.trimIndent(),
            )

            val diagram = executor.loadSchemaDiagram()
            val tableNames = diagram.tables.map { it.obj.name }
            assertTrue(
                tableNames.containsAll(
                    listOf("users", "profiles", "orders", "roles", "user_roles", "employees", "messages"),
                ),
            )
            assertEquals(7, diagram.relationships.size)

            val profileRel = diagram.relationships.first { it.fromTable == "profiles" }
            assertEquals(RelationshipCardinality.ONE_TO_ONE, profileRel.cardinality)
            assertEquals(false, profileRel.isFromOptional)

            val orderRel = diagram.relationships.first { it.fromTable == "orders" }
            assertEquals(RelationshipCardinality.ONE_TO_MANY, orderRel.cardinality)
            assertEquals(true, orderRel.isFromOptional)

            val selfRel = diagram.relationships.first { it.fromTable == "employees" }
            assertTrue(selfRel.isSelfReferencing)

            val msgRels = diagram.relationships.filter { it.fromTable == "messages" }
            assertEquals(2, msgRels.size)

            val junctions = ErdLayoutEngine.detectJunctionEntities(diagram)
            assertTrue(junctions.contains("TABLE:user_roles"))

            val initialPositions = ErdLayoutEngine.autoLayout(diagram, ErdLayoutMetrics())
            var savedPositions by mutableStateOf(initialPositions)
            var isSheetOpen by mutableStateOf(true)

            composeRule.setContent {
                MindTheme {
                    if (isSheetOpen) {
                        ErdDiagramSheet(
                            connectionName = "erd_test",
                            diagram = diagram,
                            isLoading = false,
                            savedPositions = savedPositions,
                            onSavePositions = { savedPositions = it },
                            onResetLayout = { savedPositions = emptyMap() },
                            onRefresh = {},
                            onNavigateToTable = {},
                            onDismiss = { isSheetOpen = false },
                        )
                    }
                }
            }

            composeRule.onNodeWithText("ER Diagram").assertIsDisplayed()
            composeRule.onNodeWithText("users").assertIsDisplayed()
            composeRule.onNodeWithText("user_roles [N:M]").assertIsDisplayed()

            // 1. Drag "users" at fit/default zoom and verify ONLY "users" moves
            val beforeUsers = savedPositions.getValue("TABLE:users")
            val beforeOrders = savedPositions.getValue("TABLE:orders")
            val beforeProfiles = savedPositions.getValue("TABLE:profiles")

            composeRule.onNodeWithText("users").performTouchInput {
                swipe(
                    start = center,
                    end = center + Offset(120f, 80f),
                    durationMillis = 250L,
                )
            }
            composeRule.waitForIdle()

            val afterUsers1 = savedPositions.getValue("TABLE:users")
            assertTrue(
                "Expected users X to increase on right drag: before=$beforeUsers after=$afterUsers1",
                afterUsers1.x > beforeUsers.x + 20f,
            )
            assertTrue(
                "Expected users Y to increase on down drag: before=$beforeUsers after=$afterUsers1",
                afterUsers1.y > beforeUsers.y + 10f,
            )
            assertEquals(beforeOrders, savedPositions.getValue("TABLE:orders"))
            assertEquals(beforeProfiles, savedPositions.getValue("TABLE:profiles"))

            // 2. Verify connector routes update to match the new "users" position
            val metrics = ErdLayoutMetrics()
            val routesAfter = ErdLayoutEngine.computeConnectorRoutes(
                diagram,
                ErdLayoutEngine.buildRects(diagram, savedPositions, metrics),
                metrics,
            )
            val orderRoute = routesAfter.first { it.relationship.fromTable == "orders" }
            assertNotNull(orderRoute)
            assertTrue(orderRoute.waypoints.last().y >= afterUsers1.y)

            // 3. Zoom in (~200%) and drag "users" again; verify other entities remain stationary
            repeat(4) {
                composeRule.onNodeWithContentDescription("Zoom in").performClick()
            }
            composeRule.waitForIdle()
            val beforeZoomInDrag = savedPositions.getValue("TABLE:users")
            composeRule.onNodeWithText("users").performTouchInput {
                swipe(
                    start = center,
                    end = center + Offset(100f, 0f),
                    durationMillis = 250L,
                )
            }
            composeRule.waitForIdle()
            val afterZoomInDrag = savedPositions.getValue("TABLE:users")
            assertTrue(afterZoomInDrag.x > beforeZoomInDrag.x + 10f)
            assertEquals(beforeOrders, savedPositions.getValue("TABLE:orders"))

            // 4. Zoom out (~50%) and drag "users" back left; verify other entities remain stationary
            repeat(6) {
                composeRule.onNodeWithContentDescription("Zoom out").performClick()
            }
            composeRule.waitForIdle()
            val beforeZoomOutDrag = savedPositions.getValue("TABLE:users")
            composeRule.onNodeWithText("users").performTouchInput {
                swipeLeft()
            }
            composeRule.waitForIdle()
            val afterZoomOutDrag = savedPositions.getValue("TABLE:users")
            assertTrue(afterZoomOutDrag.x < beforeZoomOutDrag.x)
            assertTrue(afterZoomOutDrag.x >= 0f && afterZoomOutDrag.y >= 0f)
            assertEquals(beforeOrders, savedPositions.getValue("TABLE:orders"))

            // 5. Pinch on diagram without moving any entity
            val beforePinch = savedPositions.toMap()
            composeRule.onNodeWithText("ER Diagram").assertIsDisplayed()
            composeRule.onNodeWithText("orders").performTouchInput {
                pinch(
                    start0 = center + Offset(-40f, 0f),
                    end0 = center + Offset(-80f, 0f),
                    start1 = center + Offset(40f, 0f),
                    end1 = center + Offset(80f, 0f),
                )
            }
            composeRule.waitForIdle()
            assertTrue(abs(savedPositions.getValue("TABLE:orders").x - beforePinch.getValue("TABLE:orders").x) < 1f)

            // 6. Close and reopen sheet; verify persisted position is restored
            val persistedUsers = savedPositions.getValue("TABLE:users")
            isSheetOpen = false
            composeRule.waitForIdle()
            isSheetOpen = true
            composeRule.waitForIdle()
            composeRule.onNodeWithText("users").assertIsDisplayed()
            assertEquals(persistedUsers, savedPositions.getValue("TABLE:users"))

            // 7. Dragging down on the sheet header dismisses the ERD sheet
            composeRule.onNodeWithText("ER Diagram").performTouchInput {
                swipe(
                    start = center,
                    end = center + Offset(0f, 600f),
                    durationMillis = 250L,
                )
            }
            composeRule.waitForIdle()
            assertEquals(false, isSheetOpen)
        } finally {
            executor.close()
        }
    }
}
