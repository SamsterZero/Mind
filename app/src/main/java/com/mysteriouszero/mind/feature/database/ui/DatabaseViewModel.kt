package com.mysteriouszero.mind.feature.database.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mysteriouszero.mind.feature.database.data.ErdLayoutRepository
import com.mysteriouszero.mind.database.drivers.cassandra.CassandraDriver
import com.mysteriouszero.mind.database.drivers.clickhouse.ClickhouseDriver
import com.mysteriouszero.mind.database.drivers.couchdb.CouchdbDriver
import com.mysteriouszero.mind.database.drivers.mariadb.MariadbDriver
import com.mysteriouszero.mind.database.drivers.mongodb.MongoDriver
import com.mysteriouszero.mind.database.drivers.mysql.MysqlDriver
import com.mysteriouszero.mind.database.drivers.postgresql.PostgresDriver
import com.mysteriouszero.mind.database.drivers.redis.RedisDriver
import com.mysteriouszero.mind.database.drivers.scylladb.ScyllaDbDriver
import com.mysteriouszero.mind.database.drivers.valkey.ValkeyDriver
import com.mysteriouszero.mind.feature.database.data.QueryLibraryRepository
import com.mysteriouszero.mind.feature.database.data.RecentConnectionsRepository
import com.mysteriouszero.mind.database.drivers.sqlite.SqliteDriver
import com.mysteriouszero.mind.database.drivers.sqlite.SqliteExecutor
import com.mysteriouszero.mind.database.api.AttachedDatabaseInfo
import com.mysteriouszero.mind.database.api.ConnectionConfig
import com.mysteriouszero.mind.database.api.ConnectionTestProvider
import com.mysteriouszero.mind.database.api.CreateIndexRequest
import com.mysteriouszero.mind.database.common.CsvImportOptions
import com.mysteriouszero.mind.database.common.DataExchangeFormat
import com.mysteriouszero.mind.database.api.DataImportResult
import com.mysteriouszero.mind.database.api.DataValue
import com.mysteriouszero.mind.database.api.DatabaseCapabilities
import com.mysteriouszero.mind.database.api.DatabaseConnectionInfo
import com.mysteriouszero.mind.database.runtime.DatabaseDriverRegistry
import com.mysteriouszero.mind.database.api.DatabaseEngine
import com.mysteriouszero.mind.database.api.DatabaseExecutor
import com.mysteriouszero.mind.database.api.DatabaseIndexInfo
import com.mysteriouszero.mind.database.api.DatabaseObject
import com.mysteriouszero.mind.database.api.DatabaseObjectDetails
import com.mysteriouszero.mind.database.api.DatabaseProperties
import com.mysteriouszero.mind.feature.database.domain.ErdPoint
import com.mysteriouszero.mind.database.api.ForeignKeyViolation
import com.mysteriouszero.mind.database.api.ImportAtomicityPolicy
import com.mysteriouszero.mind.database.api.IntegrityCheckResult
import com.mysteriouszero.mind.database.api.ObjectDataPage
import com.mysteriouszero.mind.database.api.QueryExecutionSummary
import com.mysteriouszero.mind.feature.database.domain.QueryHistoryEntry
import com.mysteriouszero.mind.feature.database.domain.RecentConnection
import com.mysteriouszero.mind.database.api.RecordKey
import com.mysteriouszero.mind.feature.database.domain.SavedQuery
import com.mysteriouszero.mind.database.api.SchemaDiagram
import com.mysteriouszero.mind.database.api.SqlParameterValue
import com.mysteriouszero.mind.database.api.cleanDatabaseDisplayName
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.Executors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class DatabaseViewModel(application: Application) : AndroidViewModel(application) {

    private val driverRegistry = DatabaseDriverRegistry().apply {
        register(SqliteDriver)
        register(PostgresDriver)
        register(MysqlDriver)
        register(MariadbDriver)
        register(CouchdbDriver)
        register(ClickhouseDriver)
        register(RedisDriver)
        register(ValkeyDriver)
        register(CassandraDriver)
        register(ScyllaDbDriver)
        register(MongoDriver)
    }
    private var activeExecutor: DatabaseExecutor = driverRegistry.get("sqlite")!!.createExecutor()
    private val mirrorsDir = File(application.cacheDir, "db_mirrors")
    private val recentConnectionsRepo = RecentConnectionsRepository(
        File(application.filesDir, "connections"),
    )

    @Volatile
    private var activeDocumentUri: Uri? = null
    // Serializes the snapshot and the provider write, including saves during document replacement.
    private val documentMutex = Mutex()
    private var savedRevision: Long? = null

    private val _recentConnections = MutableStateFlow<List<RecentConnection>>(emptyList())
    val recentConnections: StateFlow<List<RecentConnection>> = _recentConnections.asStateFlow()

    private val _connectionError = MutableStateFlow<String?>(null)
    val connectionError: StateFlow<String?> = _connectionError.asStateFlow()

    private val _isConnectingRemote = MutableStateFlow(false)
    val isConnectingRemote: StateFlow<Boolean> = _isConnectingRemote.asStateFlow()

    private val _isTestingRemoteConnection = MutableStateFlow(false)
    val isTestingRemoteConnection: StateFlow<Boolean> = _isTestingRemoteConnection.asStateFlow()

    private val _remoteTestResult = MutableStateFlow<Result<String>?>(null)
    val remoteTestResult: StateFlow<Result<String>?> = _remoteTestResult.asStateFlow()

    private val _pendingRemoteReconnect = MutableStateFlow<RecentConnection?>(null)
    val pendingRemoteReconnect: StateFlow<RecentConnection?> = _pendingRemoteReconnect.asStateFlow()

    private val session = DatabaseSession(
        executor = activeExecutor,
        databasesDir = File(application.filesDir, "databases"),
        scope = viewModelScope,
        queryLibraryRepository = QueryLibraryRepository(File(application.filesDir, "query_library")),
        erdLayoutRepository = ErdLayoutRepository(File(application.filesDir, "erd_layouts")),
        autoConnectDefault = false,
        onDatabaseMutated = {
            syncActiveDatabaseToFile()
        },
    )

    init {
        viewModelScope.launch {
            _recentConnections.value = recentConnectionsRepo.load()
        }
    }

    val activeConnection: StateFlow<DatabaseConnectionInfo?> get() = session.activeConnection
    val engineFlow: StateFlow<DatabaseEngine> get() = session.engineFlow
    val capabilitiesFlow: StateFlow<DatabaseCapabilities> get() = session.capabilitiesFlow
    val engine: DatabaseEngine get() = session.engine
    val capabilities: DatabaseCapabilities get() = session.capabilities
    val registeredEngines: List<DatabaseEngine> get() = driverRegistry.registeredEngines()
    val remoteEngines: List<DatabaseEngine>
        get() = driverRegistry.registeredEngines().filter { it.supportsRemoteConnections }
    val isExecuting: StateFlow<Boolean> get() = session.isExecuting
    val isResultsVisible: StateFlow<Boolean> get() = session.isResultsVisible
    val executionSummary: StateFlow<QueryExecutionSummary?> get() = session.executionSummary
    val pendingParameters: StateFlow<DatabaseSession.PendingParameterRequest?> get() = session.pendingParameters
    val schemaObjects: StateFlow<List<DatabaseObject>> get() = session.schemaObjects
    val schemaColumnsByObject: StateFlow<Map<String, List<String>>> get() = session.schemaColumnsByObject
    val isLoadingSchema: StateFlow<Boolean> get() = session.isLoadingSchema
    val schemaError: StateFlow<String?> get() = session.schemaError
    val selectedObjectDetails: StateFlow<DatabaseObjectDetails?> get() = session.selectedObjectDetails
    val browsingPage: StateFlow<ObjectDataPage?> get() = session.browsingPage
    val isLoadingData: StateFlow<Boolean> get() = session.isLoadingData
    val dataOperationError: StateFlow<String?> get() = session.dataOperationError
    val queryHistory: StateFlow<List<QueryHistoryEntry>> get() = session.queryHistory
    val savedQueries: StateFlow<List<SavedQuery>> get() = session.savedQueries
    val isImportingData: StateFlow<Boolean> get() = session.isImportingData
    val lastImportResult: StateFlow<DataImportResult?> get() = session.lastImportResult
    val indexes: StateFlow<List<DatabaseIndexInfo>> get() = session.indexes
    val schemaDiagram: StateFlow<SchemaDiagram?> get() = session.schemaDiagram
    val isLoadingDiagram: StateFlow<Boolean> get() = session.isLoadingDiagram
    val erdSavedPositions: StateFlow<Map<String, ErdPoint>> get() = session.erdSavedPositions
    val databaseProperties: StateFlow<DatabaseProperties?> get() = session.databaseProperties
    val integrityCheckResult: StateFlow<IntegrityCheckResult?> get() = session.integrityCheckResult
    val foreignKeyViolations: StateFlow<List<ForeignKeyViolation>?> get() = session.foreignKeyViolations
    val attachedDatabases: StateFlow<List<AttachedDatabaseInfo>> get() = session.attachedDatabases
    val isRunningMaintenance: StateFlow<Boolean> get() = session.isRunningMaintenance
    val maintenanceMessage: StateFlow<String?> get() = session.maintenanceMessage

    fun runSql(fullText: CharSequence, selectionStart: Int, selectionEnd: Int) =
        session.runSql(fullText, selectionStart, selectionEnd)

    fun runQuery(fullText: CharSequence, selectionStart: Int, selectionEnd: Int) =
        session.runQuery(fullText, selectionStart, selectionEnd)

    fun submitParameters(values: Map<String, SqlParameterValue>) = session.submitParameters(values)
    fun dismissParameterPrompt() = session.dismissParameterPrompt()

    fun cancelExecution() = session.cancelExecution()
    fun dismissResults() = session.dismissResults()

    fun createDatabaseFile(uri: Uri, displayName: String) {
        _connectionError.value = null
        viewModelScope.launch {
            documentMutex.withLock {
                val preSync = saveDocumentLocked(activeDocumentUri)
                if (preSync.isFailure) {
                    _connectionError.value = preSync.exceptionOrNull()?.message ?: "Failed to save current database changes."
                    return@launch
                }
                val resolver = getApplication<Application>().contentResolver
                runCatching {
                    resolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                    )
                }
                val mirror = mirrorFileForUri(uri)
                val sqlite = activeExecutor as? SqliteExecutor
                val expectedRevision = savedRevision.takeIf { activeDocumentUri != null }
                if (sqlite?.closeDatabaseAtRevision(expectedRevision) == false) {
                    _connectionError.value = "The current database changed while creating the file. Try again."
                    return@launch
                }
                session.cancelExecution()
                withContext(Dispatchers.IO) {
                    if (!mirrorsDir.exists()) mirrorsDir.mkdirs()
                    deleteSqliteFileAndSidecars(mirror)
                }
                activeDocumentUri = uri
                savedRevision = null
                ensureSqliteExecutor()
                session.openLocalFileBlocking(mirror, displayName)
                val syncRes = saveDocumentLocked(uri)
                if (syncRes.isFailure) {
                    _connectionError.value = syncRes.exceptionOrNull()?.message ?: "Failed to write new database file."
                    return@launch
                }
                recordRecent(uri, displayName)
            }
        }
    }

    fun openDatabaseFile(uri: Uri, displayName: String) {
        _connectionError.value = null
        viewModelScope.launch {
            documentMutex.withLock {
                val preSync = saveDocumentLocked(activeDocumentUri)
                if (preSync.isFailure) {
                    _connectionError.value = preSync.exceptionOrNull()?.message ?: "Failed to save current database changes."
                    return@launch
                }
                val resolver = getApplication<Application>().contentResolver
                runCatching {
                    resolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                    )
                }
                val mirror = mirrorFileForUri(uri)
                val tempMirror = File(mirrorsDir, "${mirror.name}.tmp-${System.nanoTime()}")
                val copyResult = withContext(Dispatchers.IO) {
                    runCatching {
                        if (!mirrorsDir.exists()) mirrorsDir.mkdirs()
                        resolver.openInputStream(uri)?.use { input ->
                            tempMirror.outputStream().use { output ->
                                input.copyTo(output)
                            }
                        } ?: error("Unable to read selected database file.")
                    }.onFailure {
                        tempMirror.delete()
                    }
                }
                if (copyResult.isFailure) {
                    _connectionError.value = copyResult.exceptionOrNull()?.message ?: "Failed to open database file."
                    return@launch
                }
                val sqlite = activeExecutor as? SqliteExecutor
                val expectedRevision = savedRevision.takeIf { activeDocumentUri != null }
                if (sqlite?.closeDatabaseAtRevision(expectedRevision) == false) {
                    withContext(Dispatchers.IO) { tempMirror.delete() }
                    _connectionError.value = "The current database changed while opening the file. Try again."
                    return@launch
                }
                session.cancelExecution()
                val replaceResult = withContext(Dispatchers.IO) {
                    runCatching {
                        deleteSqliteFileAndSidecars(mirror)
                        if (!tempMirror.renameTo(mirror)) {
                            tempMirror.inputStream().use { input ->
                                mirror.outputStream().use { output ->
                                    input.copyTo(output)
                                }
                            }
                            tempMirror.delete()
                        }
                    }.onFailure {
                        tempMirror.delete()
                    }
                }
                if (replaceResult.isFailure) {
                    activeDocumentUri = null
                    savedRevision = null
                    session.disconnect()
                    _connectionError.value = replaceResult.exceptionOrNull()?.message ?: "Failed to replace database mirror."
                    return@launch
                }
                activeDocumentUri = uri
                ensureSqliteExecutor()
                savedRevision = (activeExecutor as SqliteExecutor).mutationRevision
                session.openLocalFileBlocking(mirror, displayName)
                recordRecent(uri, displayName)
            }
        }
    }

    fun openRecentConnection(recent: RecentConnection) {
        if (recent.isRemote) {
            _pendingRemoteReconnect.value = recent
            return
        }
        val uri = runCatching { Uri.parse(recent.uriString) }.getOrNull()
        if (uri == null) {
            _connectionError.value = "Invalid connection URI for '${recent.displayName}'."
            return
        }
        openDatabaseFile(uri, recent.displayName)
    }

    fun clearPendingRemoteReconnect() {
        _pendingRemoteReconnect.value = null
    }

    fun clearRemoteTestResult() {
        _remoteTestResult.value = null
    }

    fun testRemoteConnection(config: ConnectionConfig.Remote) {
        val driver = driverRegistry.get(config.engineId)
        if (driver == null) {
            _remoteTestResult.value = Result.failure(IllegalArgumentException("Unsupported engine '${config.engineId}'."))
            return
        }
        _remoteTestResult.value = null
        _isTestingRemoteConnection.value = true
        viewModelScope.launch {
            val candidate = driver.createExecutor() as? ConnectionTestProvider
            _remoteTestResult.value = if (candidate == null) {
                Result.failure(IllegalStateException("${driver.engine.displayName} does not support connection testing."))
            } else {
                candidate.testConnection(config)
            }
            _isTestingRemoteConnection.value = false
        }
    }

    fun connectRemote(
        config: ConnectionConfig.Remote,
        onConnected: (() -> Unit)? = null,
    ) {
        val driver = driverRegistry.get(config.engineId)
        if (driver == null) {
            _connectionError.value = "Unsupported database engine '${config.engineId}'."
            return
        }
        _connectionError.value = null
        _isConnectingRemote.value = true
        viewModelScope.launch {
            val candidate = driver.createExecutor()
            val openRes = runCatching {
                candidate.open(config)
            }
            if (openRes.isFailure) {
                runCatching { candidate.close() }
                _isConnectingRemote.value = false
                _connectionError.value = openRes.exceptionOrNull()?.message
                    ?: "Failed to connect to ${driver.engine.displayName}."
                return@launch
            }

            syncActiveDatabaseToFileInternal()
            activeDocumentUri = null
            activeExecutor = candidate
            session.adoptOpenedExecutor(candidate)
            recordRemoteRecent(config, openRes.getOrThrow().displayName)
            _isConnectingRemote.value = false
            _pendingRemoteReconnect.value = null
            onConnected?.invoke()
        }
    }

    private suspend fun ensureSqliteExecutor() {
        if (activeExecutor.engine.id == "sqlite") return
        val sqliteExec = driverRegistry.get("sqlite")!!.createExecutor()
        activeExecutor = sqliteExec
        session.switchExecutor(sqliteExec)
    }

    private suspend fun recordRemoteRecent(
        config: ConnectionConfig.Remote,
        displayName: String,
    ) {
        val canonicalId = "${config.engineId}://${config.username}@${config.host.trim()}:${config.port}/${config.database.trim()}"
        val entry = RecentConnection(
            id = canonicalId,
            displayName = displayName,
            uriString = canonicalId,
            engineId = config.engineId,
            lastOpenedMillis = System.currentTimeMillis(),
            isRemote = true,
            host = config.host.trim(),
            port = config.port,
            databaseName = config.database.trim(),
            username = config.username,
            tlsMode = config.tlsMode.name,
        )
        _recentConnections.value = recentConnectionsRepo.record(entry)
    }

    fun removeRecentConnection(id: String) {
        viewModelScope.launch {
            _recentConnections.value = recentConnectionsRepo.remove(id)
        }
    }

    fun openInMemory() {
        _connectionError.value = null
        viewModelScope.launch {
            syncActiveDatabaseToFileInternal()
            activeDocumentUri = null
            ensureSqliteExecutor()
            session.openInMemory()
        }
    }

    fun disconnect() {
        viewModelScope.launch {
            syncActiveDatabaseToFileInternal()
            activeDocumentUri = null
            session.disconnect()
        }
    }

    fun syncActiveDatabaseToFile() {
        val uri = activeDocumentUri ?: return
        viewModelScope.launch {
            syncActiveDatabaseToFileInternal(uri)
        }
    }

    fun clearConnectionError() {
        _connectionError.value = null
    }

    private suspend fun syncActiveDatabaseToFileInternal(targetUri: Uri? = activeDocumentUri): Result<Unit> =
        documentMutex.withLock { saveDocumentLocked(targetUri) }

    private suspend fun saveDocumentLocked(uri: Uri?): Result<Unit> {
        if (uri == null || uri != activeDocumentUri) return Result.success(Unit)
        val sqlite = activeExecutor as? SqliteExecutor ?: return Result.success(Unit)
        if (savedRevision == sqlite.mutationRevision) return Result.success(Unit)

        val snapshot = sqlite.checkpointAndReadSnapshot().getOrElse { return Result.failure(it) }
        val resolver = getApplication<Application>().contentResolver
        return withContext(Dispatchers.IO) {
            runCatching {
                resolver.openOutputStream(uri, "wt")?.use { out ->
                    out.write(snapshot.bytes)
                    out.flush()
                } ?: error("Unable to write to database file.")
            }
        }.onSuccess {
            // The mirror may have advanced while the provider was writing.
            savedRevision = snapshot.revision
        }
    }

    private suspend fun recordRecent(uri: Uri, displayName: String) {
        val entry = RecentConnection(
            id = UUID.randomUUID().toString(),
            displayName = cleanDatabaseDisplayName(displayName),
            uriString = uri.toString(),
            engineId = engine.id,
            lastOpenedMillis = System.currentTimeMillis(),
        )
        _recentConnections.value = recentConnectionsRepo.record(entry)
    }

    private fun deleteSqliteFileAndSidecars(file: File) {
        if (file.exists()) file.delete()
        val wal = File("${file.path}-wal")
        if (wal.exists()) wal.delete()
        val shm = File("${file.path}-shm")
        if (shm.exists()) shm.delete()
    }

    private fun mirrorFileForUri(uri: Uri): File {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(uri.toString().toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
            .take(24)
        return File(mirrorsDir, "db_$digest.db")
    }

    fun refreshSchema() = session.refreshSchema()
    fun inspectObject(obj: DatabaseObject) = session.inspectObject(obj)
    fun clearObjectDetails() = session.clearObjectDetails()
    fun openDataBrowser(obj: DatabaseObject, page: Int = 0) = session.openDataBrowser(obj, page)
    fun closeDataBrowser() = session.closeDataBrowser()
    fun insertRecord(obj: DatabaseObject, values: Map<String, DataValue>) = session.insertRecord(obj, values)
    fun updateRecord(obj: DatabaseObject, key: RecordKey, updates: Map<String, DataValue>) =
        session.updateRecord(obj, key, updates)
    fun deleteRecord(obj: DatabaseObject, key: RecordKey) = session.deleteRecord(obj, key)
    fun clearDataError() = session.clearDataError()
    fun clearSchemaError() = session.clearSchemaError()
    fun saveQuery(title: String, sql: String, scopeToConnection: Boolean) =
        session.saveQuery(title, sql, scopeToConnection)
    fun deleteSavedQuery(id: String) = session.deleteSavedQuery(id)
    fun deleteHistoryEntry(id: String) = session.deleteHistoryEntry(id)
    fun clearHistory() = session.clearHistory()
    suspend fun exportObjectData(obj: DatabaseObject, format: DataExchangeFormat): Result<String> =
        session.exportObjectData(obj, format)
    fun importObjectData(
        obj: DatabaseObject,
        format: DataExchangeFormat,
        content: String,
        atomicity: ImportAtomicityPolicy = ImportAtomicityPolicy.ATOMIC,
        csvOptions: CsvImportOptions = CsvImportOptions(),
    ) = session.importObjectData(obj, format, content, atomicity, csvOptions)
    fun clearImportResult() = session.clearImportResult()
    fun loadSchemaDiagram() = session.loadSchemaDiagram()
    fun saveErdPositions(positions: Map<String, ErdPoint>) = session.saveErdPositions(positions)
    fun resetErdLayout() = session.resetErdLayout()
    fun createIndex(request: CreateIndexRequest) = session.createIndex(request)
    fun dropIndex(indexName: String) = session.dropIndex(indexName)
    fun loadMaintenanceTools() = session.loadMaintenanceTools()
    fun runIntegrityCheck() = session.runIntegrityCheck()
    fun runForeignKeyCheck() = session.runForeignKeyCheck()
    fun runVacuum() = session.runVacuum()
    fun runAnalyze() = session.runAnalyze()
    fun runReindex() = session.runReindex()
    fun detachDatabase(alias: String) = session.detachDatabase(alias)
    fun clearMaintenanceStatus() = session.clearMaintenanceStatus()

    suspend fun backupActiveDatabaseBytes(): Result<ByteArray> {
        val sqlite = activeExecutor as? SqliteExecutor
            ?: return Result.failure(IllegalStateException("Backup is only supported for SQLite."))
        return sqlite.checkpointAndReadBytes()
    }

    fun restoreDatabaseFromUri(uri: Uri) {
        val active = activeConnection.value ?: return
        if (active.isInMemory) {
            _connectionError.value = "Cannot restore over an in-memory database; open or create a .db file first."
            return
        }
        val sqlite = activeExecutor as? SqliteExecutor ?: return
        _connectionError.value = null
        viewModelScope.launch {
            val resolver = getApplication<Application>().contentResolver
            val bytesResult = withContext(Dispatchers.IO) {
                runCatching {
                    resolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: error("Unable to read backup file.")
                }
            }
            val bytes = bytesResult.getOrElse { err ->
                _connectionError.value = err.message ?: "Restore failed."
                return@launch
            }
            val restoreResult = sqlite.restoreFromBytes(bytes, active.displayName)
            restoreResult.onFailure { err ->
                _connectionError.value = err.message ?: "Restore failed."
            }.onSuccess {
                val syncResult = syncActiveDatabaseToFileInternal()
                session.refreshSchema()
                session.loadMaintenanceTools()
                syncResult.onFailure { err ->
                    _connectionError.value = err.message
                        ?.let { "Database restored locally, but syncing to the external file failed: $it" }
                        ?: "Database restored locally, but syncing to the external file failed."
                }
            }
        }
    }

    fun attachDatabaseFromUri(uri: Uri, alias: String) {
        viewModelScope.launch {
            val resolver = getApplication<Application>().contentResolver
            val attachMirror = File(mirrorsDir, "attach_${alias.replace(Regex("[^A-Za-z0-9_]"), "_")}.db")
            val copyResult = withContext(Dispatchers.IO) {
                runCatching {
                    if (!mirrorsDir.exists()) mirrorsDir.mkdirs()
                    resolver.openInputStream(uri)?.use { input ->
                        attachMirror.outputStream().use { output ->
                            input.copyTo(output)
                        }
                    } ?: error("Unable to read attached database file.")
                }
            }
            if (copyResult.isFailure) {
                _connectionError.value = copyResult.exceptionOrNull()?.message ?: "Attach failed."
                return@launch
            }
            session.attachDatabaseFile(attachMirror, alias)
        }
    }

    override fun onCleared() {
        session.cancelExecution()
        val closePool = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "mind-db-cleanup").apply { isDaemon = true }
        }
        closePool.execute {
            try {
                runBlocking {
                    syncActiveDatabaseToFileInternal()
                    session.close()
                }
            } finally {
                closePool.shutdown()
            }
        }
        super.onCleared()
    }
}
