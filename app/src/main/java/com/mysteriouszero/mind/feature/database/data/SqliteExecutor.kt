package com.mysteriouszero.mind.feature.database.data

import android.database.Cursor
import android.database.sqlite.SQLiteCursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.database.sqlite.SQLiteProgram
import android.os.CancellationSignal
import android.os.OperationCanceledException
import com.mysteriouszero.mind.feature.database.domain.AttachedDatabaseInfo
import com.mysteriouszero.mind.feature.database.domain.CellValue
import com.mysteriouszero.mind.feature.database.domain.CreateIndexRequest
import com.mysteriouszero.mind.feature.database.domain.CreateIndexSqlBuilder
import com.mysteriouszero.mind.feature.database.domain.DataImportResult
import com.mysteriouszero.mind.feature.database.domain.DataRecord
import com.mysteriouszero.mind.feature.database.domain.DataValue
import com.mysteriouszero.mind.feature.database.domain.DatabaseCapabilities
import com.mysteriouszero.mind.feature.database.domain.DatabaseCategory
import com.mysteriouszero.mind.feature.database.domain.DatabaseConnectionInfo
import com.mysteriouszero.mind.feature.database.domain.DatabaseDataProvider
import com.mysteriouszero.mind.feature.database.domain.DatabaseDiagramProvider
import com.mysteriouszero.mind.feature.database.domain.DatabaseDriver
import com.mysteriouszero.mind.feature.database.domain.DatabaseEngine
import com.mysteriouszero.mind.feature.database.domain.DatabaseIndexInfo
import com.mysteriouszero.mind.feature.database.domain.DatabaseIndexManager
import com.mysteriouszero.mind.feature.database.domain.DatabaseIndexProvider
import com.mysteriouszero.mind.feature.database.domain.DatabaseMaintenanceProvider
import com.mysteriouszero.mind.feature.database.domain.DatabaseMetadataProvider
import com.mysteriouszero.mind.feature.database.domain.DatabaseObject
import com.mysteriouszero.mind.feature.database.domain.DatabaseObjectDetails
import com.mysteriouszero.mind.feature.database.domain.DatabaseObjectField
import com.mysteriouszero.mind.feature.database.domain.DatabaseObjectKind
import com.mysteriouszero.mind.feature.database.domain.DatabaseProperties
import com.mysteriouszero.mind.feature.database.domain.ForeignKeyViolation
import com.mysteriouszero.mind.feature.database.domain.ImportAtomicityPolicy
import com.mysteriouszero.mind.feature.database.domain.IntegrityCheckResult
import com.mysteriouszero.mind.feature.database.domain.ObjectDataPage
import com.mysteriouszero.mind.feature.database.domain.QueryExecutionSummary
import com.mysteriouszero.mind.feature.database.domain.QueryResult
import com.mysteriouszero.mind.feature.database.domain.RecordKey
import com.mysteriouszero.mind.feature.database.domain.RelationshipCardinality
import com.mysteriouszero.mind.feature.database.domain.SchemaDiagram
import com.mysteriouszero.mind.feature.database.domain.SchemaRelationship
import com.mysteriouszero.mind.feature.database.domain.SchemaTableNode
import com.mysteriouszero.mind.feature.database.domain.SqlExecutor
import com.mysteriouszero.mind.feature.database.domain.SqlParameterValue
import com.mysteriouszero.mind.feature.database.domain.SqlStatementSplitter
import com.mysteriouszero.mind.feature.database.domain.cleanDatabaseDisplayName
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
) : SqlExecutor,
    DatabaseMetadataProvider,
    DatabaseDataProvider,
    DatabaseIndexProvider,
    DatabaseIndexManager,
    DatabaseDiagramProvider,
    DatabaseMaintenanceProvider {

    override val engine: DatabaseEngine = SqliteDriver.engine
    override val capabilities: DatabaseCapabilities = SqliteDriver.capabilities

    private val dbMutex = Mutex()
    private var database: SQLiteDatabase? = null

    // Advance while holding dbMutex, including when the caller gets cancelled after a write.
    @Volatile
    internal var mutationRevision: Long = 0
        private set
    private var pendingScriptWrite = false

    private val _activeConnection = MutableStateFlow<DatabaseConnectionInfo?>(null)
    override val activeConnection: StateFlow<DatabaseConnectionInfo?> = _activeConnection.asStateFlow()

    suspend fun closeDatabase() {
        closeDatabaseAtRevision(null)
    }

    internal suspend fun closeDatabaseAtRevision(expectedRevision: Long?): Boolean = withContext(ioDispatcher) {
        dbMutex.withLock {
            if (expectedRevision != null && mutationRevision != expectedRevision) return@withLock false
            database?.close()
            database = null
            _activeConnection.value = null
            pendingScriptWrite = false
            true
        }
    }

    override suspend fun openOrCreateDatabase(file: File): DatabaseConnectionInfo =
        openOrCreateDatabase(file, displayNameOverride = null)

    override suspend fun openOrCreateDatabase(
        file: File,
        displayNameOverride: String?,
    ): DatabaseConnectionInfo = withContext(ioDispatcher) {
        dbMutex.withLock {
            database?.close()
            pendingScriptWrite = false
            file.parentFile?.mkdirs()
            val db = SQLiteDatabase.openOrCreateDatabase(file, null)
            db.enableWriteAheadLogging()
            db.setForeignKeyConstraintsEnabled(true)
            database = db
            val info = DatabaseConnectionInfo(
                id = file.absolutePath,
                displayName = cleanDatabaseDisplayName(displayNameOverride?.takeIf { it.isNotBlank() } ?: file.name),
                path = file.absolutePath,
                isInMemory = false,
            )
            _activeConnection.value = info
            info
        }
    }

    suspend fun checkpointAndReadBytes(): Result<ByteArray> =
        checkpointAndReadSnapshot().map { it.bytes }

    internal data class DocumentSnapshot(val bytes: ByteArray, val revision: Long)

    internal suspend fun checkpointAndReadSnapshot(): Result<DocumentSnapshot> = withContext(ioDispatcher) {
        dbMutex.withLock {
            val db = database ?: return@withLock Result.failure(IllegalStateException("No database connection is open."))
            val path = db.path
            if (path.isNullOrBlank() || path == ":memory:") {
                return@withLock Result.failure(IllegalStateException("In-memory databases cannot be exported as files."))
            }
            runCatching {
                db.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { cursor ->
                    if (cursor.moveToFirst() && cursor.columnCount >= 3) {
                        val busy = cursor.getInt(0)
                        val logFrames = cursor.getInt(1)
                        val checkpointedFrames = cursor.getInt(2)
                        if (busy != 0) {
                            error("Database checkpoint was blocked (busy=$busy); backup aborted.")
                        }
                        if (logFrames > 0 && checkpointedFrames < logFrames) {
                            error("Incomplete WAL checkpoint ($checkpointedFrames/$logFrames frames); backup aborted.")
                        }
                    }
                }
                DocumentSnapshot(File(path).readBytes(), mutationRevision)
            }
        }
    }

    suspend fun restoreFromBytes(
        bytes: ByteArray,
        displayNameOverride: String? = null,
    ): Result<DatabaseConnectionInfo> = withContext(ioDispatcher) {
        dbMutex.withLock {
            val currentDb = database
                ?: return@withLock Result.failure(IllegalStateException("No database connection is open."))
            val currentPath = currentDb.path
            if (currentPath.isNullOrBlank() || currentPath == ":memory:") {
                return@withLock Result.failure(
                    IllegalStateException("Cannot restore over an in-memory database."),
                )
            }
            val sqliteMagic = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)
            if (bytes.size < sqliteMagic.size || !bytes.copyOfRange(0, sqliteMagic.size).contentEquals(sqliteMagic)) {
                return@withLock Result.failure(
                    IllegalArgumentException("Selected file is not a valid SQLite 3 database."),
                )
            }

            val targetFile = File(currentPath)
            val parentDir = targetFile.parentFile ?: return@withLock Result.failure(
                IllegalStateException("Invalid database directory."),
            )
            val stagedFile = File(parentDir, "${targetFile.name}.restore.tmp")
            val backupFile = File(parentDir, "${targetFile.name}.restore.bak")

            runCatching {
                stagedFile.writeBytes(bytes)
                // Validate the staged SQLite file before touching the live database
                SQLiteDatabase.openDatabase(
                    stagedFile.absolutePath,
                    null,
                    SQLiteDatabase.OPEN_READONLY,
                ).use { probe ->
                    probe.rawQuery("SELECT count(*) FROM sqlite_master", null).use { it.moveToFirst() }
                }

                var backupCreated = false
                var restoredSuccessfully = false
                try {
                    currentDb.close()
                    database = null

                    if (backupFile.exists()) backupFile.delete()
                    if (targetFile.exists()) {
                        targetFile.copyTo(backupFile, overwrite = true)
                        backupCreated = true
                    }
                    File("${targetFile.absolutePath}-wal").delete()
                    File("${targetFile.absolutePath}-shm").delete()
                    File("${targetFile.absolutePath}-journal").delete()

                    stagedFile.copyTo(targetFile, overwrite = true)
                    stagedFile.delete()
                    val reopened = SQLiteDatabase.openOrCreateDatabase(targetFile, null)
                    reopened.enableWriteAheadLogging()
                    reopened.setForeignKeyConstraintsEnabled(true)
                    database = reopened
                    pendingScriptWrite = false
                    mutationRevision++
                    restoredSuccessfully = true
                    backupFile.delete()
                    val info = DatabaseConnectionInfo(
                        id = targetFile.absolutePath,
                        displayName = cleanDatabaseDisplayName(
                            displayNameOverride?.takeIf { it.isNotBlank() }
                                ?: _activeConnection.value?.displayName
                                ?: targetFile.name,
                        ),
                        path = targetFile.absolutePath,
                        isInMemory = false,
                    )
                    _activeConnection.value = info
                    info
                } finally {
                    if (!restoredSuccessfully && database == null) {
                        if (backupCreated && backupFile.exists()) {
                            backupFile.copyTo(targetFile, overwrite = true)
                            backupFile.delete()
                        }
                        File("${targetFile.absolutePath}-wal").delete()
                        File("${targetFile.absolutePath}-shm").delete()
                        val recovered = SQLiteDatabase.openOrCreateDatabase(targetFile, null)
                        recovered.enableWriteAheadLogging()
                        recovered.setForeignKeyConstraintsEnabled(true)
                        database = recovered
                    }
                }
            }.onFailure {
                stagedFile.delete()
            }
        }
    }

    override suspend fun openInMemory(name: String): DatabaseConnectionInfo = withContext(ioDispatcher) {
        dbMutex.withLock {
            database?.close()
            pendingScriptWrite = false
            val db = SQLiteDatabase.create(null)
            db.setForeignKeyConstraintsEnabled(true)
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

            var scriptMayHaveWritten = false
            var managedTransactionSucceeded = false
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
                        // A failing statement can still write (for example, UPDATE OR FAIL).
                        val mayWrite = SqlStatementSplitter.mayWriteSqliteFile(stmt.sql)
                        if (mayWrite) {
                            if (manageTransaction) {
                                scriptMayHaveWritten = true
                            } else if (db.inTransaction()) {
                                pendingScriptWrite = true
                            } else {
                                mutationRevision++
                            }
                        }
                        val result = executeSingleStatement(db, bound.sql, bound.bindArgs, maxRows, cancelSignal, stmtStartNs)
                        results.add(result)
                        if (!manageTransaction && pendingScriptWrite && !db.inTransaction()) {
                            if (SqlStatementSplitter.firstKeywordUpper(stmt.sql) != "ROLLBACK") mutationRevision++
                            pendingScriptWrite = false
                        }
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
                    managedTransactionSucceeded = true
                }
            } finally {
                val abortedExplicitTx = !manageTransaction && !wasInTransactionBefore && db.inTransaction() &&
                    (cancelSignal.isCanceled || !currentCoroutineContext().isActive || results.any { it is QueryResult.Error })
                if ((manageTransaction && db.inTransaction()) || abortedExplicitTx) {
                    db.endTransaction()
                }
                if (abortedExplicitTx || (!manageTransaction && !db.inTransaction())) pendingScriptWrite = false
                if (managedTransactionSucceeded && scriptMayHaveWritten) mutationRevision++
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
        Cursor.FIELD_TYPE_BLOB -> {
            val bytes = cursor.getBlob(columnIndex)
            CellValue.Blob(sizeBytes = bytes?.size ?: 0, bytes = bytes)
        }
        else -> CellValue.Null
    }

    override suspend fun listObjects(): List<DatabaseObject> = withContext(ioDispatcher) {
        dbMutex.withLock {
            val db = database ?: return@withLock emptyList()
            val objects = ArrayList<DatabaseObject>()
            db.rawQuery(
                "SELECT name, type FROM sqlite_master WHERE type IN ('table', 'view', 'index', 'trigger') AND name NOT LIKE 'sqlite_%' ORDER BY type, name",
                null,
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    val name = cursor.getString(0) ?: continue
                    val kind = when (cursor.getString(1)?.lowercase()) {
                        "view" -> DatabaseObjectKind.VIEW
                        "index" -> DatabaseObjectKind.INDEX
                        "trigger" -> DatabaseObjectKind.TRIGGER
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

            when (obj.kind) {
                DatabaseObjectKind.INDEX -> {
                    db.rawQuery("PRAGMA index_xinfo($quoted)", null).use { cursor ->
                        while (cursor.moveToNext()) {
                            val isKey = cursor.getInt(5) != 0
                            if (!isKey) continue
                            val cid = cursor.getInt(1)
                            val colName = cursor.getString(2) ?: if (cid == -2) "<expr>" else continue
                            fields.add(DatabaseObjectField(name = colName, type = "INDEX_COL"))
                        }
                    }
                }
                DatabaseObjectKind.TRIGGER -> {
                    db.rawQuery(
                        "SELECT tbl_name FROM sqlite_master WHERE type = 'trigger' AND name = ?",
                        arrayOf(obj.name),
                    ).use { cursor ->
                        if (cursor.moveToFirst()) {
                            val tblName = cursor.getString(0)
                            if (!tblName.isNullOrBlank()) {
                                fields.add(DatabaseObjectField(name = tblName, type = "TARGET_TABLE"))
                            }
                        }
                    }
                }
                else -> fields.addAll(readTableFields(db, obj.name))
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
            val pkFields = tableFields.filter { it.isPrimaryKey }
            val unshadowedAlias = if (obj.kind == DatabaseObjectKind.TABLE) {
                SqliteRowIdentity.selectUnshadowedRowIdAlias(tableFields)
            } else {
                null
            }

            var usingRowId = false
            val cursor = if (unshadowedAlias != null) {
                try {
                    val c = db.rawQuery(
                        "SELECT $unshadowedAlias AS _mind_rowid_, * FROM $quoted LIMIT ? OFFSET ?",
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
                val pkColIndices = pkFields.mapNotNull { pk ->
                    val idx = colNames.indexOf(pk.name)
                    if (idx >= 0) pk.name to idx else null
                }
                val canUsePkKey = pkFields.isNotEmpty() && pkColIndices.size == pkFields.size

                val rows = ArrayList<DataRecord>()
                var hasMore = false
                while (it.moveToNext()) {
                    if (rows.size >= safeSize) {
                        hasMore = true
                        break
                    }
                    val values = ArrayList<CellValue>(colNames.size)
                    for (colIdx in startCol until it.columnCount) {
                        values.add(readCell(it, colIdx))
                    }
                    val key: RecordKey? = when {
                        usingRowId && it.getType(0) == Cursor.FIELD_TYPE_INTEGER ->
                            RecordKey.RowId(it.getLong(0))
                        canUsePkKey -> {
                            val pkMap = LinkedHashMap<String, CellValue>(pkColIndices.size)
                            for ((pkName, colIdx) in pkColIndices) {
                                pkMap[pkName] = values[colIdx]
                            }
                            RecordKey.PrimaryKey(pkMap)
                        }
                        else -> null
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
                    isEditable = obj.kind == DatabaseObjectKind.TABLE && (usingRowId || canUsePkKey),
                )
            }
        }
    }

    override suspend fun insertRecord(
        obj: DatabaseObject,
        values: Map<String, DataValue>,
    ): Result<Unit> = withContext(ioDispatcher) {
        dbMutex.withLock {
            val db = database ?: return@withLock Result.failure(IllegalStateException("No database connection is open."))
            if (obj.kind != DatabaseObjectKind.TABLE) {
                return@withLock Result.failure(IllegalArgumentException("Only tables support row insertion."))
            }
            try {
                val quotedTable = quoteIdentifier(obj.name)
                insertSingleRowLocked(db, quotedTable, values)
                mutationRevision++
                Result.success(Unit)
            } catch (e: IllegalArgumentException) {
                Result.failure(e)
            } catch (e: SQLiteException) {
                Result.failure(e)
            }
        }
    }

    override suspend fun insertRecords(
        obj: DatabaseObject,
        rows: List<Map<String, DataValue>>,
        atomicity: ImportAtomicityPolicy,
    ): DataImportResult = withContext(ioDispatcher) {
        dbMutex.withLock {
            val db = database ?: return@withLock DataImportResult(
                insertedCount = 0,
                failedCount = rows.size,
                rolledBack = false,
                errors = listOf("No database connection is open."),
            )
            if (obj.kind != DatabaseObjectKind.TABLE) {
                return@withLock DataImportResult(
                    insertedCount = 0,
                    failedCount = rows.size,
                    rolledBack = false,
                    errors = listOf("Only tables support row insertion."),
                )
            }
            val quotedTable = quoteIdentifier(obj.name)
            when (atomicity) {
                ImportAtomicityPolicy.ATOMIC -> {
                    db.beginTransaction()
                    var committed = false
                    try {
                        rows.forEachIndexed { index, row ->
                            try {
                                insertSingleRowLocked(db, quotedTable, row)
                            } catch (e: IllegalArgumentException) {
                                return@withLock DataImportResult(
                                    insertedCount = 0,
                                    failedCount = rows.size,
                                    rolledBack = true,
                                    errors = listOf("Row ${index + 1}: ${e.message ?: "Insert failed"}"),
                                )
                            } catch (e: SQLiteException) {
                                return@withLock DataImportResult(
                                    insertedCount = 0,
                                    failedCount = rows.size,
                                    rolledBack = true,
                                    errors = listOf("Row ${index + 1}: ${e.message ?: "Insert failed"}"),
                                )
                            }
                        }
                        db.setTransactionSuccessful()
                        committed = true
                        DataImportResult(
                            insertedCount = rows.size,
                            failedCount = 0,
                            rolledBack = false,
                        )
                    } finally {
                        db.endTransaction()
                        if (committed && rows.isNotEmpty()) mutationRevision++
                    }
                }
                ImportAtomicityPolicy.PARTIAL_BEST_EFFORT -> {
                    var inserted = 0
                    var failed = 0
                    val errors = ArrayList<String>()
                    rows.forEachIndexed { index, row ->
                        try {
                            insertSingleRowLocked(db, quotedTable, row)
                            mutationRevision++
                            inserted++
                        } catch (e: IllegalArgumentException) {
                            failed++
                            if (errors.size < 5) {
                                errors.add("Row ${index + 1}: ${e.message ?: "Insert failed"}")
                            }
                        } catch (e: SQLiteException) {
                            failed++
                            if (errors.size < 5) {
                                errors.add("Row ${index + 1}: ${e.message ?: "Insert failed"}")
                            }
                        }
                    }
                    DataImportResult(
                        insertedCount = inserted,
                        failedCount = failed,
                        rolledBack = false,
                        errors = errors,
                    )
                }
            }
        }
    }

    private fun insertSingleRowLocked(
        db: SQLiteDatabase,
        quotedTable: String,
        values: Map<String, DataValue>,
    ) {
        val presentEntries = values.entries.filter { it.value !is DataValue.Missing }
        if (presentEntries.isEmpty()) {
            db.execSQL("INSERT INTO $quotedTable DEFAULT VALUES")
        } else {
            val cols = presentEntries.joinToString(", ") { quoteIdentifier(it.key) }
            val placeholders = presentEntries.joinToString(", ") { "?" }
            val bindArgs = presentEntries.map { SqliteRowIdentity.toSqlParameterValue(it.value) }
            val stmt = db.compileStatement("INSERT INTO $quotedTable ($cols) VALUES ($placeholders)")
            try {
                bindProgramArgs(stmt, bindArgs)
                stmt.executeInsert()
            } finally {
                stmt.close()
            }
        }
    }

    override suspend fun updateRecord(
        obj: DatabaseObject,
        key: RecordKey,
        updates: Map<String, DataValue>,
    ): Result<Unit> = withContext(ioDispatcher) {
        dbMutex.withLock {
            val db = database ?: return@withLock Result.failure(IllegalStateException("No database connection is open."))
            val presentEntries = updates.entries.filter { it.value !is DataValue.Missing }
            if (presentEntries.isEmpty()) return@withLock Result.success(Unit)
            try {
                val (whereClause, whereArgs) = resolveWhereClause(db, obj, key)
                val quotedTable = quoteIdentifier(obj.name)
                val setClause = presentEntries.joinToString(", ") { "${quoteIdentifier(it.key)} = ?" }
                val updateArgs = presentEntries.map { SqliteRowIdentity.toSqlParameterValue(it.value) }
                val stmt = db.compileStatement("UPDATE $quotedTable SET $setClause WHERE $whereClause")
                try {
                    bindProgramArgs(stmt, updateArgs + whereArgs)
                    if (stmt.executeUpdateDelete() != 0) mutationRevision++
                } finally {
                    stmt.close()
                }
                Result.success(Unit)
            } catch (e: IllegalArgumentException) {
                Result.failure(e)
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
            try {
                val (whereClause, whereArgs) = resolveWhereClause(db, obj, key)
                val quotedTable = quoteIdentifier(obj.name)
                val stmt = db.compileStatement("DELETE FROM $quotedTable WHERE $whereClause")
                try {
                    bindProgramArgs(stmt, whereArgs)
                    if (stmt.executeUpdateDelete() != 0) mutationRevision++
                } finally {
                    stmt.close()
                }
                Result.success(Unit)
            } catch (e: IllegalArgumentException) {
                Result.failure(e)
            } catch (e: SQLiteException) {
                Result.failure(e)
            }
        }
    }

    override suspend fun listIndexes(tableName: String?): List<DatabaseIndexInfo> = withContext(ioDispatcher) {
        dbMutex.withLock {
            val db = database ?: return@withLock emptyList()
            readIndexesLocked(db, tableName)
        }
    }

    override suspend fun createIndex(request: CreateIndexRequest): Result<Unit> = withContext(ioDispatcher) {
        dbMutex.withLock {
            val db = database ?: return@withLock Result.failure(IllegalStateException("No database connection is open."))
            val idxName = request.indexName.trim()
            val tblName = request.tableName.trim()
            val cols = request.columns.map { it.trim() }.filter { it.isNotEmpty() }
            if (idxName.isEmpty()) {
                return@withLock Result.failure(IllegalArgumentException("Index name must not be blank."))
            }
            if (tblName.isEmpty()) {
                return@withLock Result.failure(IllegalArgumentException("Target table must not be blank."))
            }
            if (cols.isEmpty()) {
                return@withLock Result.failure(IllegalArgumentException("Select at least one column to index."))
            }
            try {
                val sql = CreateIndexSqlBuilder.buildSql(
                    request = request,
                    quoteIdentifier = ::quoteIdentifier,
                )
                db.execSQL(sql)
                mutationRevision++
                Result.success(Unit)
            } catch (e: SQLiteException) {
                Result.failure(e)
            }
        }
    }

    override suspend fun dropIndex(indexName: String, ifExists: Boolean): Result<Unit> = withContext(ioDispatcher) {
        dbMutex.withLock {
            val db = database ?: return@withLock Result.failure(IllegalStateException("No database connection is open."))
            val cleanName = indexName.trim()
            if (cleanName.isEmpty()) {
                return@withLock Result.failure(IllegalArgumentException("Index name must not be blank."))
            }
            try {
                val sql = buildString {
                    append("DROP INDEX ")
                    if (ifExists) append("IF EXISTS ")
                    append(quoteIdentifier(cleanName))
                }
                db.execSQL(sql)
                mutationRevision++
                Result.success(Unit)
            } catch (e: SQLiteException) {
                Result.failure(e)
            }
        }
    }

    override suspend fun loadSchemaDiagram(): SchemaDiagram = withContext(ioDispatcher) {
        dbMutex.withLock {
            val db = database ?: return@withLock SchemaDiagram(emptyList(), emptyList())
            val tableNames = ArrayList<String>()
            db.rawQuery(
                "SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' ORDER BY name",
                null,
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    cursor.getString(0)?.let { tableNames.add(it) }
                }
            }

            val nodes = ArrayList<SchemaTableNode>(tableNames.size)
            val relationships = ArrayList<SchemaRelationship>()

            for (tblName in tableNames) {
                val quoted = quoteIdentifier(tblName)
                val fields = readTableFields(db, tblName)
                val rowCount = try {
                    db.rawQuery("SELECT COUNT(*) FROM $quoted", null).use { c ->
                        if (c.moveToFirst()) c.getLong(0) else null
                    }
                } catch (_: SQLiteException) {
                    null
                }
                val tblObj = DatabaseObject(name = tblName, kind = DatabaseObjectKind.TABLE)
                nodes.add(
                    SchemaTableNode(
                        obj = tblObj,
                        fields = fields,
                        rowCountEstimate = rowCount,
                        entityId = tblObj.stableId,
                    ),
                )

                val fieldsByName = fields.associateBy { it.name }
                val uniqueColumnSets = readIndexesLocked(db, tblName)
                    .filter { it.isUnique }
                    .map { it.columns.toSet() }
                    .toSet()
                val pkSet = fields.filter { it.isPrimaryKey }.map { it.name }.toSet()

                val fkGroups = LinkedHashMap<Int, MutableList<FkRow>>()
                db.rawQuery("PRAGMA foreign_key_list($quoted)", null).use { fkCursor ->
                    while (fkCursor.moveToNext()) {
                        val fkId = fkCursor.getInt(0)
                        val seq = fkCursor.getInt(1)
                        val targetTable = fkCursor.getString(2) ?: continue
                        val fromCol = fkCursor.getString(3) ?: continue
                        val toCol = fkCursor.getString(4).orEmpty()
                        val onUpdate = fkCursor.getString(5)
                        val onDelete = fkCursor.getString(6)
                        fkGroups.getOrPut(fkId) { ArrayList() }.add(
                            FkRow(seq, targetTable, fromCol, toCol, onUpdate, onDelete),
                        )
                    }
                }

                for ((fkId, group) in fkGroups) {
                    val ordered = group.sortedBy { it.seq }
                    val first = ordered.first()
                    val fromCols = ordered.map { it.fromCol }
                    val toCols = ordered.map { it.toCol }
                    val fromSet = fromCols.toSet()
                    val cardinality = if (fromSet == pkSet || fromSet in uniqueColumnSets) {
                        RelationshipCardinality.ONE_TO_ONE
                    } else {
                        RelationshipCardinality.ONE_TO_MANY
                    }
                    val isFromOptional = fromCols.any { colName ->
                        fieldsByName[colName]?.nullable != false
                    }
                    val toObj = DatabaseObject(name = first.targetTable, kind = DatabaseObjectKind.TABLE)
                    relationships.add(
                        SchemaRelationship(
                            id = "${tblObj.stableId}#$fkId->${toObj.stableId}",
                            fromEntityId = tblObj.stableId,
                            toEntityId = toObj.stableId,
                            fromTable = tblName,
                            fromColumns = fromCols,
                            toTable = first.targetTable,
                            toColumns = toCols,
                            cardinality = cardinality,
                            isFromOptional = isFromOptional,
                            isToOptional = false,
                            onUpdate = first.onUpdate,
                            onDelete = first.onDelete,
                        ),
                    )
                }
            }

            SchemaDiagram(tables = nodes, relationships = relationships)
        }
    }

    private data class FkRow(
        val seq: Int,
        val targetTable: String,
        val fromCol: String,
        val toCol: String,
        val onUpdate: String?,
        val onDelete: String?,
    )

    private fun readIndexesLocked(db: SQLiteDatabase, tableName: String?): List<DatabaseIndexInfo> {
        val targetTables = if (tableName != null) {
            listOf(tableName)
        } else {
            val list = ArrayList<String>()
            db.rawQuery(
                "SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' ORDER BY name",
                null,
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    cursor.getString(0)?.let { list.add(it) }
                }
            }
            list
        }

        val indexes = ArrayList<DatabaseIndexInfo>()
        for (tbl in targetTables) {
            val quotedTbl = quoteIdentifier(tbl)
            db.rawQuery("PRAGMA index_list($quotedTbl)", null).use { cursor ->
                while (cursor.moveToNext()) {
                    val idxName = cursor.getString(1) ?: continue
                    val isUnique = cursor.getInt(2) != 0
                    val origin = if (cursor.columnCount > 3) cursor.getString(3) else null
                    val isPartial = cursor.columnCount > 4 && cursor.getInt(4) != 0

                    val cols = ArrayList<String>()
                    db.rawQuery("PRAGMA index_xinfo(${quoteIdentifier(idxName)})", null).use { infoCursor ->
                        while (infoCursor.moveToNext()) {
                            val isKey = infoCursor.getInt(5) != 0
                            if (!isKey) continue
                            val cid = infoCursor.getInt(1)
                            val colName = infoCursor.getString(2) ?: if (cid == -2) "<expr>" else continue
                            cols.add(colName)
                        }
                    }

                    var defSql: String? = null
                    db.rawQuery(
                        "SELECT sql FROM sqlite_master WHERE type = 'index' AND name = ?",
                        arrayOf(idxName),
                    ).use { sqlCursor ->
                        if (sqlCursor.moveToFirst()) {
                            defSql = sqlCursor.getString(0)
                        }
                    }

                    indexes.add(
                        DatabaseIndexInfo(
                            name = idxName,
                            tableName = tbl,
                            columns = cols,
                            isUnique = isUnique,
                            origin = origin,
                            isPartial = isPartial,
                            definitionSql = defSql,
                        ),
                    )
                }
            }
        }
        return indexes
    }

    private fun resolveWhereClause(
        db: SQLiteDatabase,
        obj: DatabaseObject,
        key: RecordKey,
    ): Pair<String, List<SqlParameterValue>> = when (key) {
        is RecordKey.RowId -> {
            val alias = SqliteRowIdentity.selectUnshadowedRowIdAlias(readTableFields(db, obj.name))
                ?: throw IllegalArgumentException(
                    "Table '${obj.name}' shadows all rowid aliases; primary key is required.",
                )
            "$alias = ?" to listOf(SqlParameterValue.Integer(key.value))
        }
        is RecordKey.PrimaryKey -> SqliteRowIdentity.buildPrimaryKeyWhereClause(key.columns)
        is RecordKey.DocumentId -> throw IllegalArgumentException("DocumentId is not supported by SQLite.")
    }

    private fun readTableFields(db: SQLiteDatabase, tableName: String): List<DatabaseObjectField> {
        val fields = ArrayList<DatabaseObjectField>()
        val quoted = quoteIdentifier(tableName)
        db.rawQuery("PRAGMA table_xinfo($quoted)", null).use { cursor ->
            while (cursor.moveToNext()) {
                val name = cursor.getString(1) ?: continue
                val type = cursor.getString(2).orEmpty()
                val notNull = cursor.getInt(3) != 0
                val defaultValue = if (cursor.isNull(4)) null else cursor.getString(4)
                val isPk = cursor.getInt(5) > 0
                val hidden = if (cursor.columnCount > 6) cursor.getInt(6) else 0
                val isHidden = hidden == 1
                val isGenerated = hidden == 2 || hidden == 3
                fields.add(
                    DatabaseObjectField(
                        name = name,
                        type = type,
                        nullable = !notNull,
                        isPrimaryKey = isPk,
                        defaultValue = defaultValue,
                        isGenerated = isGenerated,
                        isHidden = isHidden,
                    ),
                )
            }
        }
        return fields
    }

    override suspend fun checkIntegrity(): IntegrityCheckResult = withContext(ioDispatcher) {
        dbMutex.withLock {
            val db = database ?: return@withLock IntegrityCheckResult(false, listOf("No database connection is open."))
            val messages = ArrayList<String>()
            db.rawQuery("PRAGMA integrity_check", null).use { cursor ->
                while (cursor.moveToNext()) {
                    cursor.getString(0)?.let { messages.add(it) }
                }
            }
            val isOk = messages.size == 1 && messages.first().equals("ok", ignoreCase = true)
            IntegrityCheckResult(isOk = isOk, messages = messages)
        }
    }

    override suspend fun checkForeignKeys(): List<ForeignKeyViolation> = withContext(ioDispatcher) {
        dbMutex.withLock {
            val db = database ?: return@withLock emptyList()
            val violations = ArrayList<ForeignKeyViolation>()
            db.rawQuery("PRAGMA foreign_key_check", null).use { cursor ->
                while (cursor.moveToNext()) {
                    violations.add(
                        ForeignKeyViolation(
                            table = cursor.getString(0).orEmpty(),
                            rowId = if (cursor.isNull(1)) -1L else cursor.getLong(1),
                            parentTable = cursor.getString(2).orEmpty(),
                            fkIndex = cursor.getInt(3),
                        ),
                    )
                }
            }
            violations
        }
    }

    override suspend fun runVacuum(): Result<Unit> = runMaintenanceSql("VACUUM")

    override suspend fun runAnalyze(): Result<Unit> = runMaintenanceSql("ANALYZE")

    override suspend fun runReindex(): Result<Unit> = runMaintenanceSql("REINDEX")

    private suspend fun runMaintenanceSql(sql: String): Result<Unit> = withContext(ioDispatcher) {
        dbMutex.withLock {
            val db = database ?: return@withLock Result.failure(IllegalStateException("No database connection is open."))
            runCatching {
                db.execSQL(sql)
                mutationRevision += 1
            }
        }
    }

    override suspend fun getDatabaseProperties(): DatabaseProperties = withContext(ioDispatcher) {
        dbMutex.withLock {
            val db = database ?: return@withLock DatabaseProperties("unknown", emptyMap())
            val version = readSinglePragmaString(db, "SELECT sqlite_version()") ?: "unknown"
            val details = linkedMapOf<String, String>()
            readSinglePragmaString(db, "PRAGMA page_size")?.let { details["Page size"] = "$it B" }
            readSinglePragmaString(db, "PRAGMA page_count")?.let { details["Page count"] = it }
            readSinglePragmaString(db, "PRAGMA encoding")?.let { details["Encoding"] = it }
            readSinglePragmaString(db, "PRAGMA journal_mode")?.let { details["Journal mode"] = it }
            readSinglePragmaString(db, "PRAGMA foreign_keys")?.let {
                details["Foreign keys"] = if (it == "1") "ON" else "OFF"
            }
            val path = db.path
            if (!path.isNullOrBlank() && path != ":memory:") {
                val sizeBytes = File(path).length()
                details["File size"] = "$sizeBytes B"
            } else {
                details["Storage"] = "In-memory"
            }
            DatabaseProperties(engineVersion = version, details = details)
        }
    }

    override suspend fun listAttachedDatabases(): List<AttachedDatabaseInfo> = withContext(ioDispatcher) {
        dbMutex.withLock {
            val db = database ?: return@withLock emptyList()
            val list = ArrayList<AttachedDatabaseInfo>()
            db.rawQuery("PRAGMA database_list", null).use { cursor ->
                while (cursor.moveToNext()) {
                    list.add(
                        AttachedDatabaseInfo(
                            seq = cursor.getInt(0),
                            name = cursor.getString(1).orEmpty(),
                            file = cursor.getString(2).orEmpty(),
                        ),
                    )
                }
            }
            list
        }
    }

    override suspend fun attachDatabase(file: File, alias: String): Result<Unit> = withContext(ioDispatcher) {
        dbMutex.withLock {
            val db = database ?: return@withLock Result.failure(IllegalStateException("No database connection is open."))
            val cleanAlias = alias.trim()
            if (cleanAlias.isEmpty() || cleanAlias.equals("main", ignoreCase = true) ||
                cleanAlias.equals("temp", ignoreCase = true)
            ) {
                return@withLock Result.failure(IllegalArgumentException("Invalid attachment alias '$alias'."))
            }
            runCatching {
                val escapedPath = file.absolutePath.replace("'", "''")
                db.execSQL("ATTACH DATABASE '$escapedPath' AS ${quoteIdentifier(cleanAlias)}")
            }
        }
    }

    override suspend fun detachDatabase(alias: String): Result<Unit> = withContext(ioDispatcher) {
        dbMutex.withLock {
            val db = database ?: return@withLock Result.failure(IllegalStateException("No database connection is open."))
            val cleanAlias = alias.trim()
            if (cleanAlias.isEmpty() || cleanAlias.equals("main", ignoreCase = true) ||
                cleanAlias.equals("temp", ignoreCase = true)
            ) {
                return@withLock Result.failure(IllegalArgumentException("Cannot detach '$alias'."))
            }
            runCatching {
                db.execSQL("DETACH DATABASE ${quoteIdentifier(cleanAlias)}")
            }
        }
    }

    private fun readSinglePragmaString(db: SQLiteDatabase, sql: String): String? = runCatching {
        db.rawQuery(sql, null).use { cursor ->
            if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getString(0) else null
        }
    }.getOrNull()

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
        supportsAtomicBatchImport = true,
        supportsIndexInspection = true,
        supportsIndexManagement = true,
        supportsSchemaDiagram = true,
        supportsMaintenance = true,
    )

    override fun createExecutor(): SqlExecutor = SqliteExecutor()
}
