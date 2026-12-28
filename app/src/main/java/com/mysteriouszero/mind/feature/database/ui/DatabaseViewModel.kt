package com.mysteriouszero.mind.feature.database.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mysteriouszero.mind.feature.database.data.ErdLayoutRepository
import com.mysteriouszero.mind.feature.database.data.QueryLibraryRepository
import com.mysteriouszero.mind.feature.database.data.SqliteDriver
import com.mysteriouszero.mind.feature.database.domain.CreateIndexRequest
import com.mysteriouszero.mind.feature.database.domain.CsvImportOptions
import com.mysteriouszero.mind.feature.database.domain.DataExchangeFormat
import com.mysteriouszero.mind.feature.database.domain.DataImportResult
import com.mysteriouszero.mind.feature.database.domain.DataValue
import com.mysteriouszero.mind.feature.database.domain.DatabaseCapabilities
import com.mysteriouszero.mind.feature.database.domain.DatabaseConnectionInfo
import com.mysteriouszero.mind.feature.database.domain.DatabaseDriverRegistry
import com.mysteriouszero.mind.feature.database.domain.DatabaseEngine
import com.mysteriouszero.mind.feature.database.domain.DatabaseIndexInfo
import com.mysteriouszero.mind.feature.database.domain.DatabaseObject
import com.mysteriouszero.mind.feature.database.domain.DatabaseObjectDetails
import com.mysteriouszero.mind.feature.database.domain.ErdPoint
import com.mysteriouszero.mind.feature.database.domain.ImportAtomicityPolicy
import com.mysteriouszero.mind.feature.database.domain.ObjectDataPage
import com.mysteriouszero.mind.feature.database.domain.QueryExecutionSummary
import com.mysteriouszero.mind.feature.database.domain.QueryHistoryEntry
import com.mysteriouszero.mind.feature.database.domain.RecordKey
import com.mysteriouszero.mind.feature.database.domain.SavedQuery
import com.mysteriouszero.mind.feature.database.domain.SchemaDiagram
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
        queryLibraryRepository = QueryLibraryRepository(File(application.filesDir, "query_library")),
        erdLayoutRepository = ErdLayoutRepository(File(application.filesDir, "erd_layouts")),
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
