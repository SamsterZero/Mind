package com.mysteriouszero.mind.feature.database.ui

import com.mysteriouszero.mind.feature.database.domain.ConnectionConfig
import com.mysteriouszero.mind.feature.database.domain.DataValue
import com.mysteriouszero.mind.feature.database.domain.DatabaseCapabilities
import com.mysteriouszero.mind.feature.database.domain.DatabaseConnectionInfo
import com.mysteriouszero.mind.feature.database.domain.DatabaseDataProvider
import com.mysteriouszero.mind.feature.database.domain.DatabaseEngine
import com.mysteriouszero.mind.feature.database.domain.DatabaseExecutor
import com.mysteriouszero.mind.feature.database.domain.DatabaseMetadataProvider
import com.mysteriouszero.mind.feature.database.domain.DatabaseObject
import com.mysteriouszero.mind.feature.database.domain.DatabaseObjectDetails
import com.mysteriouszero.mind.feature.database.domain.ObjectDataPage
import com.mysteriouszero.mind.feature.database.domain.QueryExecutionSummary
import com.mysteriouszero.mind.feature.database.domain.QueryResult
import com.mysteriouszero.mind.feature.database.domain.RecordKey
import com.mysteriouszero.mind.feature.database.domain.SqlExecutor
import com.mysteriouszero.mind.feature.database.domain.SqlParameterValue
import com.mysteriouszero.mind.feature.database.domain.SqlStatementSplitter
import java.io.File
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
    private val executor: DatabaseExecutor,
    private val databasesDir: File,
    private val scope: CoroutineScope,
    autoConnectDefault: Boolean = true,
) {
    val activeConnection: StateFlow<DatabaseConnectionInfo?> = executor.activeConnection
    val engine: DatabaseEngine = executor.engine
    val capabilities: DatabaseCapabilities = executor.capabilities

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
        if (autoConnectDefault) {
            scope.launch {
                openDatabase("mind_playground.db")
            }
        }
    }

    fun refreshDatabaseList() {
        val files = databasesDir.listFiles { file ->
            file.isFile && (file.name.endsWith(".db") || file.name.endsWith(".sqlite"))
        }?.map { it.name }?.sorted().orEmpty()
        _availableDatabases.value = files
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
            _schemaObjects.value = provider.listObjects()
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
    ) {
        val minOff = minOf(selectionStart, selectionEnd).coerceIn(0, fullText.length)
        val maxOff = maxOf(selectionStart, selectionEnd).coerceIn(0, fullText.length)
        val sqlToRun = if (maxOff > minOff) {
            fullText.subSequence(minOff, maxOff).toString()
        } else {
            fullText.toString()
        }

        if (parameters.isEmpty() && executor.capabilities.supportsParameters) {
            val requiredParams = SqlStatementSplitter.extractParameterNames(sqlToRun)
            if (requiredParams.isNotEmpty()) {
                _pendingParameters.value = PendingParameterRequest(
                    sql = sqlToRun,
                    parameterNames = requiredParams,
                )
                return
            }
        }

        executePreparedSql(sqlToRun, parameters)
    }

    fun submitParameters(values: Map<String, SqlParameterValue>) {
        val pending = _pendingParameters.value ?: return
        _pendingParameters.value = null
        executePreparedSql(pending.sql, values)
    }

    fun dismissParameterPrompt() {
        _pendingParameters.value = null
    }

    private fun executePreparedSql(
        sqlToRun: String,
        parameters: Map<String, SqlParameterValue>,
    ) {
        val sqlExecutor = executor as? SqlExecutor
        if (sqlExecutor == null) {
            _isResultsVisible.value = true
            _executionSummary.value = QueryExecutionSummary(
                results = listOf(
                    QueryResult.Error(
                        message = "Engine '${engine.displayName}' does not support SQL script execution.",
                        statementSql = sqlToRun,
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
                val summary = sqlExecutor.executeScript(
                    sql = sqlToRun,
                    parameters = parameters,
                    onCancelHook = { hook ->
                        if (gen == executionGeneration.get()) {
                            cancelHook = hook
                        } else {
                            hook()
                        }
                    },
                )
                if (gen == executionGeneration.get()) {
                    _executionSummary.value = summary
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

    suspend fun close() {
        cancelExecution()
        executor.close()
    }
}
