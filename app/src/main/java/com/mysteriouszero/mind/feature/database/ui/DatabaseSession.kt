package com.mysteriouszero.mind.feature.database.ui

import com.mysteriouszero.mind.feature.database.data.ErdLayoutRepository
import com.mysteriouszero.mind.feature.database.data.QueryLibraryRepository
import com.mysteriouszero.mind.database.api.AttachedDatabaseInfo
import com.mysteriouszero.mind.database.api.CellValue
import com.mysteriouszero.mind.database.api.CommandExecutor
import com.mysteriouszero.mind.database.api.ConnectionConfig
import com.mysteriouszero.mind.database.api.CreateIndexRequest
import com.mysteriouszero.mind.database.common.CsvImportOptions
import com.mysteriouszero.mind.database.common.DataExchange
import com.mysteriouszero.mind.database.common.DataExchangeFormat
import com.mysteriouszero.mind.database.api.DataImportResult
import com.mysteriouszero.mind.database.api.DataValue
import com.mysteriouszero.mind.database.api.DatabaseCapabilities
import com.mysteriouszero.mind.database.api.DatabaseConnectionInfo
import com.mysteriouszero.mind.database.api.DatabaseDataProvider
import com.mysteriouszero.mind.database.api.DatabaseDiagramProvider
import com.mysteriouszero.mind.database.api.DatabaseEngine
import com.mysteriouszero.mind.database.api.DatabaseExecutor
import com.mysteriouszero.mind.database.api.DatabaseIndexInfo
import com.mysteriouszero.mind.database.api.DatabaseIndexManager
import com.mysteriouszero.mind.database.api.DatabaseIndexProvider
import com.mysteriouszero.mind.database.api.DatabaseMaintenanceProvider
import com.mysteriouszero.mind.database.api.DatabaseMetadataProvider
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
import com.mysteriouszero.mind.database.api.QueryResult
import com.mysteriouszero.mind.database.api.RecordKey
import com.mysteriouszero.mind.feature.database.domain.SavedQuery
import com.mysteriouszero.mind.database.api.SchemaDiagram
import com.mysteriouszero.mind.database.common.SqlDialect
import com.mysteriouszero.mind.database.api.SqlExecutor
import com.mysteriouszero.mind.database.api.SqlParameterValue
import com.mysteriouszero.mind.database.common.SqlStatementSplitter
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Coordinates database connection lifecycle, capability-driven schema/data browsing,
 * and optional SQL execution independently of the text editor core.
 */
