package com.mysteriouszero.mind.feature.database.ui

import com.mysteriouszero.mind.feature.database.domain.DatabaseConnectionInfo
import com.mysteriouszero.mind.feature.database.domain.QueryExecutionSummary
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

    private val _availableDatabases = MutableStateFlow<List<String>>(emptyList())
    val availableDatabases: StateFlow<List<String>> = _availableDatabases.asStateFlow()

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
        scope.launch {
            sqlExecutor.openOrCreateDatabase(File(databasesDir, fileName))
            refreshDatabaseList()
        }
    }

    fun openInMemory() {
        cancelExecution()
        scope.launch {
            sqlExecutor.openInMemory(":memory:")
            refreshDatabaseList()
        }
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
