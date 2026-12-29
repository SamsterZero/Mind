package com.mysteriouszero.mind.feature.database.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mysteriouszero.mind.feature.database.domain.CreateIndexRequest
import com.mysteriouszero.mind.feature.database.domain.DatabaseObject
import com.mysteriouszero.mind.feature.database.domain.DatabaseObjectKind
import com.mysteriouszero.mind.feature.database.domain.QueryResult
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SqlitePhase45InstrumentedTest {

    @Test
    fun foreignKeysEnforcedByDefaultTriggersGeneratedColsIndexesAndMaintenance() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val mainDbFile = File(context.cacheDir, "phase45_main_${System.currentTimeMillis()}.db")
        val auxDbFile = File(context.cacheDir, "phase45_aux_${System.currentTimeMillis()}.db")
        val executor = SqliteExecutor()
        try {
            executor.openOrCreateDatabase(mainDbFile)

            // 1. Foreign keys are enforced by default without manual PRAGMA
            executor.executeScript(
                """
                CREATE TABLE parents (id INTEGER PRIMARY KEY);
                CREATE TABLE children (
                    id INTEGER PRIMARY KEY,
                    parent_id INTEGER NOT NULL REFERENCES parents(id)
                );
                CREATE TABLE metrics (
                    a INTEGER NOT NULL,
                    b INTEGER NOT NULL,
                    total INTEGER GENERATED ALWAYS AS (a + b) VIRTUAL
                );
                CREATE TRIGGER trg_after_parent
                AFTER INSERT ON parents
                BEGIN
                    SELECT 1;
                END;
                """.trimIndent(),
            )

            val fkFail = executor.executeScript("INSERT INTO children (id, parent_id) VALUES (1, 999);")
            assertTrue("Expected FK violation error by default", fkFail.hasError)
            assertTrue(fkFail.primaryResult is QueryResult.Error)

            // 2. Trigger discovery & inspection
            val objects = executor.listObjects()
            val triggerObj = objects.firstOrNull { it.kind == DatabaseObjectKind.TRIGGER && it.name == "trg_after_parent" }
            assertNotNull(triggerObj)
            val triggerDetails = executor.describeObject(triggerObj!!)
            assertNotNull(triggerDetails)
            assertEquals("parents", triggerDetails!!.fields.firstOrNull()?.name)
            assertTrue(triggerDetails.definitionSql?.contains("AFTER INSERT") == true)

            // 3. table_xinfo generated column detection
            val metricsDetails = executor.describeObject(DatabaseObject("metrics", DatabaseObjectKind.TABLE))!!
            val totalField = metricsDetails.fields.first { it.name == "total" }
            assertTrue(totalField.isGenerated)

            // 4. Index Explorer & Index Management
            val createRes = executor.createIndex(
                CreateIndexRequest(
                    indexName = "idx_children_parent",
                    tableName = "children",
                    columns = listOf("parent_id"),
                    isUnique = false,
                ),
            )
            assertTrue(createRes.isSuccess)
            val indexes = executor.listIndexes("children")
            assertTrue(indexes.any { it.name == "idx_children_parent" && it.columns == listOf("parent_id") })

            val dropRes = executor.dropIndex("idx_children_parent")
            assertTrue(dropRes.isSuccess)
            assertFalse(executor.listIndexes("children").any { it.name == "idx_children_parent" })

            // 5. Maintenance, diagnostics, properties & attach/detach
            val integrity = executor.checkIntegrity()
            assertTrue(integrity.isOk)
            assertTrue(executor.checkForeignKeys().isEmpty())
            assertTrue(executor.runAnalyze().isSuccess)
            assertTrue(executor.runReindex().isSuccess)
            assertTrue(executor.runVacuum().isSuccess)

            val props = executor.getDatabaseProperties()
            assertEquals("ON", props.details["Foreign keys"])

            // Create and attach aux DB
            val auxExec = SqliteExecutor()
            auxExec.openOrCreateDatabase(auxDbFile)
            auxExec.executeScript("CREATE TABLE aux_items (id INTEGER PRIMARY KEY);")
            auxExec.close()

            assertTrue(executor.attachDatabase(auxDbFile, "aux").isSuccess)
            assertTrue(executor.listAttachedDatabases().any { it.name == "aux" })
            assertTrue(executor.detachDatabase("aux").isSuccess)
            assertFalse(executor.listAttachedDatabases().any { it.name == "aux" })
        } finally {
            executor.close()
            mainDbFile.delete()
            auxDbFile.delete()
        }
    }
}
