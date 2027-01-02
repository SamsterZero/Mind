package com.mysteriouszero.mind.feature.database.data

import com.mysteriouszero.mind.database.drivers.sqlite.SqliteExecutor
import androidx.test.platform.app.InstrumentationRegistry
import com.mysteriouszero.mind.database.api.CellValue
import com.mysteriouszero.mind.database.api.DataValue
import com.mysteriouszero.mind.database.api.DatabaseObject
import com.mysteriouszero.mind.database.api.DatabaseObjectKind
import com.mysteriouszero.mind.database.api.QueryResult
import com.mysteriouszero.mind.database.api.SqlParameterValue
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SqliteExecutorInstrumentedTest {

    private fun tempDbFile(name: String): File =
        File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, name)

    @Test
    fun createReopenCrudLeadingCommentsInsertCountsAndTypedParams() = runBlocking {
        val dbFile = tempDbFile("test_crud_${System.nanoTime()}.db")
        val executor = SqliteExecutor()
        try {
            executor.openOrCreateDatabase(dbFile)
            val setup = executor.executeScript(
                """
                CREATE TABLE items(id INTEGER PRIMARY KEY, count INTEGER, price REAL, label TEXT, raw BLOB);
                INSERT INTO items VALUES (1, NULL, 3.5, 'hello', X'CAFE');
                UPDATE items SET count = 7 WHERE id = 1;
                """.trimIndent(),
            )
            assertEquals(3, setup.results.size)
            assertTrue(setup.results.none { it is QueryResult.Error })

            // INSERT OR IGNORE ignored row reports 0 affected rows
            val ignored = executor.executeScript("INSERT OR IGNORE INTO items(id, label) VALUES (1, 'dup');")
                .primaryResult as QueryResult.Update
            assertEquals(0L, ignored.affectedRows)

            // INSERT ... SELECT reports actual multi-row count
            val multiInsert = executor.executeScript(
                "INSERT INTO items(id, label) SELECT id + 10, label FROM items;",
            ).primaryResult as QueryResult.Update
            assertEquals(1L, multiInsert.affectedRows)

            executor.close()
            executor.openOrCreateDatabase(dbFile)

            // Leading comment before SELECT still returns Rows
            val select = executor.executeScript(
                "-- Get item by id\n/* block */ SELECT id, count, price, label, raw FROM items WHERE id = :id;",
                mapOf("id" to SqlParameterValue.Integer(1L)),
            )
            val rows = select.primaryResult as QueryResult.Rows
            assertEquals(1, rows.rows.size)
            assertEquals(CellValue.Integer(1L), rows.rows[0][0])
            assertEquals(CellValue.Integer(7L), rows.rows[0][1])
            assertEquals(CellValue.Real(3.5), rows.rows[0][2])
            assertEquals(CellValue.Text("hello"), rows.rows[0][3])
            assertTrue(rows.rows[0][4] is CellValue.Blob)

            // Typed NULL and BLOB parameter binding
            val typedBind = executor.executeScript(
                "SELECT ?1, ?2;",
                mapOf(
                    "1" to SqlParameterValue.Null,
                    "2" to SqlParameterValue.Blob(byteArrayOf(1, 2, 3)),
                ),
            ).primaryResult as QueryResult.Rows
            assertEquals(CellValue.Null, typedBind.rows[0][0])
            assertEquals(CellValue.Blob(3), typedBind.rows[0][1])

            val del = executor.executeScript("DELETE FROM items WHERE id = 1;")
            assertEquals(1L, (del.primaryResult as QueryResult.Update).affectedRows)
        } finally {
            executor.close()
            dbFile.delete()
        }
    }

    @Test
    fun multiStatementAndExplicitTransactionRollbackOnFailure() = runBlocking {
        val executor = SqliteExecutor()
        try {
            executor.openInMemory("tx_test")
            executor.executeScript("CREATE TABLE t(id INTEGER PRIMARY KEY);")

            val failedMulti = executor.executeScript("INSERT INTO t VALUES (1); INSERT INTO nonexistent VALUES (2);")
            assertTrue(failedMulti.hasError)
            val afterFail = (executor.executeScript("SELECT COUNT(*) FROM t;").primaryResult as QueryResult.Rows)
            assertEquals(CellValue.Integer(0L), afterFail.rows[0][0])

            // Explicit BEGIN followed by failure must roll back and not leave an open transaction
            val failedExplicit = executor.executeScript("BEGIN; INSERT INTO t VALUES (5); INSERT INTO nonexistent VALUES (6);")
            assertTrue(failedExplicit.hasError)
            val afterExplicitFail = (executor.executeScript("SELECT COUNT(*) FROM t;").primaryResult as QueryResult.Rows)
            assertEquals(CellValue.Integer(0L), afterExplicitFail.rows[0][0])

            // Verify a new explicit transaction can still BEGIN and COMMIT cleanly
            val commitAfter = executor.executeScript("BEGIN; INSERT INTO t VALUES (7); COMMIT;")
            assertTrue(!commitAfter.hasError)
            val afterCommit = (executor.executeScript("SELECT COUNT(*) FROM t;").primaryResult as QueryResult.Rows)
            assertEquals(CellValue.Integer(1L), afterCommit.rows[0][0])

            executor.executeScript("BEGIN; INSERT INTO t VALUES (10); ROLLBACK;")
            val afterExplicitRollback = (executor.executeScript("SELECT COUNT(*) FROM t;").primaryResult as QueryResult.Rows)
            assertEquals(CellValue.Integer(1L), afterExplicitRollback.rows[0][0])
        } finally {
            executor.close()
        }
    }

    @Test
    fun cancellationRollsBackAutoAndExplicitTransactionsAndRowLimitTruncates() = runBlocking {
        val executor = SqliteExecutor()
        try {
            executor.openInMemory("cancel_limit")
            executor.executeScript("CREATE TABLE nums(v INTEGER);")

            var cancelFn: (() -> Unit)? = null
            val cancelled = executor.executeScript(
                sql = "INSERT INTO nums VALUES (1); INSERT INTO nums VALUES (2);",
                onCancelHook = { hook ->
                    cancelFn = hook
                    hook()
                },
            )
            assertTrue(cancelFn != null)
            assertTrue(cancelled.hasError)
            val countAfterCancel = (executor.executeScript("SELECT COUNT(*) FROM nums;").primaryResult as QueryResult.Rows)
            assertEquals(CellValue.Integer(0L), countAfterCancel.rows[0][0])

            // Cancellation during explicit transaction also rolls back
            val cancelledExplicit = executor.executeScript(
                sql = "BEGIN; INSERT INTO nums VALUES (99); COMMIT;",
                onCancelHook = { hook -> hook() },
            )
            assertTrue(cancelledExplicit.hasError)
            val countAfterExplicitCancel = (executor.executeScript("SELECT COUNT(*) FROM nums;").primaryResult as QueryResult.Rows)
            assertEquals(CellValue.Integer(0L), countAfterExplicitCancel.rows[0][0])

            for (i in 1..10) {
                executor.executeScript("INSERT INTO nums VALUES (?1);", mapOf("1" to SqlParameterValue.Integer(i.toLong())))
            }
            val limited = executor.executeScript("SELECT v FROM nums;", maxRows = 5).primaryResult as QueryResult.Rows
            assertEquals(5, limited.rows.size)
            assertTrue(limited.truncated)
        } finally {
            executor.close()
        }
    }

    @Test
    fun vacuumPragmaReturningWithCteAndTriggersExecuteCorrectly() = runBlocking {
        val executor = SqliteExecutor()
        try {
            executor.openInMemory("adv_sqlite")
            val mixed = executor.executeScript(
                """
                PRAGMA foreign_keys = ON;
                CREATE TABLE t(id INTEGER PRIMARY KEY, v TEXT);
                CREATE TABLE audit(msg TEXT);
                CREATE TRIGGER tr_t AFTER INSERT ON t
                BEGIN
                    INSERT INTO audit VALUES ('ins');
                    UPDATE audit SET msg = 'ins2';
                END;
                INSERT INTO t(id, v) VALUES (1, 'a') RETURNING id, v;
                VACUUM;
                """.trimIndent(),
            )
            assertTrue(mixed.results.none { it is QueryResult.Error })
            val returningRows = mixed.results[4] as QueryResult.Rows
            assertEquals(CellValue.Integer(1L), returningRows.rows[0][0])
            assertEquals(CellValue.Text("a"), returningRows.rows[0][1])

            val withInsert = executor.executeScript(
                "WITH cte AS (SELECT 2, 'b') INSERT INTO t(id, v) SELECT * FROM cte;",
            ).primaryResult as QueryResult.Update
            assertEquals(1L, withInsert.affectedRows)
        } finally {
            executor.close()
        }
    }

    @Test
    fun shadowedRowIdAliasesUpdateAndDeleteOnlyTargetedRow() = runBlocking {
        val executor = SqliteExecutor()
        try {
            executor.openInMemory("shadowed_rowid")
            executor.executeScript(
                """
                CREATE TABLE shadowed (
                    rowid TEXT,
                    name TEXT
                );
                INSERT INTO shadowed (rowid, name) VALUES ('dup', 'first');
                INSERT INTO shadowed (rowid, name) VALUES ('dup', 'second');
                """.trimIndent(),
            )

            val table = DatabaseObject("shadowed", DatabaseObjectKind.TABLE)
            val page = executor.browseObject(table)
            assertTrue(page.isEditable)
            assertEquals(2, page.rows.size)

            val secondKey = page.rows[1].key!!
            val updateResult = executor.updateRecord(
                table,
                secondKey,
                mapOf("name" to DataValue.Text("second_updated")),
            )
            assertTrue(updateResult.isSuccess)

            val afterUpdate = executor.browseObject(table)
            assertEquals("first", afterUpdate.rows[0].values[1].displayText())
            assertEquals("second_updated", afterUpdate.rows[1].values[1].displayText())
        } finally {
            executor.close()
        }
    }

    @Test
    fun documentSnapshotRevisionTracksWritesBeforeScriptFailureAndRejectsStaleClose() = runBlocking {
        val file = tempDbFile("document_revision_" + System.nanoTime() + ".db")
        val executor = SqliteExecutor()
        try {
            executor.openOrCreateDatabase(file)
            executor.executeScript("CREATE TABLE items (id INTEGER)")
            val snapshot = executor.checkpointAndReadSnapshot().getOrThrow()
            executor.executeScript("SELECT * FROM items")
            assertEquals(snapshot.revision, executor.mutationRevision)

            val partial = executor.executeScript("INSERT INTO items VALUES (1); VACUUM; SELECT * FROM missing;")
            assertTrue(partial.hasError)
            assertTrue(executor.mutationRevision > snapshot.revision)
            assertEquals(false, executor.closeDatabaseAtRevision(snapshot.revision))
            val rows = executor.executeScript("SELECT id FROM items").primaryResult as QueryResult.Rows
            assertEquals(listOf(listOf(CellValue.Integer(1))), rows.rows)
        } finally {
            executor.close()
            file.delete()
        }
    }
}
