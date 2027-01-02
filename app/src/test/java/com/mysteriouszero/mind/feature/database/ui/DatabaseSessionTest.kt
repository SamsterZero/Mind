package com.mysteriouszero.mind.feature.database.ui

import com.mysteriouszero.mind.database.drivers.sqlite.SqliteDriver
import com.mysteriouszero.mind.database.api.CellValue
import com.mysteriouszero.mind.database.api.CommandExecutor
import com.mysteriouszero.mind.database.api.ConnectionTestProvider
import com.mysteriouszero.mind.database.api.ConnectionConfig
import com.mysteriouszero.mind.database.api.CreateIndexRequest
import com.mysteriouszero.mind.database.common.DataExchangeFormat
import com.mysteriouszero.mind.database.api.DataImportResult
import com.mysteriouszero.mind.database.api.DataRecord
import com.mysteriouszero.mind.database.api.DataValue
import com.mysteriouszero.mind.database.api.DatabaseCapabilities
import com.mysteriouszero.mind.database.api.DatabaseCategory
import com.mysteriouszero.mind.database.api.DatabaseConnectionInfo
import com.mysteriouszero.mind.database.api.DatabaseDataProvider
import com.mysteriouszero.mind.database.api.DatabaseDiagramProvider
import com.mysteriouszero.mind.database.api.DatabaseEngine
import com.mysteriouszero.mind.database.api.DatabaseExecutor
import com.mysteriouszero.mind.database.api.DatabaseIndexInfo
import com.mysteriouszero.mind.database.api.DatabaseIndexManager
import com.mysteriouszero.mind.database.api.DatabaseIndexProvider
import com.mysteriouszero.mind.database.api.DatabaseMetadataProvider
import com.mysteriouszero.mind.database.api.DatabaseObject
import com.mysteriouszero.mind.database.api.DatabaseObjectDetails
import com.mysteriouszero.mind.database.api.DatabaseObjectField
import com.mysteriouszero.mind.database.api.DatabaseObjectKind
import com.mysteriouszero.mind.database.api.ImportAtomicityPolicy
import com.mysteriouszero.mind.database.api.ObjectDataPage
import com.mysteriouszero.mind.database.api.QueryExecutionSummary
import com.mysteriouszero.mind.database.api.QueryResult
import com.mysteriouszero.mind.database.api.RecordKey
import com.mysteriouszero.mind.database.api.RelationshipCardinality
import com.mysteriouszero.mind.database.api.SchemaDiagram
import com.mysteriouszero.mind.database.api.SchemaRelationship
import com.mysteriouszero.mind.database.api.SchemaTableNode
import com.mysteriouszero.mind.database.api.SqlExecutor
import com.mysteriouszero.mind.database.api.SqlParameterValue
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DatabaseSessionTest {

    private class FakeSqlExecutor : SqlExecutor {
        override val engine: DatabaseEngine = SqliteDriver.engine
        override val capabilities: DatabaseCapabilities = SqliteDriver.capabilities
        private val _active = MutableStateFlow<DatabaseConnectionInfo?>(null)
        override val activeConnection: StateFlow<DatabaseConnectionInfo?> = _active.asStateFlow()

        var lastExecutedSql: String? = null
        var cancelled: Boolean = false

        override suspend fun openOrCreateDatabase(file: File): DatabaseConnectionInfo {
            val info = DatabaseConnectionInfo(file.absolutePath, file.name, file.absolutePath, false)
            _active.value = info
            return info
        }

        override suspend fun openInMemory(name: String): DatabaseConnectionInfo {
            val info = DatabaseConnectionInfo(":memory:$name", name, ":memory:", true)
            _active.value = info
            return info
        }

        override suspend fun executeScript(
            sql: String,
            parameters: Map<String, SqlParameterValue>,
            maxRows: Int,
            onCancelHook: ((() -> Unit) -> Unit)?,
        ): QueryExecutionSummary {
            lastExecutedSql = sql
            onCancelHook?.invoke { cancelled = true }
            return QueryExecutionSummary(
                results = listOf(
                    QueryResult.Rows(
                        columns = listOf("id", "name"),
                        rows = listOf(listOf(CellValue.Integer(1), CellValue.Text("Alice"))),
                        truncated = false,
                        durationMs = 2L,
                    ),
                ),
                totalDurationMs = 2L,
            )
        }

        override suspend fun close() {
            _active.value = null
        }
    }

    @Test
    fun `runSql executes selected text when selection is non-empty and exposes results`() {
        val tempDir = Files.createTempDirectory("mind_db_session").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val fake = FakeSqlExecutor()
            val session = DatabaseSession(fake, tempDir, scope, autoConnectDefault = true)

            assertEquals("mind_playground.db", session.activeConnection.value?.displayName)

            val script = "SELECT 1; SELECT id, name FROM users;"
            session.runSql(script, selectionStart = 10, selectionEnd = script.length)

            assertEquals("SELECT id, name FROM users;", fake.lastExecutedSql)
            assertTrue(session.isResultsVisible.value)
            assertFalse(session.isExecuting.value)
            val rows = session.executionSummary.value?.primaryResult as QueryResult.Rows
            assertEquals(listOf("id", "name"), rows.columns)
            assertEquals("Alice", rows.rows[0][1].displayText())

            session.dismissResults()
            assertFalse(session.isResultsVisible.value)
        } finally {
            scope.cancel()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `openInMemory switches active connection and cancelExecution invokes hook`() {
        val tempDir = Files.createTempDirectory("mind_db_mem").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val fake = FakeSqlExecutor()
            val session = DatabaseSession(fake, tempDir, scope, autoConnectDefault = false)

            session.openInMemory()
            assertTrue(session.activeConnection.value?.isInMemory == true)

            session.cancelExecution()
            assertFalse(session.isExecuting.value)
        } finally {
            scope.cancel()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `stale execution result does not overwrite newer execution result`() {
        val tempDir = Files.createTempDirectory("mind_db_stale").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val firstGate = CompletableDeferred<Unit>()
            var callCount = 0
            val executor = object : SqlExecutor {
                override val engine: DatabaseEngine = SqliteDriver.engine
                override val capabilities: DatabaseCapabilities = SqliteDriver.capabilities
                private val _active = MutableStateFlow<DatabaseConnectionInfo?>(null)
                override val activeConnection: StateFlow<DatabaseConnectionInfo?> = _active.asStateFlow()

                override suspend fun openOrCreateDatabase(file: File) =
                    DatabaseConnectionInfo(file.absolutePath, file.name, file.absolutePath)

                override suspend fun openInMemory(name: String) =
                    DatabaseConnectionInfo(":memory:", name, ":memory:", true)

                override suspend fun executeScript(
                    sql: String,
                    parameters: Map<String, SqlParameterValue>,
                    maxRows: Int,
                    onCancelHook: ((() -> Unit) -> Unit)?,
                ): QueryExecutionSummary {
                    val idx = ++callCount
                    if (idx == 1) {
                        firstGate.await()
                        return QueryExecutionSummary(
                            results = listOf(QueryResult.Update(0, "stale", 1L)),
                            totalDurationMs = 1L,
                        )
                    }
                    return QueryExecutionSummary(
                        results = listOf(QueryResult.Update(1, "fresh", 2L)),
                        totalDurationMs = 2L,
                    )
                }

                override suspend fun close() = Unit
            }

            val session = DatabaseSession(executor, tempDir, scope, autoConnectDefault = false)
            session.runSql("SELECT 'first';", 0, 0)
            session.runSql("SELECT 'second';", 0, 0)
            firstGate.complete(Unit)

            val primary = session.executionSummary.value?.primaryResult as QueryResult.Update
            assertEquals("fresh", primary.message)
        } finally {
            scope.cancel()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `close cancels active execution hook before closing executor`() {
        val tempDir = Files.createTempDirectory("mind_db_close_cancel").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val gate = CompletableDeferred<Unit>()
            var hookCancelled = false
            var executorClosed = false
            val executor = object : SqlExecutor {
                override val engine: DatabaseEngine = SqliteDriver.engine
                override val capabilities: DatabaseCapabilities = SqliteDriver.capabilities
                private val _active = MutableStateFlow<DatabaseConnectionInfo?>(null)
                override val activeConnection: StateFlow<DatabaseConnectionInfo?> = _active.asStateFlow()

                override suspend fun openOrCreateDatabase(file: File) =
                    DatabaseConnectionInfo(file.absolutePath, file.name, file.absolutePath)

                override suspend fun openInMemory(name: String) =
                    DatabaseConnectionInfo(":memory:", name, ":memory:", true)

                override suspend fun executeScript(
                    sql: String,
                    parameters: Map<String, SqlParameterValue>,
                    maxRows: Int,
                    onCancelHook: ((() -> Unit) -> Unit)?,
                ): QueryExecutionSummary {
                    onCancelHook?.invoke { hookCancelled = true }
                    gate.await()
                    return QueryExecutionSummary(emptyList(), 0L)
                }

                override suspend fun close() {
                    assertTrue("cancelHook must be invoked before close()", hookCancelled)
                    executorClosed = true
                }
            }

            val session = DatabaseSession(executor, tempDir, scope, autoConnectDefault = false)
            session.runSql("SELECT 1;", 0, 0)
            kotlinx.coroutines.runBlocking {
                session.close()
            }
            assertTrue(hookCancelled)
            assertTrue(executorClosed)
            assertFalse(session.isExecuting.value)
        } finally {
            scope.cancel()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `runSql prompts for parameters and executes upon submitParameters`() {
        val tempDir = Files.createTempDirectory("mind_db_params").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val fake = FakeSqlExecutor()
            val session = DatabaseSession(fake, tempDir, scope, autoConnectDefault = false)

            session.runSql("SELECT * FROM users WHERE id = :id;", 0, 0)
            val pending = session.pendingParameters.value
            assertEquals(listOf(":id"), pending?.parameterNames)

            session.submitParameters(mapOf(":id" to SqlParameterValue.Integer(7L)))
            assertEquals(null, session.pendingParameters.value)
            assertTrue(session.isResultsVisible.value)
        } finally {
            scope.cancel()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `switching databases cancels active query before opening new connection`() {
        val tempDir = Files.createTempDirectory("mind_db_switch").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val gate = CompletableDeferred<Unit>()
            var hookCancelled = false
            var openedDbName: String? = null
            val executor = object : SqlExecutor {
                override val engine: DatabaseEngine = SqliteDriver.engine
                override val capabilities: DatabaseCapabilities = SqliteDriver.capabilities
                private val _active = MutableStateFlow<DatabaseConnectionInfo?>(null)
                override val activeConnection: StateFlow<DatabaseConnectionInfo?> = _active.asStateFlow()

                override suspend fun openOrCreateDatabase(file: File): DatabaseConnectionInfo {
                    assertTrue("active query must be cancelled before switching DB", hookCancelled)
                    openedDbName = file.name
                    val info = DatabaseConnectionInfo(file.absolutePath, file.name, file.absolutePath)
                    _active.value = info
                    return info
                }

                override suspend fun openInMemory(name: String) =
                    DatabaseConnectionInfo(":memory:", name, ":memory:", true)

                override suspend fun executeScript(
                    sql: String,
                    parameters: Map<String, SqlParameterValue>,
                    maxRows: Int,
                    onCancelHook: ((() -> Unit) -> Unit)?,
                ): QueryExecutionSummary {
                    onCancelHook?.invoke { hookCancelled = true }
                    gate.await()
                    return QueryExecutionSummary(emptyList(), 0L)
                }

                override suspend fun close() = Unit
            }

            val session = DatabaseSession(executor, tempDir, scope, autoConnectDefault = false)
            session.runSql("SELECT 1;", 0, 0)
            session.openDatabase("other.db")

            assertTrue(hookCancelled)
            assertEquals("other.db", openedDbName)
            assertFalse(session.isExecuting.value)
        } finally {
            scope.cancel()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `schema explorer and data browser CRUD operate through capability providers`() {
        val tempDir = Files.createTempDirectory("mind_db_explorer").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val usersObj = DatabaseObject("users", DatabaseObjectKind.TABLE)
            val cols = listOf(
                DatabaseObjectField("id", "INTEGER", nullable = false, isPrimaryKey = true),
                DatabaseObjectField("name", "TEXT", nullable = true),
            )
            val rows = mutableListOf(
                DataRecord(RecordKey.RowId(1L), listOf(CellValue.Integer(1L), CellValue.Text("Alice"))),
            )

            val executor = object : SqlExecutor, DatabaseMetadataProvider, DatabaseDataProvider {
                override val engine: DatabaseEngine = SqliteDriver.engine
                override val capabilities: DatabaseCapabilities = SqliteDriver.capabilities
                private val _active = MutableStateFlow<DatabaseConnectionInfo?>(null)
                override val activeConnection: StateFlow<DatabaseConnectionInfo?> = _active.asStateFlow()

                override suspend fun openOrCreateDatabase(file: File) =
                    DatabaseConnectionInfo(file.absolutePath, file.name, file.absolutePath).also { _active.value = it }

                override suspend fun openInMemory(name: String) =
                    DatabaseConnectionInfo(":memory:", name, ":memory:", true).also { _active.value = it }

                override suspend fun executeScript(
                    sql: String,
                    parameters: Map<String, SqlParameterValue>,
                    maxRows: Int,
                    onCancelHook: ((() -> Unit) -> Unit)?,
                ) = QueryExecutionSummary(emptyList(), 0L)

                override suspend fun close() {
                    _active.value = null
                }

                override suspend fun listObjects() = listOf(usersObj)

                override suspend fun describeObject(obj: DatabaseObject) =
                    DatabaseObjectDetails(obj, cols, rowCountEstimate = rows.size.toLong())

                override suspend fun browseObject(obj: DatabaseObject, page: Int, pageSize: Int) =
                    ObjectDataPage(obj, cols, rows.toList(), page, pageSize, hasMore = false, isEditable = true)

                override suspend fun insertRecord(obj: DatabaseObject, values: Map<String, DataValue>): Result<Unit> {
                    val id = (values["id"] as? DataValue.Integer)?.value ?: 2L
                    val name = (values["name"] as? DataValue.Text)?.value
                    rows.add(
                        DataRecord(
                            RecordKey.RowId(id),
                            listOf(CellValue.Integer(id), name?.let { CellValue.Text(it) } ?: CellValue.Null),
                        ),
                    )
                    return Result.success(Unit)
                }

                override suspend fun insertRecords(
                    obj: DatabaseObject,
                    rows: List<Map<String, DataValue>>,
                    atomicity: ImportAtomicityPolicy,
                ): DataImportResult {
                    rows.forEach { insertRecord(obj, it) }
                    return DataImportResult(insertedCount = rows.size, failedCount = 0)
                }

                override suspend fun updateRecord(
                    obj: DatabaseObject,
                    key: RecordKey,
                    updates: Map<String, DataValue>,
                ): Result<Unit> {
                    val rowId = (key as RecordKey.RowId).value
                    val idx = rows.indexOfFirst { (it.key as? RecordKey.RowId)?.value == rowId }
                    if (idx >= 0) {
                        val name = (updates["name"] as? DataValue.Text)?.value
                        rows[idx] = DataRecord(
                            key,
                            listOf(CellValue.Integer(rowId), name?.let { CellValue.Text(it) } ?: CellValue.Null),
                        )
                    }
                    return Result.success(Unit)
                }

                override suspend fun deleteRecord(obj: DatabaseObject, key: RecordKey): Result<Unit> {
                    val rowId = (key as RecordKey.RowId).value
                    rows.removeAll { (it.key as? RecordKey.RowId)?.value == rowId }
                    return Result.success(Unit)
                }
            }

            val session = DatabaseSession(executor, tempDir, scope, autoConnectDefault = true)
            assertEquals(listOf(usersObj), session.schemaObjects.value)

            session.inspectObject(usersObj)
            assertEquals(1L, session.selectedObjectDetails.value?.rowCountEstimate)

            session.openDataBrowser(usersObj)
            assertEquals(1, session.browsingPage.value?.rows?.size)

            session.insertRecord(
                usersObj,
                mapOf("id" to DataValue.Integer(2L), "name" to DataValue.Null),
            )
            assertEquals(2, session.browsingPage.value?.rows?.size)
            assertEquals(CellValue.Null, session.browsingPage.value?.rows?.get(1)?.values?.get(1))

            session.updateRecord(
                usersObj,
                RecordKey.RowId(2L),
                mapOf("name" to DataValue.Text("Bob")),
            )
            assertEquals("Bob", session.browsingPage.value?.rows?.get(1)?.values?.get(1)?.displayText())

            session.deleteRecord(usersObj, RecordKey.RowId(2L))
            assertEquals(1, session.browsingPage.value?.rows?.size)
        } finally {
            scope.cancel()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `non-SQL DatabaseExecutor works with explorer and reports error on runSql`() {
        val tempDir = Files.createTempDirectory("mind_db_nosql").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val docEngine = DatabaseEngine(
                id = "mongo-mock",
                displayName = "MockDocDB",
                category = DatabaseCategory.DOCUMENT,
                defaultQueryLanguage = "json-filter",
            )
            val docCaps = DatabaseCapabilities(
                queryLanguages = setOf("json-filter"),
                supportsTransactions = false,
                supportsParameters = false,
                supportsCancellation = false,
                supportsSchemaInspection = true,
                supportsDataBrowsing = true,
                supportsDataMutation = false,
            )
            val collectionObj = DatabaseObject("orders", DatabaseObjectKind.COLLECTION)
            val docExecutor = object : DatabaseExecutor, DatabaseMetadataProvider, DatabaseDataProvider {
                override val engine = docEngine
                override val capabilities = docCaps
                private val _active = MutableStateFlow<DatabaseConnectionInfo?>(null)
                override val activeConnection: StateFlow<DatabaseConnectionInfo?> = _active.asStateFlow()

                override suspend fun open(config: ConnectionConfig) =
                    DatabaseConnectionInfo("doc", "doc_db", ":memory:", true).also { _active.value = it }

                override suspend fun close() {
                    _active.value = null
                }

                override suspend fun listObjects() = listOf(collectionObj)

                override suspend fun browseObject(obj: DatabaseObject, page: Int, pageSize: Int) =
                    ObjectDataPage(
                        obj = obj,
                        columns = listOf(DatabaseObjectField("_id", "STRING")),
                        rows = listOf(DataRecord(RecordKey.DocumentId("ord_1"), listOf(CellValue.Text("ord_1")))),
                        page = page,
                        pageSize = pageSize,
                        hasMore = false,
                        isEditable = false,
                    )

                override suspend fun insertRecord(obj: DatabaseObject, values: Map<String, DataValue>) =
                    Result.failure<Unit>(UnsupportedOperationException())

                override suspend fun insertRecords(
                    obj: DatabaseObject,
                    rows: List<Map<String, DataValue>>,
                    atomicity: ImportAtomicityPolicy,
                ) = DataImportResult(0, rows.size, errors = listOf("Unsupported"))

                override suspend fun updateRecord(obj: DatabaseObject, key: RecordKey, updates: Map<String, DataValue>) =
                    Result.failure<Unit>(UnsupportedOperationException())

                override suspend fun deleteRecord(obj: DatabaseObject, key: RecordKey) =
                    Result.failure<Unit>(UnsupportedOperationException())
            }

            val session = DatabaseSession(docExecutor, tempDir, scope, autoConnectDefault = true)
            assertEquals(listOf(collectionObj), session.schemaObjects.value)

            session.openDataBrowser(collectionObj)
            assertEquals(1, session.browsingPage.value?.rows?.size)

            session.runSql("SELECT 1;", 0, 0)
            val err = session.executionSummary.value?.primaryResult as QueryResult.Error
            assertTrue(err.message.contains("does not support SQL script execution"))
        } finally {
            scope.cancel()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `schema inspection and data browsing failures surface in schemaError and dataOperationError`() {
        val tempDir = Files.createTempDirectory("mind_db_errors").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val tableObj = DatabaseObject("broken", DatabaseObjectKind.TABLE)
            val failingExecutor = object : DatabaseExecutor, DatabaseMetadataProvider, DatabaseDataProvider {
                override val engine = SqliteDriver.engine
                override val capabilities = SqliteDriver.capabilities
                private val _active = MutableStateFlow<DatabaseConnectionInfo?>(null)
                override val activeConnection: StateFlow<DatabaseConnectionInfo?> = _active.asStateFlow()

                override suspend fun open(config: ConnectionConfig) =
                    DatabaseConnectionInfo("mem", "mem", ":memory:", true).also { _active.value = it }

                override suspend fun close() = Unit

                override suspend fun listObjects(): List<DatabaseObject> {
                    throw IllegalStateException("Schema boom")
                }

                override suspend fun describeObject(obj: DatabaseObject): DatabaseObjectDetails? {
                    throw IllegalStateException("Describe boom")
                }

                override suspend fun browseObject(obj: DatabaseObject, page: Int, pageSize: Int): ObjectDataPage {
                    throw IllegalStateException("Browse boom")
                }

                override suspend fun insertRecord(obj: DatabaseObject, values: Map<String, DataValue>) =
                    Result.success(Unit)

                override suspend fun insertRecords(
                    obj: DatabaseObject,
                    rows: List<Map<String, DataValue>>,
                    atomicity: ImportAtomicityPolicy,
                ) = DataImportResult(rows.size, 0)

                override suspend fun updateRecord(obj: DatabaseObject, key: RecordKey, updates: Map<String, DataValue>) =
                    Result.success(Unit)

                override suspend fun deleteRecord(obj: DatabaseObject, key: RecordKey) =
                    Result.success(Unit)
            }

            val session = DatabaseSession(failingExecutor, tempDir, scope, autoConnectDefault = true)
            assertEquals("Schema boom", session.schemaError.value)
            assertFalse(session.isLoadingSchema.value)

            session.inspectObject(tableObj)
            assertEquals("Describe boom", session.schemaError.value)

            session.openDataBrowser(tableObj)
            assertEquals("Browse boom", session.dataOperationError.value)
            assertFalse(session.isLoadingData.value)
        } finally {
            scope.cancel()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `index explorer management and schema diagram refresh via capabilities`() {
        val tempDir = Files.createTempDirectory("mind_db_idx_erd").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val usersObj = DatabaseObject("users", DatabaseObjectKind.TABLE)
            val ordersObj = DatabaseObject("orders", DatabaseObjectKind.TABLE)
            val indexList = mutableListOf(
                DatabaseIndexInfo(
                    name = "idx_orders_user",
                    tableName = "orders",
                    columns = listOf("user_id"),
                    isUnique = false,
                    origin = "c",
                ),
            )

            val executor = object :
                DatabaseExecutor,
                DatabaseMetadataProvider,
                DatabaseIndexProvider,
                DatabaseIndexManager,
                DatabaseDiagramProvider {
                override val engine = SqliteDriver.engine
                override val capabilities = SqliteDriver.capabilities
                private val _active = MutableStateFlow<DatabaseConnectionInfo?>(null)
                override val activeConnection: StateFlow<DatabaseConnectionInfo?> = _active.asStateFlow()

                override suspend fun open(config: ConnectionConfig) =
                    DatabaseConnectionInfo("mem", "mem", ":memory:", true).also { _active.value = it }

                override suspend fun close() = Unit

                override suspend fun listObjects() = listOf(usersObj, ordersObj)

                override suspend fun listIndexes(tableName: String?) =
                    if (tableName == null) indexList.toList() else indexList.filter { it.tableName == tableName }

                override suspend fun createIndex(request: CreateIndexRequest): Result<Unit> {
                    indexList.add(
                        DatabaseIndexInfo(
                            name = request.indexName,
                            tableName = request.tableName,
                            columns = request.columns,
                            isUnique = request.isUnique,
                            origin = "c",
                        ),
                    )
                    return Result.success(Unit)
                }

                override suspend fun dropIndex(indexName: String, ifExists: Boolean): Result<Unit> {
                    indexList.removeAll { it.name == indexName }
                    return Result.success(Unit)
                }

                override suspend fun loadSchemaDiagram() = SchemaDiagram(
                    tables = listOf(
                        SchemaTableNode(usersObj, listOf(DatabaseObjectField("id", "INTEGER", isPrimaryKey = true))),
                        SchemaTableNode(ordersObj, listOf(DatabaseObjectField("user_id", "INTEGER"))),
                    ),
                    relationships = listOf(
                        SchemaRelationship(
                            fromTable = "orders",
                            fromColumns = listOf("user_id"),
                            toTable = "users",
                            toColumns = listOf("id"),
                            cardinality = RelationshipCardinality.ONE_TO_MANY,
                        ),
                    ),
                )
            }

            val session = DatabaseSession(executor, tempDir, scope, autoConnectDefault = true)
            assertEquals(1, session.indexes.value.size)

            session.loadSchemaDiagram()
            assertEquals(2, session.schemaDiagram.value?.tables?.size)
            assertEquals(1, session.schemaDiagram.value?.relationships?.size)

            session.createIndex(
                CreateIndexRequest(
                    indexName = "idx_users_id",
                    tableName = "users",
                    columns = listOf("id"),
                    isUnique = true,
                ),
            )
            assertEquals(2, session.indexes.value.size)

            session.dropIndex("idx_users_id")
            assertEquals(1, session.indexes.value.size)
        } finally {
            scope.cancel()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `importObjectData enforces atomicity capability and reports partial failures`() {
        val tempDir = Files.createTempDirectory("mind_db_import_policy").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val tableObj = DatabaseObject("items", DatabaseObjectKind.TABLE)
            val cols = listOf(
                DatabaseObjectField("id", "INTEGER", isPrimaryKey = true),
                DatabaseObjectField("name", "TEXT", nullable = false),
            )
            val nonAtomicCaps = SqliteDriver.capabilities.copy(
                supportsAtomicBatchImport = false,
                supportsIndexManagement = false,
            )
            val executor = object : DatabaseExecutor, DatabaseMetadataProvider, DatabaseDataProvider {
                override val engine = SqliteDriver.engine
                override val capabilities = nonAtomicCaps
                private val _active = MutableStateFlow<DatabaseConnectionInfo?>(null)
                override val activeConnection: StateFlow<DatabaseConnectionInfo?> = _active.asStateFlow()

                override suspend fun open(config: ConnectionConfig) =
                    DatabaseConnectionInfo("mem", "mem", ":memory:", true).also { _active.value = it }

                override suspend fun close() = Unit
                override suspend fun listObjects() = listOf(tableObj)
                override suspend fun describeObject(obj: DatabaseObject) = DatabaseObjectDetails(obj, cols)
                override suspend fun browseObject(obj: DatabaseObject, page: Int, pageSize: Int) =
                    ObjectDataPage(obj, cols, emptyList(), page, pageSize, false, true)

                override suspend fun insertRecord(obj: DatabaseObject, values: Map<String, DataValue>) =
                    Result.success(Unit)

                override suspend fun insertRecords(
                    obj: DatabaseObject,
                    rows: List<Map<String, DataValue>>,
                    atomicity: ImportAtomicityPolicy,
                ): DataImportResult {
                    var inserted = 0
                    var failed = 0
                    val errors = ArrayList<String>()
                    rows.forEachIndexed { idx, row ->
                        val id = (row["id"] as? DataValue.Integer)?.value ?: 0L
                        if (id < 0L) {
                            failed++
                            errors.add("Row ${idx + 1}: negative id")
                        } else {
                            inserted++
                        }
                    }
                    return DataImportResult(inserted, failed, rolledBack = false, errors = errors)
                }

                override suspend fun updateRecord(obj: DatabaseObject, key: RecordKey, updates: Map<String, DataValue>) =
                    Result.success(Unit)

                override suspend fun deleteRecord(obj: DatabaseObject, key: RecordKey) =
                    Result.success(Unit)
            }

            val session = DatabaseSession(executor, tempDir, scope, autoConnectDefault = true)

            // 1. ATOMIC rejected when driver does not support atomic batch import
            session.importObjectData(
                obj = tableObj,
                format = DataExchangeFormat.CSV,
                content = "id,name\n1,ok",
                atomicity = ImportAtomicityPolicy.ATOMIC,
            )
            assertTrue(session.dataOperationError.value?.contains("Atomic batch import is not supported") == true)

            // 2. PARTIAL_BEST_EFFORT reports partial counts and row errors
            session.importObjectData(
                obj = tableObj,
                format = DataExchangeFormat.CSV,
                content = "id,name\n1,ok\n-5,bad\n2,good",
                atomicity = ImportAtomicityPolicy.PARTIAL_BEST_EFFORT,
            )
            val result = session.lastImportResult.value!!
            assertEquals(2, result.insertedCount)
            assertEquals(1, result.failedCount)
            assertFalse(result.rolledBack)
            assertEquals(1, result.errors.size)

            // 3. Index management rejected when !supportsIndexManagement
            session.createIndex(CreateIndexRequest("idx_test", "items", listOf("name")))
            assertTrue(session.schemaError.value?.contains("does not support index management") == true)
            session.dropIndex("idx_test")
            assertTrue(session.schemaError.value?.contains("does not support index management") == true)
        } finally {
            scope.cancel()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `saveQuery deduplicates matching SQL across numbered title family and isolates engines`() {
        val tempDir = Files.createTempDirectory("mind_db_save_dedup").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val repo = com.mysteriouszero.mind.feature.database.data.QueryLibraryRepository(
                libraryDir = tempDir,
                ioDispatcher = Dispatchers.Unconfined,
            )
            val sqliteFake = FakeSqlExecutor()
            val sqliteSession = DatabaseSession(
                sqliteFake,
                tempDir,
                scope,
                autoConnectDefault = true,
                queryLibraryRepository = repo,
            )

            sqliteSession.saveQuery("Query 1", "SELECT 1;", scopeToConnection = false)
            sqliteSession.saveQuery("Query 1", "SELECT 2;", scopeToConnection = false)
            assertEquals(2, sqliteSession.savedQueries.value.size)
            assertEquals(setOf("Query 1", "Query 1 (2)"), sqliteSession.savedQueries.value.map { it.title }.toSet())

            val secondId = sqliteSession.savedQueries.value.first { it.title == "Query 1 (2)" }.id
            // Re-saving unchanged SQL under the base title updates "Query 1 (2)" instead of creating "Query 1 (3)"
            sqliteSession.saveQuery("Query 1", "SELECT 2;", scopeToConnection = false)
            assertEquals(2, sqliteSession.savedQueries.value.size)
            assertEquals(setOf("Query 1", "Query 1 (2)"), sqliteSession.savedQueries.value.map { it.title }.toSet())
            assertEquals(secondId, sqliteSession.savedQueries.value.first { it.title == "Query 1 (2)" }.id)

            // Different engine keeps its own isolated entry
            val pgEngine = DatabaseEngine(
                id = "postgres",
                displayName = "PostgreSQL",
                category = DatabaseCategory.RELATIONAL,
                defaultQueryLanguage = "SQL",
                defaultPort = 5432,
                supportsRemoteConnections = true,
            )
            val pgFake = object : SqlExecutor {
                override val engine: DatabaseEngine = pgEngine
                override val capabilities: DatabaseCapabilities = SqliteDriver.capabilities
                private val _active = MutableStateFlow<DatabaseConnectionInfo?>(null)
                override val activeConnection: StateFlow<DatabaseConnectionInfo?> = _active.asStateFlow()
                override suspend fun openOrCreateDatabase(file: File) = DatabaseConnectionInfo(file.absolutePath, file.name, file.absolutePath)
                override suspend fun openInMemory(name: String) = DatabaseConnectionInfo(":memory:", name, ":memory:", true)
                override suspend fun executeScript(sql: String, parameters: Map<String, SqlParameterValue>, maxRows: Int, onCancelHook: ((() -> Unit) -> Unit)?) =
                    QueryExecutionSummary(emptyList(), 0L)
                override suspend fun close() {}
            }
            val pgSession = DatabaseSession(
                pgFake,
                tempDir,
                scope,
                autoConnectDefault = false,
                queryLibraryRepository = repo,
            )
            pgSession.saveQuery("Query 1", "SELECT 2;", scopeToConnection = false)
            assertEquals(3, pgSession.savedQueries.value.size)
            assertEquals(1, pgSession.savedQueries.value.count { it.engineId == "postgres" })
        } finally {
            scope.cancel()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `runQuery executes CommandExecutor without SQL parameter extraction`() {
        val tempDir = Files.createTempDirectory("mind_cmd_exec").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val kvEngine = DatabaseEngine(
                id = "redis",
                displayName = "Redis",
                category = DatabaseCategory.KEY_VALUE,
                defaultQueryLanguage = "command",
                defaultPort = 6379,
                supportsRemoteConnections = true,
                requiresDatabaseName = false,
                requiresUsername = false,
                databaseFieldLabel = "Database Index",
                databaseFieldPlaceholder = "0",
            )
            val kvCaps = DatabaseCapabilities(
                queryLanguages = setOf("command"),
                supportsTransactions = false,
                supportsParameters = false,
                supportsCancellation = false,
                supportsSchemaInspection = true,
            )
            var lastCommand: String? = null
            val fakeCmdExecutor = object : CommandExecutor, ConnectionTestProvider {
                override val engine: DatabaseEngine = kvEngine
                override val capabilities: DatabaseCapabilities = kvCaps
                private val _active = MutableStateFlow<DatabaseConnectionInfo?>(
                    DatabaseConnectionInfo("redis://localhost:6379/0", "localhost", "localhost:6379", engineId = "redis", isRemote = true),
                )
                override val activeConnection: StateFlow<DatabaseConnectionInfo?> = _active.asStateFlow()

                override suspend fun open(config: ConnectionConfig): DatabaseConnectionInfo = _active.value!!
                override suspend fun close() {}
                override suspend fun testConnection(config: ConnectionConfig.Remote): Result<String> = Result.success("PONG")

                override suspend fun executeCommand(
                    command: String,
                    maxRows: Int,
                    onCancelHook: ((() -> Unit) -> Unit)?,
                ): QueryExecutionSummary {
                    lastCommand = command
                    return QueryExecutionSummary(
                        results = listOf(
                            QueryResult.Rows(
                                columns = listOf("value"),
                                rows = listOf(listOf(CellValue.Text("bar"))),
                                truncated = false,
                                durationMs = 1L,
                            ),
                        ),
                        totalDurationMs = 1L,
                    )
                }
            }

            val session = DatabaseSession(
                fakeCmdExecutor,
                tempDir,
                scope,
                autoConnectDefault = false,
            )
            session.runQuery("GET :not_a_sql_param", 0, 0)

            assertEquals("GET :not_a_sql_param", lastCommand)
            assertEquals(null, session.pendingParameters.value)
            val rows = session.executionSummary.value?.primaryResult as? QueryResult.Rows
            assertEquals(listOf(listOf(CellValue.Text("bar"))), rows?.rows)
        } finally {
            scope.cancel()
            tempDir.deleteRecursively()
        }
    }
}
