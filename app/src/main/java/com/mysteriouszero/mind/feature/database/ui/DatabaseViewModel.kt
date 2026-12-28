package com.mysteriouszero.mind.feature.database.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mysteriouszero.mind.feature.database.data.SqliteDriver
import com.mysteriouszero.mind.feature.database.domain.DatabaseConnectionInfo
import com.mysteriouszero.mind.feature.database.domain.DatabaseDriverRegistry
import com.mysteriouszero.mind.feature.database.domain.QueryExecutionSummary
import com.mysteriouszero.mind.feature.database.domain.SqlExecutor
import com.mysteriouszero.mind.feature.database.domain.SqlParameterValue
import java.io.File
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking

class DatabaseViewModel(application: Application) : AndroidViewModel(application) {

    private val driverRegistry = DatabaseDriverRegistry().apply {
        register(SqliteDriver)
    }
    private val sqliteExecutor = driverRegistry.get("sqlite")!!.createExecutor() as SqlExecutor
    private val session = DatabaseSession(
        sqlExecutor = sqliteExecutor,
        databasesDir = File(application.filesDir, "databases"),
        scope = viewModelScope,
    )

    val activeConnection: StateFlow<DatabaseConnectionInfo?> get() = session.activeConnection
    val availableDatabases: StateFlow<List<String>> get() = session.availableDatabases
    val isExecuting: StateFlow<Boolean> get() = session.isExecuting
    val isResultsVisible: StateFlow<Boolean> get() = session.isResultsVisible
    val executionSummary: StateFlow<QueryExecutionSummary?> get() = session.executionSummary
    val pendingParameters: StateFlow<DatabaseSession.PendingParameterRequest?> get() = session.pendingParameters

    fun runSql(fullText: CharSequence, selectionStart: Int, selectionEnd: Int) =
        session.runSql(fullText, selectionStart, selectionEnd)

    fun submitParameters(values: Map<String, SqlParameterValue>) = session.submitParameters(values)
    fun dismissParameterPrompt() = session.dismissParameterPrompt()

    fun cancelExecution() = session.cancelExecution()
    fun dismissResults() = session.dismissResults()
    fun openDatabase(name: String) = session.openDatabase(name)
    fun openInMemory() = session.openInMemory()
    fun refreshDatabaseList() = session.refreshDatabaseList()

    override fun onCleared() {
        // Cancel any active SQLite query immediately on the main thread, then close
        // the underlying connection off-thread in a self-terminating single-thread executor
        // so onCleared() never blocks the main thread or leaks a scope.
        session.cancelExecution()
        val closePool = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "mind-db-cleanup").apply { isDaemon = true }
        }
        closePool.execute {
            try {
                runBlocking {
                    session.close()
                }
            } finally {
                closePool.shutdown()
            }
        }
        super.onCleared()
    }
}
