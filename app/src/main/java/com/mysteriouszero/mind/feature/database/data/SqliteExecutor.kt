package com.mysteriouszero.mind.feature.database.data

import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.os.CancellationSignal
import android.os.OperationCanceledException
import com.mysteriouszero.mind.feature.database.domain.CellValue
import com.mysteriouszero.mind.feature.database.domain.DatabaseConnectionInfo
import com.mysteriouszero.mind.feature.database.domain.QueryExecutionSummary
import com.mysteriouszero.mind.feature.database.domain.QueryResult
import com.mysteriouszero.mind.feature.database.domain.SqlExecutor
import com.mysteriouszero.mind.feature.database.domain.SqlStatementSplitter
import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Android SQLite implementation of [SqlExecutor] running all I/O on [ioDispatcher],
 * supporting [CancellationSignal], explicit transaction wrapping, and typed [CellValue] extraction.
 */
class SqliteExecutor(
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : SqlExecutor {

    private val dbMutex = Mutex()
    private var database: SQLiteDatabase? = null

    private val _activeConnection = MutableStateFlow<DatabaseConnectionInfo?>(null)
    override val activeConnection: StateFlow<DatabaseConnectionInfo?> = _activeConnection.asStateFlow()

    override suspend fun openOrCreateDatabase(file: File): DatabaseConnectionInfo = withContext(ioDispatcher) {
        dbMutex.withLock {
            database?.close()
            file.parentFile?.mkdirs()
            val db = SQLiteDatabase.openOrCreateDatabase(file, null)
            database = db
            val info = DatabaseConnectionInfo(
                id = file.absolutePath,
                displayName = file.name,
                path = file.absolutePath,
                isInMemory = false,
            )
            _activeConnection.value = info
            info
        }
    }

    override suspend fun openInMemory(name: String): DatabaseConnectionInfo = withContext(ioDispatcher) {
        dbMutex.withLock {
            database?.close()
            val db = SQLiteDatabase.create(null)
            database = db
            val info = DatabaseConnectionInfo(
                id = ":memory:$name",
                displayName = name,
                path = ":memory:",
                isInMemory = true,
            )
            _activeConnection.value = info
            info
        }
    }

    override suspend fun executeScript(
        sql: String,
        parameters: Map<String, String>,
        maxRows: Int,
        onCancelHook: ((() -> Unit) -> Unit)?,
    ): QueryExecutionSummary = withContext(ioDispatcher) {
        val totalStartNs = System.nanoTime()
        val statements = SqlStatementSplitter.split(sql)
        if (statements.isEmpty()) {
            return@withContext QueryExecutionSummary(emptyList(), 0L)
        }

        val cancelSignal = CancellationSignal()
        onCancelHook?.invoke { cancelSignal.cancel() }

        dbMutex.withLock {
            val db = database ?: return@withContext QueryExecutionSummary(
                results = listOf(
                    QueryResult.Error(
                        message = "No database connection is open.",
                        statementSql = statements.first().sql,
                        statementStartOffset = statements.first().startOffset,
                        durationMs = 0L,
                    ),
                ),
                totalDurationMs = 0L,
            )

            if (cancelSignal.isCanceled || !currentCoroutineContext().isActive) {
                return@withContext QueryExecutionSummary(
                    results = listOf(
                        QueryResult.Error(
                            message = "Query cancelled.",
                            statementSql = statements.first().sql,
                            statementStartOffset = statements.first().startOffset,
                            durationMs = 0L,
                        ),
                    ),
                    totalDurationMs = (System.nanoTime() - totalStartNs) / 1_000_000L,
                )
            }

            val results = ArrayList<QueryResult>(statements.size)
            val manageTransaction = statements.size > 1 && !containsTransactionControl(statements.map { it.sql })

            if (manageTransaction) {
                db.beginTransaction()
            }
            try {
                for (stmt in statements) {
                    if (cancelSignal.isCanceled || !currentCoroutineContext().isActive) {
                        results.add(
                            QueryResult.Error(
                                message = "Query cancelled.",
                                statementSql = stmt.sql,
                                statementStartOffset = stmt.startOffset,
                                durationMs = 0L,
                            ),
                        )
                        break
                    }

                    val stmtStartNs = System.nanoTime()
                    val bound = SqlStatementSplitter.bindParameters(stmt.sql, parameters)
                    try {
                        val result = executeSingleStatement(db, bound.sql, bound.bindArgs, maxRows, cancelSignal, stmtStartNs)
                        results.add(result)
                    } catch (e: OperationCanceledException) {
                        val ms = (System.nanoTime() - stmtStartNs) / 1_000_000L
                        results.add(
                            QueryResult.Error(
                                message = "Query cancelled.",
                                statementSql = stmt.sql,
                                statementStartOffset = stmt.startOffset,
                                durationMs = ms,
                            ),
                        )
                        break
                    } catch (e: SQLiteException) {
                        val ms = (System.nanoTime() - stmtStartNs) / 1_000_000L
                        results.add(
                            QueryResult.Error(
                                message = e.message ?: "SQLite execution error",
                                statementSql = stmt.sql,
                                statementStartOffset = stmt.startOffset,
                                durationMs = ms,
                            ),
                        )
                        break
                    }
                }
                if (manageTransaction && !cancelSignal.isCanceled && currentCoroutineContext().isActive &&
                    results.none { it is QueryResult.Error }
                ) {
                    db.setTransactionSuccessful()
                }
            } finally {
                if (manageTransaction && db.inTransaction()) {
                    db.endTransaction()
                }
            }

            val totalMs = (System.nanoTime() - totalStartNs) / 1_000_000L
            QueryExecutionSummary(results = results, totalDurationMs = totalMs)
        }
    }

    private fun executeSingleStatement(
        db: SQLiteDatabase,
        sql: String,
        bindArgs: Array<String>,
        maxRows: Int,
        cancelSignal: CancellationSignal,
        startNs: Long,
    ): QueryResult {
        if (returnsRows(sql)) {
            db.rawQuery(sql, bindArgs, cancelSignal).use { cursor ->
                val columns = cursor.columnNames.toList()
                val rows = ArrayList<List<CellValue>>()
                var truncated = false
                while (cursor.moveToNext()) {
                    if (rows.size >= maxRows) {
                        truncated = true
                        break
                    }
                    val row = ArrayList<CellValue>(columns.size)
                    for (col in columns.indices) {
                        row.add(readCell(cursor, col))
                    }
                    rows.add(row)
                }
                val ms = (System.nanoTime() - startNs) / 1_000_000L
                return QueryResult.Rows(
                    columns = columns,
                    rows = rows,
                    truncated = truncated,
                    durationMs = ms,
                )
            }
        } else {
            val stmt = db.compileStatement(sql)
            try {
                for (idx in bindArgs.indices) {
                    stmt.bindString(idx + 1, bindArgs[idx])
                }
                val firstWord = firstKeywordUpper(sql)
                return if (firstWord == "INSERT") {
                    stmt.executeInsert()
                    val ms = (System.nanoTime() - startNs) / 1_000_000L
                    QueryResult.Update(1L, "Inserted row", ms)
                } else if (firstWord == "UPDATE" || firstWord == "DELETE") {
                    val count = stmt.executeUpdateDelete().toLong()
                    val ms = (System.nanoTime() - startNs) / 1_000_000L
                    QueryResult.Update(count, "$count row(s) affected", ms)
                } else {
                    stmt.execute()
                    val ms = (System.nanoTime() - startNs) / 1_000_000L
                    QueryResult.Update(0L, "Statement executed", ms)
                }
            } finally {
                stmt.close()
            }
        }
    }

    private fun readCell(cursor: Cursor, columnIndex: Int): CellValue = when (cursor.getType(columnIndex)) {
        Cursor.FIELD_TYPE_NULL -> CellValue.Null
        Cursor.FIELD_TYPE_INTEGER -> CellValue.Integer(cursor.getLong(columnIndex))
        Cursor.FIELD_TYPE_FLOAT -> CellValue.Real(cursor.getDouble(columnIndex))
        Cursor.FIELD_TYPE_STRING -> CellValue.Text(cursor.getString(columnIndex) ?: "")
        Cursor.FIELD_TYPE_BLOB -> CellValue.Blob(cursor.getBlob(columnIndex)?.size ?: 0)
        else -> CellValue.Null
    }

    private fun returnsRows(sql: String): Boolean {
        val kw = firstKeywordUpper(sql)
        return kw == "SELECT" || kw == "PRAGMA" || kw == "EXPLAIN" || kw == "WITH"
    }

    private fun containsTransactionControl(statements: List<String>): Boolean =
        statements.any {
            val kw = firstKeywordUpper(it)
            kw == "BEGIN" || kw == "COMMIT" || kw == "ROLLBACK" || kw == "SAVEPOINT"
        }

    private fun firstKeywordUpper(sql: String): String {
        var i = 0
        val len = sql.length
        while (i < len && sql[i].isWhitespace()) i++
        val start = i
        while (i < len && sql[i].isLetter()) i++
        return sql.substring(start, i).uppercase()
    }

    override suspend fun close() = withContext(ioDispatcher) {
        dbMutex.withLock {
            database?.close()
            database = null
            _activeConnection.value = null
        }
    }
}
