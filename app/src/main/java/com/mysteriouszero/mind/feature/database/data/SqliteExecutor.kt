package com.mysteriouszero.mind.feature.database.data

import android.database.Cursor
import android.database.sqlite.SQLiteCursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.database.sqlite.SQLiteProgram
import android.os.CancellationSignal
import android.os.OperationCanceledException
import com.mysteriouszero.mind.feature.database.domain.CellValue
import com.mysteriouszero.mind.feature.database.domain.DataRecord
import com.mysteriouszero.mind.feature.database.domain.DatabaseCapabilities
import com.mysteriouszero.mind.feature.database.domain.DatabaseCategory
import com.mysteriouszero.mind.feature.database.domain.DatabaseConnectionInfo
import com.mysteriouszero.mind.feature.database.domain.DatabaseDataProvider
import com.mysteriouszero.mind.feature.database.domain.DatabaseDriver
import com.mysteriouszero.mind.feature.database.domain.DatabaseEngine
import com.mysteriouszero.mind.feature.database.domain.DatabaseMetadataProvider
import com.mysteriouszero.mind.feature.database.domain.DatabaseObject
import com.mysteriouszero.mind.feature.database.domain.DatabaseObjectDetails
import com.mysteriouszero.mind.feature.database.domain.DatabaseObjectField
import com.mysteriouszero.mind.feature.database.domain.DatabaseObjectKind
import com.mysteriouszero.mind.feature.database.domain.ObjectDataPage
import com.mysteriouszero.mind.feature.database.domain.QueryExecutionSummary
import com.mysteriouszero.mind.feature.database.domain.QueryResult
import com.mysteriouszero.mind.feature.database.domain.RecordKey
import com.mysteriouszero.mind.feature.database.domain.SqlExecutor
import com.mysteriouszero.mind.feature.database.domain.SqlParameterValue
import com.mysteriouszero.mind.feature.database.domain.SqlStatementSplitter
import com.mysteriouszero.mind.feature.database.domain.StatementExecutionKind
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
) : SqlExecutor, DatabaseMetadataProvider, DatabaseDataProvider {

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
            val manageTransaction = statements.size > 1 &&
                statements.none {
                    SqlStatementSplitter.isTransactionControl(it.sql) ||
                        SqlStatementSplitter.requiresAutocommit(it.sql)
                }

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
        val kind = SqlStatementSplitter.classifyExecution(sql)
        if (kind == StatementExecutionKind.QUERY_WITH_ROWS) {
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
                return when (kind) {
                    StatementExecutionKind.DML_INSERT -> {
                        val count = stmt.executeUpdateDelete().toLong()
                        val ms = (System.nanoTime() - startNs) / 1_000_000L
                        QueryResult.Update(count, "$count row(s) inserted", ms)
                    }
                    StatementExecutionKind.DML_UPDATE_OR_DELETE -> {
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

    override suspend fun listObjects(): List<DatabaseObject> = withContext(ioDispatcher) {
        dbMutex.withLock {
            val db = database ?: return@withLock emptyList()
            val objects = ArrayList<DatabaseObject>()
            db.rawQuery(
                "SELECT name, type FROM sqlite_master WHERE type IN ('table', 'view', 'index') AND name NOT LIKE 'sqlite_%' ORDER BY type, name",
                null,
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    val name = cursor.getString(0) ?: continue
                    val kind = when (cursor.getString(1)?.lowercase()) {
                        "view" -> DatabaseObjectKind.VIEW
                        "index" -> DatabaseObjectKind.INDEX
                        else -> DatabaseObjectKind.TABLE
                    }
                    objects.add(DatabaseObject(name = name, kind = kind))
                }
            }
            objects
        }
    }

    override suspend fun describeObject(obj: DatabaseObject): DatabaseObjectDetails? = withContext(ioDispatcher) {
        dbMutex.withLock {
            val db = database ?: return@withLock null
            val quoted = quoteIdentifier(obj.name)
            val fields = ArrayList<DatabaseObjectField>()

            if (obj.kind == DatabaseObjectKind.INDEX) {
                db.rawQuery("PRAGMA index_info($quoted)", null).use { cursor ->
                    while (cursor.moveToNext()) {
                        val colName = cursor.getString(2) ?: continue
                        fields.add(DatabaseObjectField(name = colName, type = "INDEX_COL"))
                    }
                }
            } else {
                fields.addAll(readTableFields(db, obj.name))
            }

            var definitionSql: String? = null
            db.rawQuery(
                "SELECT sql FROM sqlite_master WHERE name = ?",
                arrayOf(obj.name),
            ).use { cursor ->
                if (cursor.moveToFirst()) {
                    definitionSql = cursor.getString(0)
                }
            }

            val rowCount = if (obj.kind == DatabaseObjectKind.TABLE || obj.kind == DatabaseObjectKind.VIEW) {
                try {
                    db.rawQuery("SELECT COUNT(*) FROM $quoted", null).use { cursor ->
                        if (cursor.moveToFirst()) cursor.getLong(0) else null
                    }
                } catch (_: SQLiteException) {
                    null
                }
            } else {
                null
            }

            DatabaseObjectDetails(
                obj = obj,
                fields = fields,
                rowCountEstimate = rowCount,
                definitionSql = definitionSql,
            )
        }
    }

    override suspend fun browseObject(
        obj: DatabaseObject,
        page: Int,
        pageSize: Int,
    ): ObjectDataPage = withContext(ioDispatcher) {
        dbMutex.withLock {
            val db = database ?: return@withLock ObjectDataPage(
                obj = obj,
                columns = emptyList(),
                rows = emptyList(),
                page = page,
                pageSize = pageSize,
                hasMore = false,
                isEditable = false,
            )

            val safePage = page.coerceAtLeast(0)
            val safeSize = pageSize.coerceIn(1, 200)
            val offset = safePage * safeSize
            val quoted = quoteIdentifier(obj.name)
            val tableFields = readTableFields(db, obj.name)

            val canTryRowId = obj.kind == DatabaseObjectKind.TABLE
            var usingRowId = false
            val cursor = if (canTryRowId) {
                try {
                    val c = db.rawQuery(
                        "SELECT rowid AS _mind_rowid_, * FROM $quoted LIMIT ? OFFSET ?",
                        arrayOf((safeSize + 1).toString(), offset.toString()),
                    )
                    usingRowId = true
                    c
                } catch (_: SQLiteException) {
                    db.rawQuery(
                        "SELECT * FROM $quoted LIMIT ? OFFSET ?",
                        arrayOf((safeSize + 1).toString(), offset.toString()),
                    )
                }
            } else {
                db.rawQuery(
                    "SELECT * FROM $quoted LIMIT ? OFFSET ?",
                    arrayOf((safeSize + 1).toString(), offset.toString()),
                )
            }

            cursor.use {
                val startCol = if (usingRowId) 1 else 0
                val colNames = it.columnNames.drop(startCol)
                val fieldsByName = tableFields.associateBy { f -> f.name }
                val resolvedFields = colNames.map { name ->
                    fieldsByName[name] ?: DatabaseObjectField(name = name, type = "")
                }

                val rows = ArrayList<DataRecord>()
                var hasMore = false
                while (it.moveToNext()) {
                    if (rows.size >= safeSize) {
                        hasMore = true
                        break
                    }
                    val key = if (usingRowId && it.getType(0) == Cursor.FIELD_TYPE_INTEGER) {
                        RecordKey.RowId(it.getLong(0))
                    } else {
                        null
                    }
                    val values = ArrayList<CellValue>(colNames.size)
                    for (colIdx in startCol until it.columnCount) {
                        values.add(readCell(it, colIdx))
                    }
                    rows.add(DataRecord(key = key, values = values))
                }

                ObjectDataPage(
                    obj = obj,
                    columns = resolvedFields,
                    rows = rows,
                    page = safePage,
                    pageSize = safeSize,
                    hasMore = hasMore,
                    isEditable = usingRowId && obj.kind == DatabaseObjectKind.TABLE,
                )
            }
        }
    }

    override suspend fun insertRecord(
        obj: DatabaseObject,
        values: Map<String, SqlParameterValue>,
    ): Result<Unit> = withContext(ioDispatcher) {
        dbMutex.withLock {
            val db = database ?: return@withLock Result.failure(IllegalStateException("No database connection is open."))
            if (obj.kind != DatabaseObjectKind.TABLE) {
                return@withLock Result.failure(IllegalArgumentException("Only tables support row insertion."))
            }
            try {
                val quotedTable = quoteIdentifier(obj.name)
                if (values.isEmpty()) {
                    db.execSQL("INSERT INTO $quotedTable DEFAULT VALUES")
                } else {
                    val entries = values.entries.toList()
                    val cols = entries.joinToString(", ") { quoteIdentifier(it.key) }
                    val placeholders = entries.joinToString(", ") { "?" }
                    val stmt = db.compileStatement("INSERT INTO $quotedTable ($cols) VALUES ($placeholders)")
                    try {
                        bindProgramArgs(stmt, entries.map { it.value })
                        stmt.executeInsert()
                    } finally {
                        stmt.close()
                    }
                }
                Result.success(Unit)
            } catch (e: SQLiteException) {
                Result.failure(e)
            }
        }
    }

    override suspend fun updateRecord(
        obj: DatabaseObject,
        key: RecordKey,
        updates: Map<String, SqlParameterValue>,
    ): Result<Unit> = withContext(ioDispatcher) {
        dbMutex.withLock {
            val db = database ?: return@withLock Result.failure(IllegalStateException("No database connection is open."))
            if (updates.isEmpty()) return@withLock Result.success(Unit)
            val rowId = (key as? RecordKey.RowId)?.value
                ?: return@withLock Result.failure(IllegalArgumentException("RowId key is required for SQLite updates."))
            try {
                val quotedTable = quoteIdentifier(obj.name)
                val entries = updates.entries.toList()
                val setClause = entries.joinToString(", ") { "${quoteIdentifier(it.key)} = ?" }
                val stmt = db.compileStatement("UPDATE $quotedTable SET $setClause WHERE rowid = ?")
                try {
                    bindProgramArgs(stmt, entries.map { it.value } + SqlParameterValue.Integer(rowId))
                    stmt.executeUpdateDelete()
                } finally {
                    stmt.close()
                }
                Result.success(Unit)
            } catch (e: SQLiteException) {
                Result.failure(e)
            }
        }
    }

    override suspend fun deleteRecord(
        obj: DatabaseObject,
        key: RecordKey,
    ): Result<Unit> = withContext(ioDispatcher) {
        dbMutex.withLock {
            val db = database ?: return@withLock Result.failure(IllegalStateException("No database connection is open."))
            val rowId = (key as? RecordKey.RowId)?.value
                ?: return@withLock Result.failure(IllegalArgumentException("RowId key is required for SQLite deletion."))
            try {
                val quotedTable = quoteIdentifier(obj.name)
                val stmt = db.compileStatement("DELETE FROM $quotedTable WHERE rowid = ?")
                try {
                    stmt.bindLong(1, rowId)
                    stmt.executeUpdateDelete()
                } finally {
                    stmt.close()
                }
                Result.success(Unit)
            } catch (e: SQLiteException) {
                Result.failure(e)
            }
        }
    }

    private fun readTableFields(db: SQLiteDatabase, tableName: String): List<DatabaseObjectField> {
        val fields = ArrayList<DatabaseObjectField>()
        val quoted = quoteIdentifier(tableName)
        db.rawQuery("PRAGMA table_info($quoted)", null).use { cursor ->
            while (cursor.moveToNext()) {
                val name = cursor.getString(1) ?: continue
                val type = cursor.getString(2).orEmpty()
                val notNull = cursor.getInt(3) != 0
                val defaultValue = if (cursor.isNull(4)) null else cursor.getString(4)
                val isPk = cursor.getInt(5) > 0
                fields.add(
                    DatabaseObjectField(
                        name = name,
                        type = type,
                        nullable = !notNull,
                        isPrimaryKey = isPk,
                        defaultValue = defaultValue,
                    ),
                )
            }
        }
        return fields
    }

    private fun quoteIdentifier(name: String): String =
        "\"${name.replace("\"", "\"\"")}\""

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
        supportsDataBrowsing = true,
        supportsDataMutation = true,
    )

    override fun createExecutor(): SqlExecutor = SqliteExecutor()
}
