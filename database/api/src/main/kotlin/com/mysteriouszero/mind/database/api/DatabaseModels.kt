package com.mysteriouszero.mind.database.api

import java.io.File

data class DatabaseConnectionInfo(
    val id: String,
    val displayName: String,
    val path: String,
    val isInMemory: Boolean = false,
    val engineId: String = "sqlite",
    val isRemote: Boolean = false,
    val noBackslashEscapes: Boolean = false,
)

fun cleanDatabaseDisplayName(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty() || trimmed == ":memory:") return trimmed
    val withoutHost = if ('@' in trimmed) trimmed.substringBefore('@') else trimmed
    return withoutHost
        .replace(Regex("""\.(db|sqlite3|sqlite)$""", RegexOption.IGNORE_CASE), "")
        .ifBlank { trimmed }
}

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
    data class Blob(
        val sizeBytes: Int,
        val bytes: ByteArray? = null,
    ) : CellValue {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Blob) return false
            if (sizeBytes != other.sizeBytes) return false
            if (bytes != null && other.bytes != null) {
                return bytes.contentEquals(other.bytes)
            }
            return true
        }

        override fun hashCode(): Int = sizeBytes
    }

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
 * SQL-specific execution boundary extending [DatabaseExecutor].
 */
interface SqlExecutor : DatabaseExecutor {
    override suspend fun open(config: ConnectionConfig): DatabaseConnectionInfo = when (config) {
        is ConnectionConfig.LocalFile -> openOrCreateDatabase(config.file, config.displayNameOverride)
        is ConnectionConfig.InMemory -> openInMemory(config.name)
        is ConnectionConfig.Remote -> throw UnsupportedOperationException(
            "${engine.displayName} does not support remote server connections.",
        )
    }

    suspend fun openOrCreateDatabase(file: File): DatabaseConnectionInfo

    suspend fun openOrCreateDatabase(
        file: File,
        displayNameOverride: String? = null,
    ): DatabaseConnectionInfo = openOrCreateDatabase(file)

    suspend fun openInMemory(name: String = ":memory:"): DatabaseConnectionInfo

    suspend fun executeScript(
        sql: String,
        parameters: Map<String, SqlParameterValue> = emptyMap(),
        maxRows: Int = 1000,
        onCancelHook: ((() -> Unit) -> Unit)? = null,
    ): QueryExecutionSummary
}

/**
 * Non-SQL query/command execution boundary extending [DatabaseExecutor] for
 * document, key-value, or custom command-driven database engines.
 */
interface CommandExecutor : DatabaseExecutor {
    suspend fun executeCommand(
        command: String,
        maxRows: Int = 1000,
        onCancelHook: ((() -> Unit) -> Unit)? = null,
    ): QueryExecutionSummary
}
