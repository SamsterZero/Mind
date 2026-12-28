package com.mysteriouszero.mind.feature.database.data

import androidx.test.platform.app.InstrumentationRegistry
import com.mysteriouszero.mind.feature.database.domain.CellValue
import com.mysteriouszero.mind.feature.database.domain.QueryResult
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SqliteExecutorInstrumentedTest {

    private fun tempDbFile(name: String): File =
        File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, name)

    @Test
    fun createReopenCrudAndAllCellTypes() = runBlocking {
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

            executor.close()
            executor.openOrCreateDatabase(dbFile)

            val select = executor.executeScript("SELECT id, count, price, label, raw FROM items WHERE id = :id;", mapOf("id" to "1"))
            val rows = select.primaryResult as QueryResult.Rows
            assertEquals(1, rows.rows.size)
            assertEquals(CellValue.Integer(1L), rows.rows[0][0])
            assertEquals(CellValue.Integer(7L), rows.rows[0][1])
            assertEquals(CellValue.Real(3.5), rows.rows[0][2])
            assertEquals(CellValue.Text("hello"), rows.rows[0][3])
            assertTrue(rows.rows[0][4] is CellValue.Blob)

            val nullCheck = executor.executeScript("SELECT NULL;")
            val nullRows = nullCheck.primaryResult as QueryResult.Rows
            assertEquals(CellValue.Null, nullRows.rows[0][0])

            val del = executor.executeScript("DELETE FROM items WHERE id = 1;")
            assertEquals(1L, (del.primaryResult as QueryResult.Update).affectedRows)
        } finally {
            executor.close()
            dbFile.delete()
        }
    }

    @Test
    fun multiStatementRollbackOnFailureAndExplicitTransaction() = runBlocking {
        val executor = SqliteExecutor()
        try {
            executor.openInMemory("tx_test")
            executor.executeScript("CREATE TABLE t(id INTEGER PRIMARY KEY);")

            val failedMulti = executor.executeScript("INSERT INTO t VALUES (1); INSERT INTO nonexistent VALUES (2);")
            assertTrue(failedMulti.hasError)
            val afterFail = (executor.executeScript("SELECT COUNT(*) FROM t;").primaryResult as QueryResult.Rows)
            assertEquals(CellValue.Integer(0L), afterFail.rows[0][0])

            executor.executeScript("BEGIN; INSERT INTO t VALUES (10); ROLLBACK;")
            val afterExplicitRollback = (executor.executeScript("SELECT COUNT(*) FROM t;").primaryResult as QueryResult.Rows)
            assertEquals(CellValue.Integer(0L), afterExplicitRollback.rows[0][0])
        } finally {
            executor.close()
        }
    }

    @Test
    fun cancellationRollsBackTransactionAndRowLimitTruncates() = runBlocking {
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

            for (i in 1..10) {
                executor.executeScript("INSERT INTO nums VALUES (?1);", mapOf("1" to i.toString()))
            }
            val limited = executor.executeScript("SELECT v FROM nums;", maxRows = 5).primaryResult as QueryResult.Rows
            assertEquals(5, limited.rows.size)
            assertTrue(limited.truncated)
        } finally {
            executor.close()
        }
    }
}
