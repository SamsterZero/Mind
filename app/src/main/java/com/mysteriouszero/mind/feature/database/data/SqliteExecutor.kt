package com.mysteriouszero.mind.feature.database.data

import android.database.Cursor
import android.database.sqlite.SQLiteCursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.database.sqlite.SQLiteProgram
import android.os.CancellationSignal
import android.os.OperationCanceledException
import com.mysteriouszero.mind.feature.database.domain.CellValue
import com.mysteriouszero.mind.feature.database.domain.DatabaseCapabilities
import com.mysteriouszero.mind.feature.database.domain.DatabaseCategory
import com.mysteriouszero.mind.feature.database.domain.DatabaseConnectionInfo
import com.mysteriouszero.mind.feature.database.domain.DatabaseDriver
import com.mysteriouszero.mind.feature.database.domain.DatabaseEngine
import com.mysteriouszero.mind.feature.database.domain.DatabaseMetadataProvider
import com.mysteriouszero.mind.feature.database.domain.DatabaseObject
import com.mysteriouszero.mind.feature.database.domain.DatabaseObjectKind
import com.mysteriouszero.mind.feature.database.domain.QueryExecutionSummary
import com.mysteriouszero.mind.feature.database.domain.QueryResult
import com.mysteriouszero.mind.feature.database.domain.SqlExecutor
import com.mysteriouszero.mind.feature.database.domain.SqlParameterValue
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
 * supporting [CancellationSignal], explicit transaction wrapping/rollback, and typed
 * [SqlParameterValue] / [CellValue] handling.
 */
class SqliteExecutor(
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : SqlExecutor, DatabaseMetadataProvider {

    override val engine: DatabaseEngine = SqliteDriver.engine
    override val capabilities: DatabaseCapabilities = SqliteDriver.capabilities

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
        parameters: Map<String, SqlParameterValue>,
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
            val wasInTransactionBefore = db.inTransaction()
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
                    try {
                        val bound = SqlStatementSplitter.bindParameters(stmt.sql, parameters)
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
                    } catch (e: IllegalArgumentException) {
                        val ms = (System.nanoTime() - stmtStartNs) / 1_000_000L
                        results.add(
                            QueryResult.Error(
                                message = e.message ?: "Invalid query parameters",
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
                val abortedExplicitTx = !manageTransaction && !wasInTransactionBefore && db.inTransaction() &&
                    (cancelSignal.isCanceled || !currentCoroutineContext().isActive || results.any { it is QueryResult.Error })
                if ((manageTransaction && db.inTransaction()) || abortedExplicitTx) {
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
        bindArgs: List<SqlParameterValue>,
        maxRows: Int,
        cancelSignal: CancellationSignal,
        startNs: Long,
    ): QueryResult {
        if (returnsRows(sql)) {
            val cursor = if (bindArgs.isEmpty()) {
                db.rawQuery(sql, null, cancelSignal)
            } else {
                db.rawQueryWithFactory(
                    { _, masterQuery, editTable, query ->
                        if (query != null) {
                            bindProgramArgs(query, bindArgs)
                        }
                        SQLiteCursor(masterQuery, editTable, query)
                    },
                    sql,
                    null,
                    "",
                    cancelSignal,
                )
            }
            cursor.use {
                val columns = it.columnNames.toList()
                val rows = ArrayList<List<CellValue>>()
                var truncated = false
                while (it.moveToNext()) {
                    if (rows.size >= maxRows) {
                        truncated = true
                        break
                    }
                    val row = ArrayList<CellValue>(columns.size)
                    for (col in columns.indices) {
                        row.add(readCell(it, col))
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
                bindProgramArgs(stmt, bindArgs)
                val firstWord = SqlStatementSplitter.firstKeywordUpper(sql)
                return when (firstWord) {
                    "INSERT" -> {
                        val count = stmt.executeUpdateDelete().toLong()
                        val ms = (System.nanoTime() - startNs) / 1_000_000L
                        QueryResult.Update(count, "$count row(s) inserted", ms)
                    }
                    "UPDATE", "DELETE" -> {
                        val count = stmt.executeUpdateDelete().toLong()
                        val ms = (System.nanoTime() - startNs) / 1_000_000L
                        QueryResult.Update(count, "$count row(s) affected", ms)
                    }
                    else -> {
                        stmt.execute()
                        val ms = (System.nanoTime() - startNs) / 1_000_000L
                        QueryResult.Update(0L, "Statement executed", ms)
                    }
                }
            } finally {
                stmt.close()
            }
        }
    }

    private fun bindProgramArgs(program: SQLiteProgram, bindArgs: List<SqlParameterValue>) {
        for (idx in bindArgs.indices) {
            val bindIndex = idx + 1
            when (val arg = bindArgs[idx]) {
                SqlParameterValue.Null -> program.bindNull(bindIndex)
                is SqlParameterValue.Integer -> program.bindLong(bindIndex, arg.value)
                is SqlParameterValue.Real -> program.bindDouble(bindIndex, arg.value)
                is SqlParameterValue.Text -> program.bindString(bindIndex, arg.value)
                is SqlParameterValue.Blob -> program.bindBlob(bindIndex, arg.value)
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
        val kw = SqlStatementSplitter.firstKeywordUpper(sql)
        return kw == "SELECT" || kw == "PRAGMA" || kw == "EXPLAIN" || kw == "WITH"
    }

    private fun containsTransactionControl(statements: List<String>): Boolean =
        statements.any {
            val kw = SqlStatementSplitter.firstKeywordUpper(it)
            kw == "BEGIN" || kw == "COMMIT" || kw == "ROLLBACK" || kw == "SAVEPOINT"
        }

    override suspend fun listObjects(): List<DatabaseObject> = withContext(ioDispatcher) {
        dbMutex.withLock {
            val db = database ?: return@withLock emptyList()
            val objects = ArrayList<DatabaseObject>()
            db.rawQuery(
                "SELECT name, type FROM sqlite_master WHERE type IN ('table', 'view') AND name NOT LIKE 'sqlite_%' ORDER BY name",
                null,
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    val name = cursor.getString(0) ?: continue
                    val kind = when (cursor.getString(1)?.lowercase()) {
                        "view" -> DatabaseObjectKind.VIEW
                        else -> DatabaseObjectKind.TABLE
                    }
                    objects.add(DatabaseObject(name = name, kind = kind))
                }
            }
            objects
        }
    }

    override suspend fun close() = withContext(ioDispatcher) {
        dbMutex.withLock {
            database?.close()
            database = null
            _activeConnection.value = null
        }
    }
}

object SqliteDriver : DatabaseDriver {
    override val engine = DatabaseEngine(
        id = "sqlite",
        displayName = "SQLite",
        category = DatabaseCategory.RELATIONAL,
        defaultQueryLanguage = "sql-sqlite",
    )

    override val capabilities = DatabaseCapabilities(
        queryLanguages = setOf("sql-sqlite"),
        supportsTransactions = true,
        supportsParameters = true,
        supportsCancellation = true,
        supportsSchemaInspection = true,
    )

    override fun createExecutor(): SqlExecutor = SqliteExecutor()
}
