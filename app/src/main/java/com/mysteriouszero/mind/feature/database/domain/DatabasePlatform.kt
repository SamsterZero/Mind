package com.mysteriouszero.mind.feature.database.domain

import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.StateFlow

enum class DatabaseCategory {
    RELATIONAL,
    DOCUMENT,
    KEY_VALUE,
    WIDE_COLUMN,
    ANALYTICAL,
}

data class DatabaseEngine(
    val id: String,
    val displayName: String,
    val category: DatabaseCategory,
    val defaultQueryLanguage: String,
)

data class DatabaseCapabilities(
    val queryLanguages: Set<String>,
    val supportsTransactions: Boolean,
    val supportsParameters: Boolean,
    val supportsCancellation: Boolean,
    val supportsSchemaInspection: Boolean,
)

sealed interface ConnectionConfig {
    val engineId: String

    data class LocalFile(
        override val engineId: String,
        val file: File,
    ) : ConnectionConfig

    data class InMemory(
        override val engineId: String,
        val name: String = ":memory:",
    ) : ConnectionConfig
}

enum class DatabaseObjectKind {
    TABLE,
    VIEW,
    INDEX,
    COLLECTION,
    KEYSPACE,
    OTHER,
}

data class DatabaseObject(
    val name: String,
    val kind: DatabaseObjectKind,
    val schema: String? = null,
)

interface DatabaseMetadataProvider {
    suspend fun listObjects(): List<DatabaseObject>
}

/**
 * Engine-agnostic database session/executor contract shared by SQL and NoSQL drivers.
 * SQL-capable drivers extend [SqlExecutor]; future document/KV drivers can implement
 * dedicated execution interfaces without being forced into SQL execution models.
 */
interface DatabaseExecutor {
    val engine: DatabaseEngine
    val capabilities: DatabaseCapabilities
    val activeConnection: StateFlow<DatabaseConnectionInfo?>

    suspend fun open(config: ConnectionConfig): DatabaseConnectionInfo
    suspend fun close()
}

interface DatabaseDriver {
    val engine: DatabaseEngine
    val capabilities: DatabaseCapabilities
    fun createExecutor(): DatabaseExecutor
}

/**
 * Thread-safe registry of available database drivers keyed by [DatabaseEngine.id].
 */
class DatabaseDriverRegistry {
    private val drivers = ConcurrentHashMap<String, DatabaseDriver>()

    fun register(driver: DatabaseDriver) {
        drivers[driver.engine.id] = driver
    }

    fun get(engineId: String): DatabaseDriver? = drivers[engineId]

    fun registeredEngines(): List<DatabaseEngine> =
        drivers.values.map { it.engine }.sortedBy { it.displayName }
}
