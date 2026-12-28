package com.mysteriouszero.mind.feature.database.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeRight
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mysteriouszero.mind.core.designsystem.MindTheme
import com.mysteriouszero.mind.feature.database.data.SqliteExecutor
import com.mysteriouszero.mind.feature.database.domain.ErdLayoutEngine
import com.mysteriouszero.mind.feature.database.domain.ErdPoint
import com.mysteriouszero.mind.feature.database.domain.RelationshipCardinality
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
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

            var savedPositions: Map<String, ErdPoint> = emptyMap()
            composeRule.setContent {
                MindTheme {
                    ErdDiagramSheet(
                        connectionName = "erd_test",
                        diagram = diagram,
                        isLoading = false,
                        savedPositions = savedPositions,
                        onSavePositions = { savedPositions = it },
                        onResetLayout = { savedPositions = emptyMap() },
                        onRefresh = {},
                        onNavigateToTable = {},
                        onDismiss = {},
                    )
                }
            }

            composeRule.onNodeWithText("ER Diagram").assertIsDisplayed()
            composeRule.onNodeWithText("users").assertIsDisplayed()
            composeRule.onNodeWithText("user_roles [N:M]").assertIsDisplayed()

            // Test zoom and fit controls
            composeRule.onNodeWithContentDescription("Zoom in").performClick()
            composeRule.onNodeWithContentDescription("Fit to screen").performClick()

            // Drag an entity and verify savedPositions updates
            val before = savedPositions.toMap()
            composeRule.onNodeWithText("users").performTouchInput {
                swipeRight()
                swipeDown()
            }
            composeRule.waitForIdle()
            assertTrue(savedPositions.isNotEmpty())
            if (before.containsKey("TABLE:users")) {
                assertNotEquals(before["TABLE:users"], savedPositions["TABLE:users"])
            }
        } finally {
            executor.close()
        }
    }
}
