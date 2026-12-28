package com.mysteriouszero.mind.feature.database.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mysteriouszero.mind.feature.database.data.SqliteDriver
import com.mysteriouszero.mind.feature.database.domain.DataValue
import com.mysteriouszero.mind.feature.database.domain.DatabaseCapabilities
import com.mysteriouszero.mind.feature.database.domain.DatabaseConnectionInfo
import com.mysteriouszero.mind.feature.database.domain.DatabaseDriverRegistry
import com.mysteriouszero.mind.feature.database.domain.DatabaseEngine
import com.mysteriouszero.mind.feature.database.domain.DatabaseObject
import com.mysteriouszero.mind.feature.database.domain.DatabaseObjectDetails
import com.mysteriouszero.mind.feature.database.domain.ObjectDataPage
import com.mysteriouszero.mind.feature.database.domain.QueryExecutionSummary
import com.mysteriouszero.mind.feature.database.domain.RecordKey
import com.mysteriouszero.mind.feature.database.domain.SqlParameterValue
import java.io.File
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking

class DatabaseViewModel(application: Application) : AndroidViewModel(application) {

    private val driverRegistry = DatabaseDriverRegistry().apply {
        register(SqliteDriver)
    }
    private val activeExecutor = driverRegistry.get("sqlite")!!.createExecutor()
    private val session = DatabaseSession(
        executor = activeExecutor,
        databasesDir = File(application.filesDir, "databases"),
        scope = viewModelScope,
    )

    val activeConnection: StateFlow<DatabaseConnectionInfo?> get() = session.activeConnection
    val engine: DatabaseEngine get() = session.engine
    val capabilities: DatabaseCapabilities get() = session.capabilities
    val registeredEngines: List<DatabaseEngine> get() = driverRegistry.registeredEngines()
    val availableDatabases: StateFlow<List<String>> get() = session.availableDatabases
    val isExecuting: StateFlow<Boolean> get() = session.isExecuting
    val isResultsVisible: StateFlow<Boolean> get() = session.isResultsVisible
    val executionSummary: StateFlow<QueryExecutionSummary?> get() = session.executionSummary
    val pendingParameters: StateFlow<DatabaseSession.PendingParameterRequest?> get() = session.pendingParameters
    val schemaObjects: StateFlow<List<DatabaseObject>> get() = session.schemaObjects
    val isLoadingSchema: StateFlow<Boolean> get() = session.isLoadingSchema
    val schemaError: StateFlow<String?> get() = session.schemaError
    val selectedObjectDetails: StateFlow<DatabaseObjectDetails?> get() = session.selectedObjectDetails
    val browsingPage: StateFlow<ObjectDataPage?> get() = session.browsingPage
    val isLoadingData: StateFlow<Boolean> get() = session.isLoadingData
    val dataOperationError: StateFlow<String?> get() = session.dataOperationError

    fun runSql(fullText: CharSequence, selectionStart: Int, selectionEnd: Int) =
        session.runSql(fullText, selectionStart, selectionEnd)

    fun submitParameters(values: Map<String, SqlParameterValue>) = session.submitParameters(values)
    fun dismissParameterPrompt() = session.dismissParameterPrompt()

    fun cancelExecution() = session.cancelExecution()
    fun dismissResults() = session.dismissResults()
    fun openDatabase(name: String) = session.openDatabase(name)
    fun openInMemory() = session.openInMemory()
    fun deleteDatabase(name: String) = session.deleteDatabase(name)
    fun refreshDatabaseList() = session.refreshDatabaseList()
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
