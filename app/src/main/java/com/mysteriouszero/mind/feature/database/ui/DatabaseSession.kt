package com.mysteriouszero.mind.feature.database.ui

import com.mysteriouszero.mind.feature.database.domain.DatabaseCapabilities
import com.mysteriouszero.mind.feature.database.domain.DatabaseConnectionInfo
import com.mysteriouszero.mind.feature.database.domain.DatabaseDataProvider
import com.mysteriouszero.mind.feature.database.domain.DatabaseEngine
import com.mysteriouszero.mind.feature.database.domain.DatabaseMetadataProvider
import com.mysteriouszero.mind.feature.database.domain.DatabaseObject
import com.mysteriouszero.mind.feature.database.domain.DatabaseObjectDetails
import com.mysteriouszero.mind.feature.database.domain.ObjectDataPage
import com.mysteriouszero.mind.feature.database.domain.QueryExecutionSummary
import com.mysteriouszero.mind.feature.database.domain.RecordKey
import com.mysteriouszero.mind.feature.database.domain.SqlExecutor
import com.mysteriouszero.mind.feature.database.domain.SqlParameterValue
import com.mysteriouszero.mind.feature.database.domain.SqlStatementSplitter
import java.io.File
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Coordinates SQL execution, cancellation, results visibility, and local SQLite database
 * selection independently of the text editor core.
 */
class DatabaseSession(
    private val sqlExecutor: SqlExecutor,
    private val databasesDir: File,
    private val scope: CoroutineScope,
    autoConnectDefault: Boolean = true,
) {
    val activeConnection: StateFlow<DatabaseConnectionInfo?> = sqlExecutor.activeConnection
    val engine: DatabaseEngine = sqlExecutor.engine
    val capabilities: DatabaseCapabilities = sqlExecutor.capabilities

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
        scope.launch {
            sqlExecutor.openOrCreateDatabase(File(databasesDir, fileName))
            refreshDatabaseList()
            refreshSchemaInternal()
        }
    }

    fun openInMemory() {
        cancelExecution()
        _selectedObjectDetails.value = null
        _browsingPage.value = null
        scope.launch {
            sqlExecutor.openInMemory(":memory:")
            refreshDatabaseList()
            refreshSchemaInternal()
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
            scope.launch {
                sqlExecutor.close()
                target.delete()
                refreshDatabaseList()
                val next = _availableDatabases.value.firstOrNull()
                if (next != null) {
                    sqlExecutor.openOrCreateDatabase(File(databasesDir, next))
                } else {
                    sqlExecutor.openInMemory(":memory:")
                }
                refreshSchemaInternal()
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
            return
        }
        val provider = sqlExecutor as? DatabaseMetadataProvider ?: return
        _isLoadingSchema.value = true
        try {
            _schemaObjects.value = provider.listObjects()
        } finally {
            _isLoadingSchema.value = false
        }
    }

    fun inspectObject(obj: DatabaseObject) {
        if (!capabilities.supportsSchemaInspection) return
        val provider = sqlExecutor as? DatabaseMetadataProvider ?: return
        scope.launch {
            _selectedObjectDetails.value = provider.describeObject(obj)
        }
    }

    fun clearObjectDetails() {
        _selectedObjectDetails.value = null
    }

    fun openDataBrowser(obj: DatabaseObject, page: Int = 0) {
        if (!capabilities.supportsDataBrowsing) return
        val provider = sqlExecutor as? DatabaseDataProvider ?: return
        _dataOperationError.value = null
        _isLoadingData.value = true
        scope.launch {
            try {
                _browsingPage.value = provider.browseObject(obj, page = page)
            } finally {
                _isLoadingData.value = false
            }
        }
    }

    fun closeDataBrowser() {
        _browsingPage.value = null
        _dataOperationError.value = null
    }

    fun insertRecord(obj: DatabaseObject, values: Map<String, SqlParameterValue>) {
        if (!capabilities.supportsDataMutation) return
        val provider = sqlExecutor as? DatabaseDataProvider ?: return
        scope.launch {
            val result = provider.insertRecord(obj, values)
            result.onFailure { _dataOperationError.value = it.message ?: "Insert failed" }
            result.onSuccess {
                _dataOperationError.value = null
                val currentPage = _browsingPage.value?.page ?: 0
                _browsingPage.value = provider.browseObject(obj, page = currentPage)
                refreshSchemaInternal()
            }
        }
    }

    fun updateRecord(obj: DatabaseObject, key: RecordKey, updates: Map<String, SqlParameterValue>) {
        if (!capabilities.supportsDataMutation) return
        val provider = sqlExecutor as? DatabaseDataProvider ?: return
        scope.launch {
            val result = provider.updateRecord(obj, key, updates)
            result.onFailure { _dataOperationError.value = it.message ?: "Update failed" }
            result.onSuccess {
                _dataOperationError.value = null
                val currentPage = _browsingPage.value?.page ?: 0
                _browsingPage.value = provider.browseObject(obj, page = currentPage)
            }
        }
    }

    fun deleteRecord(obj: DatabaseObject, key: RecordKey) {
        if (!capabilities.supportsDataMutation) return
        val provider = sqlExecutor as? DatabaseDataProvider ?: return
        scope.launch {
            val result = provider.deleteRecord(obj, key)
            result.onFailure { _dataOperationError.value = it.message ?: "Delete failed" }
            result.onSuccess {
                _dataOperationError.value = null
                val currentPage = _browsingPage.value?.page ?: 0
                _browsingPage.value = provider.browseObject(obj, page = currentPage)
                refreshSchemaInternal()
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

        if (parameters.isEmpty() && sqlExecutor.capabilities.supportsParameters) {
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
        sqlExecutor.close()
    }
}
