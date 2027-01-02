package com.mysteriouszero.mind.feature.database.data

import com.mysteriouszero.mind.database.drivers.sqlite.SqliteExecutor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mysteriouszero.mind.database.api.CreateIndexRequest
import com.mysteriouszero.mind.database.api.DatabaseObject
import com.mysteriouszero.mind.database.api.DatabaseObjectKind
import com.mysteriouszero.mind.database.api.QueryResult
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

    @Test
    fun backupAndRestorePreserveCommittedDataSupportWalAndRecoverOnFailure() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dbFile = File(context.cacheDir, "phase45_backup_${System.currentTimeMillis()}.db")
        val executor = SqliteExecutor()
        try {
            executor.openOrCreateDatabase(dbFile)
            executor.executeScript(
                """
                PRAGMA journal_mode = WAL;
                CREATE TABLE notes (id INTEGER PRIMARY KEY, body TEXT NOT NULL);
                INSERT INTO notes (id, body) VALUES (1, 'v1');
                """.trimIndent(),
            )

            // 1. Backup in WAL mode preserves committed data
            val backupResult = executor.checkpointAndReadBytes()
            assertTrue("Backup failed: ${backupResult.exceptionOrNull()}", backupResult.isSuccess)
            val backupBytes = backupResult.getOrThrow()

            // 2. Mutate database after backup
            executor.executeScript("UPDATE notes SET body = 'v2'; INSERT INTO notes (id, body) VALUES (2, 'extra');")

            // 3. Invalid restore bytes must fail and preserve current database ('v2')
            val badRestore = executor.restoreFromBytes("not a sqlite file".toByteArray())
            assertTrue(badRestore.isFailure)
            val afterBad = executor.executeScript("SELECT body FROM notes WHERE id = 1;")
            val afterBadRows = afterBad.primaryResult as QueryResult.Rows
            assertEquals("v2", afterBadRows.rows[0][0].displayText())

            // 4. Valid restore while WAL mode is active replaces contents with 'v1'
            val goodRestore = executor.restoreFromBytes(backupBytes)
            assertTrue("Restore failed: ${goodRestore.exceptionOrNull()}", goodRestore.isSuccess)
            val afterRestore = executor.executeScript("SELECT id, body FROM notes ORDER BY id;")
            val restoredRows = afterRestore.primaryResult as QueryResult.Rows
            assertEquals(1, restoredRows.rows.size)
            assertEquals("v1", restoredRows.rows[0][1].displayText())

            // 5. Reopen and query restored database
            executor.close()
            executor.openOrCreateDatabase(dbFile)
            val reopened = executor.executeScript("SELECT body FROM notes WHERE id = 1;")
            val reopenedRows = reopened.primaryResult as QueryResult.Rows
            assertEquals("v1", reopenedRows.rows[0][0].displayText())
        } finally {
            executor.close()
            dbFile.delete()
            File("${dbFile.absolutePath}-wal").delete()
            File("${dbFile.absolutePath}-shm").delete()
        }
    }

    @Test
    fun restoreFailureAfterCloseReopensOriginalDatabase() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dbFile = File(context.cacheDir, "phase45_restore_post_close_fail.db")
        val backupDir = File(dbFile.parentFile, "${dbFile.name}.restore.bak")
        dbFile.delete()
        backupDir.deleteRecursively()
        val executor = SqliteExecutor()

        try {
            executor.openOrCreateDatabase(dbFile)
            executor.executeScript("CREATE TABLE notes (id INTEGER PRIMARY KEY, body TEXT); INSERT INTO notes (id, body) VALUES (1, 'v1');")
            val validBackupBytes = executor.checkpointAndReadBytes().getOrThrow()

            executor.executeScript("UPDATE notes SET body = 'v2';")

            // Simulate a failure after currentDb.close() by blocking backupFile creation with a non-empty directory.
            backupDir.mkdirs()
            File(backupDir, "blocker").writeText("block")

            val failedRestore = executor.restoreFromBytes(validBackupBytes)
            assertTrue("Expected restore to fail when backup copy fails", failedRestore.isFailure)

            // Even though the connection was closed before the failure, the original DB must be reopened and intact.
            val afterFailure = executor.executeScript("SELECT body FROM notes WHERE id = 1;")
            val rows = afterFailure.primaryResult as QueryResult.Rows
            assertEquals("v2", rows.rows[0][0].displayText())
        } finally {
            executor.close()
            backupDir.deleteRecursively()
            dbFile.delete()
            File("${dbFile.absolutePath}-wal").delete()
            File("${dbFile.absolutePath}-shm").delete()
        }
    }
}
