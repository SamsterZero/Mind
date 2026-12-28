package com.mysteriouszero.mind.feature.database.domain

import java.io.File
import kotlinx.coroutines.flow.StateFlow

data class DatabaseConnectionInfo(
    val id: String,
    val displayName: String,
    val path: String,
    val isInMemory: Boolean = false,
)

sealed interface SqlParameterValue {
    data object Null : SqlParameterValue
    data class Integer(val value: Long) : SqlParameterValue
    data class Real(val value: Double) : SqlParameterValue
    data class Text(val value: String) : SqlParameterValue
    data class Blob(val value: ByteArray) : SqlParameterValue {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Blob) return false
            return value.contentEquals(other.value)
        }

        override fun hashCode(): Int = value.contentHashCode()
    }
}

sealed interface CellValue {
    data object Null : CellValue
    data class Integer(val value: Long) : CellValue
    data class Real(val value: Double) : CellValue
    data class Text(val value: String) : CellValue
    data class Blob(val sizeBytes: Int) : CellValue

    fun displayText(): String = when (this) {
        Null -> "NULL"
        is Integer -> value.toString()
        is Real -> value.toString()
        is Text -> value
        is Blob -> "<BLOB $sizeBytes B>"
    }
}

sealed interface QueryResult {
    val durationMs: Long

    data class Rows(
        val columns: List<String>,
        val rows: List<List<CellValue>>,
        val truncated: Boolean,
        override val durationMs: Long,
    ) : QueryResult

    data class Update(
        val affectedRows: Long,
        val message: String,
        override val durationMs: Long,
    ) : QueryResult

    data class Error(
        val message: String,
        val statementSql: String,
        val statementStartOffset: Int,
        val errorOffset: Int? = null,
        override val durationMs: Long,
    ) : QueryResult
}

data class QueryExecutionSummary(
    val results: List<QueryResult>,
    val totalDurationMs: Long,
) {
    val primaryResult: QueryResult? get() = results.lastOrNull()
    val hasError: Boolean get() = results.any { it is QueryResult.Error }
}

/**
 * Clean boundary between the SQL editor and database execution engines.
 */
interface SqlExecutor {
    val engine: DatabaseEngine
    val capabilities: DatabaseCapabilities
    val activeConnection: StateFlow<DatabaseConnectionInfo?>

    suspend fun open(config: ConnectionConfig): DatabaseConnectionInfo = when (config) {
        is ConnectionConfig.LocalFile -> openOrCreateDatabase(config.file)
        is ConnectionConfig.InMemory -> openInMemory(config.name)
    }

    suspend fun openOrCreateDatabase(file: File): DatabaseConnectionInfo

    suspend fun openInMemory(name: String = ":memory:"): DatabaseConnectionInfo

    suspend fun executeScript(
        sql: String,
        parameters: Map<String, SqlParameterValue> = emptyMap(),
        maxRows: Int = 1000,
        onCancelHook: ((() -> Unit) -> Unit)? = null,
    ): QueryExecutionSummary

    suspend fun close()
}