class DatabaseSession(
    private var executor: DatabaseExecutor,
    private val databasesDir: File,
    private val scope: CoroutineScope,
    private val queryLibraryRepository: QueryLibraryRepository? = null,
    private val erdLayoutRepository: ErdLayoutRepository? = null,
    autoConnectDefault: Boolean = false,
    private val onDatabaseMutated: (() -> Unit)? = null,
) {
    private val _activeConnection = MutableStateFlow(executor.activeConnection.value)
    val activeConnection: StateFlow<DatabaseConnectionInfo?> = _activeConnection.asStateFlow()

    private val _engineFlow = MutableStateFlow(executor.engine)
    val engineFlow: StateFlow<DatabaseEngine> = _engineFlow.asStateFlow()

    private val _capabilitiesFlow = MutableStateFlow(executor.capabilities)
    val capabilitiesFlow: StateFlow<DatabaseCapabilities> = _capabilitiesFlow.asStateFlow()

    val engine: DatabaseEngine get() = executor.engine
    val capabilities: DatabaseCapabilities get() = executor.capabilities

    private var connectionCollectJob: Job? = null

    private val _availableDatabases = MutableStateFlow<List<String>>(emptyList())
    val availableDatabases: StateFlow<List<String>> = _availableDatabases.asStateFlow()

    private val _schemaObjects = MutableStateFlow<List<DatabaseObject>>(emptyList())
    val schemaObjects: StateFlow<List<DatabaseObject>> = _schemaObjects.asStateFlow()

    private val _isLoadingSchema = MutableStateFlow(false)
    val isLoadingSchema: StateFlow<Boolean> = _isLoadingSchema.asStateFlow()

    private val _selectedObjectDetails = MutableStateFlow<DatabaseObjectDetails?>(null)
    val selectedObjectDetails: StateFlow<DatabaseObjectDetails?> = _selectedObjectDetails.asStateFlow()

    private val _browsingPage = MutableStateFlow<ObjectDataPage?>(null)
    val browsingPage: StateFlow<ObjectDataPage?> = _browsingPage.asStateFlow()

    private val _isLoadingData = MutableStateFlow(false)
    val isLoadingData: StateFlow<Boolean> = _isLoadingData.asStateFlow()

    private val _dataOperationError = MutableStateFlow<String?>(null)
    val dataOperationError: StateFlow<String?> = _dataOperationError.asStateFlow()

    private val _schemaError = MutableStateFlow<String?>(null)
    val schemaError: StateFlow<String?> = _schemaError.asStateFlow()

    private val _schemaColumnsByObject = MutableStateFlow<Map<String, List<String>>>(emptyMap())
    val schemaColumnsByObject: StateFlow<Map<String, List<String>>> = _schemaColumnsByObject.asStateFlow()

    private val _queryHistory = MutableStateFlow<List<QueryHistoryEntry>>(emptyList())
    val queryHistory: StateFlow<List<QueryHistoryEntry>> = _queryHistory.asStateFlow()

    private val _savedQueries = MutableStateFlow<List<SavedQuery>>(emptyList())
    val savedQueries: StateFlow<List<SavedQuery>> = _savedQueries.asStateFlow()

    private val _isImportingData = MutableStateFlow(false)
    val isImportingData: StateFlow<Boolean> = _isImportingData.asStateFlow()

    private val _lastImportResult = MutableStateFlow<DataImportResult?>(null)
    val lastImportResult: StateFlow<DataImportResult?> = _lastImportResult.asStateFlow()

    private val _indexes = MutableStateFlow<List<DatabaseIndexInfo>>(emptyList())
    val indexes: StateFlow<List<DatabaseIndexInfo>> = _indexes.asStateFlow()

    private val _schemaDiagram = MutableStateFlow<SchemaDiagram?>(null)
    val schemaDiagram: StateFlow<SchemaDiagram?> = _schemaDiagram.asStateFlow()

    private val _isLoadingDiagram = MutableStateFlow(false)
    val isLoadingDiagram: StateFlow<Boolean> = _isLoadingDiagram.asStateFlow()

    private val _erdSavedPositions = MutableStateFlow<Map<String, ErdPoint>>(emptyMap())
    val erdSavedPositions: StateFlow<Map<String, ErdPoint>> = _erdSavedPositions.asStateFlow()

    private val _databaseProperties = MutableStateFlow<DatabaseProperties?>(null)
    val databaseProperties: StateFlow<DatabaseProperties?> = _databaseProperties.asStateFlow()

    private val _integrityCheckResult = MutableStateFlow<IntegrityCheckResult?>(null)
    val integrityCheckResult: StateFlow<IntegrityCheckResult?> = _integrityCheckResult.asStateFlow()

    private val _foreignKeyViolations = MutableStateFlow<List<ForeignKeyViolation>?>(null)
    val foreignKeyViolations: StateFlow<List<ForeignKeyViolation>?> = _foreignKeyViolations.asStateFlow()

    private val _attachedDatabases = MutableStateFlow<List<AttachedDatabaseInfo>>(emptyList())
    val attachedDatabases: StateFlow<List<AttachedDatabaseInfo>> = _attachedDatabases.asStateFlow()

    private val _isRunningMaintenance = MutableStateFlow(false)
    val isRunningMaintenance: StateFlow<Boolean> = _isRunningMaintenance.asStateFlow()

    private val _maintenanceMessage = MutableStateFlow<String?>(null)
    val maintenanceMessage: StateFlow<String?> = _maintenanceMessage.asStateFlow()

    private val _isExecuting = MutableStateFlow(false)
    val isExecuting: StateFlow<Boolean> = _isExecuting.asStateFlow()

    private val _isResultsVisible = MutableStateFlow(false)
    val isResultsVisible: StateFlow<Boolean> = _isResultsVisible.asStateFlow()

    data class PendingParameterRequest(
        val sql: String,
        val parameterNames: List<String>,
    )

    private val _executionSummary = MutableStateFlow<QueryExecutionSummary?>(null)
    val executionSummary: StateFlow<QueryExecutionSummary?> = _executionSummary.asStateFlow()

    private val _pendingParameters = MutableStateFlow<PendingParameterRequest?>(null)
    val pendingParameters: StateFlow<PendingParameterRequest?> = _pendingParameters.asStateFlow()

    private var activeJob: Job? = null
    private val executionGeneration = AtomicLong(0L)
    @Volatile
    private var cancelHook: (() -> Unit)? = null

    init {
        bindExecutorConnectionFlow()
        if (queryLibraryRepository != null) {
            scope.launch {
                _queryHistory.value = queryLibraryRepository.loadHistory()
                _savedQueries.value = queryLibraryRepository.loadSavedQueries()
            }
        }
        if (autoConnectDefault) {
            scope.launch {
                openDatabase("mind_playground.db")
            }
        }
    }

    private fun bindExecutorConnectionFlow() {
        connectionCollectJob?.cancel()
        _activeConnection.value = executor.activeConnection.value
        _engineFlow.value = executor.engine
        _capabilitiesFlow.value = executor.capabilities
        connectionCollectJob = scope.launch {
            executor.activeConnection.collect { info ->
                _activeConnection.value = info
            }
        }
    }

    suspend fun switchExecutor(newExecutor: DatabaseExecutor) {
        if (newExecutor === executor) return
        disconnect()
        executor = newExecutor
        bindExecutorConnectionFlow()
    }

    suspend fun adoptOpenedExecutor(openedExecutor: DatabaseExecutor) {
        if (openedExecutor !== executor) {
            disconnect()
            executor = openedExecutor
            bindExecutorConnectionFlow()
        }
        refreshSchemaInternal()
    }

    fun refreshDatabaseList() {
        val files = databasesDir.listFiles { file ->
            file.isFile && (file.name.endsWith(".db") || file.name.endsWith(".sqlite"))
        }?.map { it.name }?.sorted().orEmpty()
        _availableDatabases.value = files
    }

    fun openLocalFile(
        file: File,
        displayNameOverride: String? = null,
    ) {
        cancelExecution()
        _selectedObjectDetails.value = null
        _browsingPage.value = null
        _schemaError.value = null
        _dataOperationError.value = null
        scope.launch {
            try {
                executor.open(
                    ConnectionConfig.LocalFile(
                        engineId = engine.id,
                        file = file,
                        displayNameOverride = displayNameOverride,
                    ),
                )
                refreshSchemaInternal()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _schemaError.value = e.message ?: "Failed to open database '${displayNameOverride ?: file.name}'."
            }
        }
    }

    suspend fun openLocalFileBlocking(
        file: File,
        displayNameOverride: String? = null,
    ) {
        cancelExecution()
        _selectedObjectDetails.value = null
        _browsingPage.value = null
        _schemaError.value = null
        _dataOperationError.value = null
        executor.open(
            ConnectionConfig.LocalFile(
                engineId = engine.id,
                file = file,
                displayNameOverride = displayNameOverride,
            ),
        )
        refreshSchemaInternal()
    }

    fun openDatabase(rawName: String) {
        val clean = rawName.trim().replace(Regex("[^A-Za-z0-9._-]"), "_")
        if (clean.isEmpty()) return
        val fileName = if (clean.endsWith(".db") || clean.endsWith(".sqlite")) clean else "$clean.db"
        cancelExecution()
        _selectedObjectDetails.value = null
        _browsingPage.value = null
        _schemaError.value = null
        _dataOperationError.value = null
        scope.launch {
            try {
                executor.open(ConnectionConfig.LocalFile(engine.id, File(databasesDir, fileName)))
                refreshDatabaseList()
                refreshSchemaInternal()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _schemaError.value = e.message ?: "Failed to open database '$fileName'."
            }
        }
    }

    fun openInMemory() {
        cancelExecution()
        _selectedObjectDetails.value = null
        _browsingPage.value = null
        _schemaError.value = null
        _dataOperationError.value = null
        scope.launch {
            try {
                executor.open(ConnectionConfig.InMemory(engine.id, ":memory:"))
                refreshDatabaseList()
                refreshSchemaInternal()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _schemaError.value = e.message ?: "Failed to open in-memory database."
            }
        }
    }

    fun deleteDatabase(fileName: String) {
        val target = File(databasesDir, fileName)
        if (!target.exists()) return
        val isCurrent = activeConnection.value?.path == target.absolutePath
        if (isCurrent) {
            cancelExecution()
            _selectedObjectDetails.value = null
            _browsingPage.value = null
            _schemaError.value = null
            _dataOperationError.value = null
            scope.launch {
                try {
                    executor.close()
                    target.delete()
                    refreshDatabaseList()
                    val next = _availableDatabases.value.firstOrNull()
                    if (next != null) {
                        executor.open(ConnectionConfig.LocalFile(engine.id, File(databasesDir, next)))
                    } else {
                        executor.open(ConnectionConfig.InMemory(engine.id, ":memory:"))
                    }
                    refreshSchemaInternal()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _schemaError.value = e.message ?: "Failed to delete database '$fileName'."
                }
            }
        } else {
            target.delete()
            refreshDatabaseList()
        }
    }

    fun refreshSchema() {
        scope.launch {
            refreshSchemaInternal()
        }
    }

    private suspend fun refreshSchemaInternal() {
        if (!capabilities.supportsSchemaInspection) {
            _schemaObjects.value = emptyList()
            _schemaError.value = null
            return
        }
        val provider = executor as? DatabaseMetadataProvider ?: return
        _isLoadingSchema.value = true
        _schemaError.value = null
        try {
            val objects = provider.listObjects()
            _schemaObjects.value = objects
            val columnsMap = LinkedHashMap<String, List<String>>(objects.size)
            for (obj in objects) {
                val details = runCatching { provider.describeObject(obj) }.getOrNull()
                if (details != null) {
                    columnsMap[obj.name] = details.fields.map { it.name }
                }
            }
            _schemaColumnsByObject.value = columnsMap
            if (capabilities.supportsIndexInspection) {
                val indexProvider = executor as? DatabaseIndexProvider
                _indexes.value = indexProvider?.listIndexes().orEmpty()
            } else {
                _indexes.value = emptyList()
            }
            if (_schemaDiagram.value != null && capabilities.supportsSchemaDiagram) {
                val diagramProvider = executor as? DatabaseDiagramProvider
                if (diagramProvider != null) {
                    _schemaDiagram.value = runCatching { diagramProvider.loadSchemaDiagram() }.getOrNull()
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _schemaError.value = e.message ?: "Failed to load schema objects."
        } finally {
            _isLoadingSchema.value = false
        }
    }

    fun inspectObject(obj: DatabaseObject) {
        if (!capabilities.supportsSchemaInspection) return
        val provider = executor as? DatabaseMetadataProvider ?: return
        _schemaError.value = null
        scope.launch {
            try {
                _selectedObjectDetails.value = provider.describeObject(obj)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _schemaError.value = e.message ?: "Failed to inspect '${obj.name}'."
            }
        }
    }

    fun clearObjectDetails() {
        _selectedObjectDetails.value = null
    }

    fun clearSchemaError() {
        _schemaError.value = null
    }

    fun openDataBrowser(obj: DatabaseObject, page: Int = 0) {
        if (!capabilities.supportsDataBrowsing) return
        val provider = executor as? DatabaseDataProvider ?: return
        _dataOperationError.value = null
        _isLoadingData.value = true
        scope.launch {
            try {
                _browsingPage.value = provider.browseObject(obj, page = page)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _dataOperationError.value = e.message ?: "Failed to browse '${obj.name}'."
            } finally {
                _isLoadingData.value = false
            }
        }
    }

    fun closeDataBrowser() {
        _browsingPage.value = null
        _dataOperationError.value = null
    }

    fun insertRecord(obj: DatabaseObject, values: Map<String, DataValue>) {
        if (!capabilities.supportsDataMutation) return
        val provider = executor as? DatabaseDataProvider ?: return
        scope.launch {
            try {
                val result = provider.insertRecord(obj, values)
                result.onFailure { _dataOperationError.value = it.message ?: "Insert failed" }
                result.onSuccess {
                    _dataOperationError.value = null
                    val currentPage = _browsingPage.value?.page ?: 0
                    _browsingPage.value = provider.browseObject(obj, page = currentPage)
                    refreshSchemaInternal()
                    onDatabaseMutated?.invoke()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _dataOperationError.value = e.message ?: "Insert failed"
            }
        }
    }

    fun updateRecord(obj: DatabaseObject, key: RecordKey, updates: Map<String, DataValue>) {
        if (!capabilities.supportsDataMutation) return
        val provider = executor as? DatabaseDataProvider ?: return
        scope.launch {
            try {
                val result = provider.updateRecord(obj, key, updates)
                result.onFailure { _dataOperationError.value = it.message ?: "Update failed" }
                result.onSuccess {
                    onDatabaseMutated?.invoke()
                    _dataOperationError.value = null
                    val currentPage = _browsingPage.value?.page ?: 0
                    _browsingPage.value = provider.browseObject(obj, page = currentPage)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _dataOperationError.value = e.message ?: "Update failed"
            }
        }
    }

    fun deleteRecord(obj: DatabaseObject, key: RecordKey) {
        if (!capabilities.supportsDataMutation) return
        val provider = executor as? DatabaseDataProvider ?: return
        scope.launch {
            try {
                val result = provider.deleteRecord(obj, key)
                result.onFailure { _dataOperationError.value = it.message ?: "Delete failed" }
                result.onSuccess {
                    _dataOperationError.value = null
                    val currentPage = _browsingPage.value?.page ?: 0
                    _browsingPage.value = provider.browseObject(obj, page = currentPage)
                    refreshSchemaInternal()
                    onDatabaseMutated?.invoke()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _dataOperationError.value = e.message ?: "Delete failed"
            }
        }
    }

    fun clearDataError() {
        _dataOperationError.value = null
    }

    fun runSql(
        fullText: CharSequence,
        selectionStart: Int,
        selectionEnd: Int,
        parameters: Map<String, SqlParameterValue> = emptyMap(),
    ) = runQuery(fullText, selectionStart, selectionEnd, parameters)

    fun runQuery(
        fullText: CharSequence,
        selectionStart: Int,
        selectionEnd: Int,
        parameters: Map<String, SqlParameterValue> = emptyMap(),
    ) {
        val minOff = minOf(selectionStart, selectionEnd).coerceIn(0, fullText.length)
        val maxOff = maxOf(selectionStart, selectionEnd).coerceIn(0, fullText.length)
        val queryToRun = if (maxOff > minOff) {
            fullText.subSequence(minOff, maxOff).toString()
        } else {
            fullText.toString()
        }

        if (executor is SqlExecutor && parameters.isEmpty() && executor.capabilities.supportsParameters) {
            val dialect = SqlDialect.fromEngineId(engine.id)
            val requiredParams = SqlStatementSplitter.extractParameterNames(queryToRun, dialect)
            if (requiredParams.isNotEmpty()) {
                _pendingParameters.value = PendingParameterRequest(
                    sql = queryToRun,
                    parameterNames = requiredParams,
                )
                return
            }
        }

        executePreparedQuery(queryToRun, parameters)
    }

    fun submitParameters(values: Map<String, SqlParameterValue>) {
        val pending = _pendingParameters.value ?: return
        _pendingParameters.value = null
        executePreparedQuery(pending.sql, values)
    }

    fun dismissParameterPrompt() {
        _pendingParameters.value = null
    }

    private fun executePreparedQuery(
        queryToRun: String,
        parameters: Map<String, SqlParameterValue>,
    ) {
        val activeExec = executor
        val sqlExecutor = activeExec as? SqlExecutor
        val commandExecutor = activeExec as? CommandExecutor
        if (sqlExecutor == null && commandExecutor == null) {
            _isResultsVisible.value = true
            _executionSummary.value = QueryExecutionSummary(
                results = listOf(
                    QueryResult.Error(
                        message = "Engine '${engine.displayName}' does not support SQL script execution or command execution.",
                        statementSql = queryToRun,
                        statementStartOffset = 0,
                        durationMs = 0L,
                    ),
                ),
                totalDurationMs = 0L,
            )
            return
        }

        cancelHook?.invoke()
        activeJob?.cancel()
        val gen = executionGeneration.incrementAndGet()
        _isExecuting.value = true
        _isResultsVisible.value = true

        activeJob = scope.launch {
            try {
                val hookInstaller: ((() -> Unit) -> Unit) = { hook ->
                    if (gen == executionGeneration.get()) {
                        cancelHook = hook
                    } else {
                        hook()
                    }
                }
                val summary = if (sqlExecutor != null) {
                    sqlExecutor.executeScript(
                        sql = queryToRun,
                        parameters = parameters,
                        onCancelHook = hookInstaller,
                    )
                } else {
                    commandExecutor!!.executeCommand(
                        command = queryToRun,
                        onCancelHook = hookInstaller,
                    )
                }
                if (executor === activeExec) onDatabaseMutated?.invoke()
                if (gen == executionGeneration.get()) {
                    _executionSummary.value = summary
                    recordQueryHistory(queryToRun, summary)
                    refreshSchemaInternal()
                }
            } finally {
                if (gen == executionGeneration.get()) {
                    cancelHook = null
                    _isExecuting.value = false
                }
            }
        }
    }

    fun cancelExecution() {
        executionGeneration.incrementAndGet()
        cancelHook?.invoke()
        cancelHook = null
        activeJob?.cancel()
        _isExecuting.value = false
    }

    fun dismissResults() {
        _isResultsVisible.value = false
    }

    fun showResults() {
        _isResultsVisible.value = true
    }

    fun saveQuery(
        title: String,
        sql: String,
        scopeToConnection: Boolean,
        overwriteExisting: Boolean = false,
    ) {
        val repo = queryLibraryRepository ?: return
        val cleanTitle = title.trim()
        val cleanSql = sql.trim()
        if (cleanTitle.isEmpty() || cleanSql.isEmpty()) return
        val now = System.currentTimeMillis()
        val scopedConnectionId = if (scopeToConnection) activeConnection.value?.id else null
        val scopedQueries = _savedQueries.value.filter {
            it.engineId == engine.id && it.connectionId == scopedConnectionId
        }
        val exactTitleMatch = scopedQueries.firstOrNull {
            it.title.equals(cleanTitle, ignoreCase = true)
        }
        val familyRegex = Regex("""^${Regex.escape(cleanTitle)}\s+\(\d+\)$""", RegexOption.IGNORE_CASE)
        val sameSqlMatch = if (overwriteExisting && exactTitleMatch != null) {
            null
        } else {
            exactTitleMatch?.takeIf { it.sql.trim() == cleanSql }
                ?: scopedQueries.firstOrNull {
                    it.sql.trim() == cleanSql &&
                        (it.title.equals(cleanTitle, ignoreCase = true) || familyRegex.matches(it.title))
                }
        }
        val targetExisting = when {
            overwriteExisting && exactTitleMatch != null -> exactTitleMatch
            sameSqlMatch != null -> sameSqlMatch
            else -> null
        }
        val resolvedTitle = when {
            targetExisting != null -> targetExisting.title
            exactTitleMatch == null -> cleanTitle
            else -> {
                var suffix = 2
                var candidate = "$cleanTitle ($suffix)"
                while (scopedQueries.any { it.title.equals(candidate, ignoreCase = true) }) {
                    suffix++
                    candidate = "$cleanTitle ($suffix)"
                }
                candidate
            }
        }
        val entry = SavedQuery(
            id = targetExisting?.id ?: UUID.randomUUID().toString(),
            title = resolvedTitle,
            sql = sql,
            engineId = engine.id,
            connectionId = scopedConnectionId,
            createdAtMillis = targetExisting?.createdAtMillis ?: now,
            updatedAtMillis = now,
        )
        scope.launch {
            _savedQueries.value = repo.saveQuery(entry)
        }
    }

    fun deleteSavedQuery(id: String) {
        val repo = queryLibraryRepository ?: return
        scope.launch {
            _savedQueries.value = repo.deleteSavedQuery(id)
        }
    }

    fun deleteHistoryEntry(id: String) {
        val repo = queryLibraryRepository ?: return
        scope.launch {
            _queryHistory.value = repo.deleteHistoryEntry(id)
        }
    }

    fun clearHistory() {
        val repo = queryLibraryRepository ?: return
        scope.launch {
            _queryHistory.value = repo.clearHistory()
        }
    }

    suspend fun exportObjectData(
        obj: DatabaseObject,
        format: DataExchangeFormat,
        maxRows: Int = 5000,
    ): Result<String> {
        if (!capabilities.supportsDataBrowsing) {
            return Result.failure(IllegalStateException("${engine.displayName} does not support data browsing"))
        }
        val provider = executor as? DatabaseDataProvider
            ?: return Result.failure(IllegalStateException("Data provider unavailable"))
        return runCatching {
            val allRows = ArrayList<List<CellValue>>()
            var columns: List<String> = emptyList()
            var page = 0
            val pageSize = 200
            while (allRows.size < maxRows) {
                val result = provider.browseObject(obj, page = page, pageSize = pageSize)
                if (columns.isEmpty()) {
                    columns = result.columns.map { it.name }
                }
                for (record in result.rows) {
                    if (allRows.size >= maxRows) break
                    allRows.add(record.values)
                }
                if (!result.hasMore || result.rows.isEmpty()) break
                page++
            }
            when (format) {
                DataExchangeFormat.CSV -> DataExchange.exportToCsv(columns, allRows)
                DataExchangeFormat.JSON -> DataExchange.exportToJson(columns, allRows)
            }
        }
    }

    fun importObjectData(
        obj: DatabaseObject,
        format: DataExchangeFormat,
        content: String,
        atomicity: ImportAtomicityPolicy = ImportAtomicityPolicy.ATOMIC,
        csvOptions: CsvImportOptions = CsvImportOptions(),
    ) {
        if (!capabilities.supportsDataMutation) {
            _dataOperationError.value = "${engine.displayName} does not support data mutation"
            return
        }
        if (atomicity == ImportAtomicityPolicy.ATOMIC && !capabilities.supportsAtomicBatchImport) {
            _dataOperationError.value = "Atomic batch import is not supported by ${engine.displayName}."
            return
        }
        val provider = executor as? DatabaseDataProvider ?: return
        val metadataProvider = executor as? DatabaseMetadataProvider
        _isImportingData.value = true
        _lastImportResult.value = null
        _dataOperationError.value = null
        scope.launch {
            try {
                val targetFields = metadataProvider?.describeObject(obj)?.fields.orEmpty()
                val parsed = when (format) {
                    DataExchangeFormat.CSV -> DataExchange.parseCsv(content, targetFields, csvOptions)
                    DataExchangeFormat.JSON -> DataExchange.parseJsonRecords(content, targetFields)
                }
                if (parsed.rows.isEmpty()) {
                    _lastImportResult.value = DataImportResult(
                        insertedCount = 0,
                        failedCount = 0,
                        errors = listOf("No rows found in ${format.label} input"),
                    )
                    return@launch
                }
                val result = provider.insertRecords(
                    obj = obj,
                    rows = parsed.rows.map { it.values },
                    atomicity = atomicity,
                )
                if (result.insertedCount > 0) onDatabaseMutated?.invoke()
                _lastImportResult.value = result
                val currentPage = _browsingPage.value?.page ?: 0
                if (_browsingPage.value?.obj == obj) {
                    _browsingPage.value = provider.browseObject(obj, page = currentPage)
                }
                refreshSchemaInternal()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _dataOperationError.value = e.message ?: "Import failed"
            } finally {
                _isImportingData.value = false
            }
        }
    }

    fun clearImportResult() {
        _lastImportResult.value = null
    }

    fun loadSchemaDiagram() {
        if (!capabilities.supportsSchemaDiagram) return
        val provider = executor as? DatabaseDiagramProvider ?: return
        _isLoadingDiagram.value = true
        _schemaError.value = null
        scope.launch {
            try {
                val connId = activeConnection.value?.id
                if (connId != null && erdLayoutRepository != null) {
                    _erdSavedPositions.value = erdLayoutRepository.loadPositions(connId)
                }
                _schemaDiagram.value = provider.loadSchemaDiagram()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _schemaError.value = e.message ?: "Failed to load ER diagram."
            } finally {
                _isLoadingDiagram.value = false
            }
        }
    }

    fun saveErdPositions(positions: Map<String, ErdPoint>) {
        _erdSavedPositions.value = positions
        val connId = activeConnection.value?.id ?: return
        val repo = erdLayoutRepository ?: return
        scope.launch {
            repo.savePositions(connId, positions)
        }
    }

    fun resetErdLayout() {
        _erdSavedPositions.value = emptyMap()
        val connId = activeConnection.value?.id ?: return
        val repo = erdLayoutRepository ?: return
        scope.launch {
            repo.clearPositions(connId)
        }
    }

    fun loadMaintenanceTools() {
        if (!capabilities.supportsMaintenance) return
        val provider = executor as? DatabaseMaintenanceProvider ?: return
        scope.launch {
            _databaseProperties.value = runCatching { provider.getDatabaseProperties() }.getOrNull()
            _attachedDatabases.value = runCatching { provider.listAttachedDatabases() }.getOrDefault(emptyList())
        }
    }

    fun runIntegrityCheck() {
        val provider = executor as? DatabaseMaintenanceProvider ?: return
        _isRunningMaintenance.value = true
        _maintenanceMessage.value = null
        scope.launch {
            try {
                _integrityCheckResult.value = provider.checkIntegrity()
            } catch (e: Exception) {
                _maintenanceMessage.value = e.message ?: "Integrity check failed."
            } finally {
                _isRunningMaintenance.value = false
            }
        }
    }

    fun runForeignKeyCheck() {
        val provider = executor as? DatabaseMaintenanceProvider ?: return
        _isRunningMaintenance.value = true
        _maintenanceMessage.value = null
        scope.launch {
            try {
                _foreignKeyViolations.value = provider.checkForeignKeys()
            } catch (e: Exception) {
                _maintenanceMessage.value = e.message ?: "Foreign key check failed."
            } finally {
                _isRunningMaintenance.value = false
            }
        }
    }

    fun runVacuum() = executeMaintenanceOp("VACUUM completed") { it.runVacuum() }
    fun runAnalyze() = executeMaintenanceOp("ANALYZE completed") { it.runAnalyze() }
    fun runReindex() = executeMaintenanceOp("REINDEX completed") { it.runReindex() }

    fun attachDatabaseFile(file: File, alias: String) {
        val provider = executor as? DatabaseMaintenanceProvider ?: return
        _isRunningMaintenance.value = true
        _maintenanceMessage.value = null
        scope.launch {
            try {
                val res = provider.attachDatabase(file, alias)
                res.onSuccess {
                    _maintenanceMessage.value = "Attached '$alias'"
                    _attachedDatabases.value = provider.listAttachedDatabases()
                }.onFailure {
                    _maintenanceMessage.value = it.message ?: "Attach failed."
                }
            } finally {
                _isRunningMaintenance.value = false
            }
        }
    }

    fun detachDatabase(alias: String) {
        val provider = executor as? DatabaseMaintenanceProvider ?: return
        _isRunningMaintenance.value = true
        _maintenanceMessage.value = null
        scope.launch {
            try {
                val res = provider.detachDatabase(alias)
                res.onSuccess {
                    _maintenanceMessage.value = "Detached '$alias'"
                    _attachedDatabases.value = provider.listAttachedDatabases()
                }.onFailure {
                    _maintenanceMessage.value = it.message ?: "Detach failed."
                }
            } finally {
                _isRunningMaintenance.value = false
            }
        }
    }

    fun clearMaintenanceStatus() {
        _maintenanceMessage.value = null
        _integrityCheckResult.value = null
        _foreignKeyViolations.value = null
    }

    private fun executeMaintenanceOp(
        successMessage: String,
        op: suspend (DatabaseMaintenanceProvider) -> Result<Unit>,
    ) {
        val provider = executor as? DatabaseMaintenanceProvider ?: return
        _isRunningMaintenance.value = true
        _maintenanceMessage.value = null
        scope.launch {
            try {
                val res = op(provider)
                res.onSuccess {
                    _maintenanceMessage.value = successMessage
                    _databaseProperties.value = runCatching { provider.getDatabaseProperties() }.getOrNull()
                    refreshSchemaInternal()
                    onDatabaseMutated?.invoke()
                }.onFailure {
                    _maintenanceMessage.value = it.message ?: "Maintenance operation failed."
                }
            } finally {
                _isRunningMaintenance.value = false
            }
        }
    }

    fun createIndex(request: CreateIndexRequest) {
        if (!capabilities.supportsIndexManagement) {
            _schemaError.value = "${engine.displayName} does not support index management."
            return
        }
        val manager = executor as? DatabaseIndexManager ?: return
        _schemaError.value = null
        scope.launch {
            try {
                val res = manager.createIndex(request.copy(ifNotExists = false))
                res.onFailure { _schemaError.value = it.message ?: "Failed to create index." }
                res.onSuccess {
                    refreshSchemaInternal()
                    onDatabaseMutated?.invoke()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _schemaError.value = e.message ?: "Failed to create index."
            }
        }
    }

    fun dropIndex(indexName: String) {
        if (!capabilities.supportsIndexManagement) {
            _schemaError.value = "${engine.displayName} does not support index management."
            return
        }
        val manager = executor as? DatabaseIndexManager ?: return
        _schemaError.value = null
        scope.launch {
            try {
                val res = manager.dropIndex(indexName, ifExists = true)
                res.onFailure { _schemaError.value = it.message ?: "Failed to drop index." }
                res.onSuccess {
                    refreshSchemaInternal()
                    onDatabaseMutated?.invoke()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _schemaError.value = e.message ?: "Failed to drop index."
            }
        }
    }

    private fun recordQueryHistory(sql: String, summary: QueryExecutionSummary) {
        val repo = queryLibraryRepository ?: return
        val trimmed = sql.trim()
        if (trimmed.isEmpty()) return
        val conn = activeConnection.value
        val primary = summary.primaryResult
        val summaryText = when (primary) {
            is QueryResult.Rows -> "${primary.rows.size}${if (primary.truncated) "+" else ""} row(s)"
            is QueryResult.Update -> primary.message
            is QueryResult.Error -> "Error: ${primary.message}"
            null -> "Executed"
        }
        val entry = QueryHistoryEntry(
            id = UUID.randomUUID().toString(),
            sql = trimmed,
            connectionId = conn?.id ?: "none",
            connectionName = conn?.displayName ?: "No DB",
            engineId = engine.id,
            executedAtMillis = System.currentTimeMillis(),
            durationMs = summary.totalDurationMs,
            succeeded = !summary.hasError,
            summaryText = summaryText,
        )
        scope.launch {
            _queryHistory.value = repo.recordHistory(entry)
        }
    }

    suspend fun disconnect() {
        cancelExecution()
        _selectedObjectDetails.value = null
        _browsingPage.value = null
        _schemaObjects.value = emptyList()
        _indexes.value = emptyList()
        _schemaDiagram.value = null
        _erdSavedPositions.value = emptyMap()
        _schemaError.value = null
        _dataOperationError.value = null
        executor.close()
    }

    suspend fun close() {
        cancelExecution()
        executor.close()
    }
}
