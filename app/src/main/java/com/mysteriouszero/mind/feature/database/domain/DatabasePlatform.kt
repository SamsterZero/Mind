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
    val defaultPort: Int? = null,
    val supportsRemoteConnections: Boolean = false,
)

data class DatabaseCapabilities(
    val queryLanguages: Set<String>,
    val supportsTransactions: Boolean,
    val supportsParameters: Boolean,
    val supportsCancellation: Boolean,
    val supportsSchemaInspection: Boolean,
    val supportsDataBrowsing: Boolean = false,
    val supportsDataMutation: Boolean = false,
    val supportsAtomicBatchImport: Boolean = false,
    val supportsIndexInspection: Boolean = false,
    val supportsIndexManagement: Boolean = false,
    val supportsSchemaDiagram: Boolean = false,
    val supportsMaintenance: Boolean = false,
)

enum class TlsMode {
    DISABLE,
    PREFER,
    REQUIRE,
    VERIFY_CA,
    VERIFY_FULL,
}

sealed interface ConnectionConfig {
    val engineId: String

    data class LocalFile(
        override val engineId: String,
        val file: File,
        val displayNameOverride: String? = null,
    ) : ConnectionConfig

    data class InMemory(
        override val engineId: String,
        val name: String = ":memory:",
    ) : ConnectionConfig

    data class Remote(
        override val engineId: String,
        val host: String,
        val port: Int,
        val database: String,
        val username: String,
        val password: String,
        val tlsMode: TlsMode = TlsMode.PREFER,
        val caCertificatePem: String? = null,
        val displayNameOverride: String? = null,
    ) : ConnectionConfig
}

enum class DatabaseObjectKind {
    TABLE,
    VIEW,
    MATERIALIZED_VIEW,
    INDEX,
    TRIGGER,
    SEQUENCE,
    FUNCTION,
    PROCEDURE,
    COLLECTION,
    KEYSPACE,
    OTHER,
}

data class DatabaseObject(
    val name: String,
    val kind: DatabaseObjectKind,
    val schema: String? = null,
) {
    val stableId: String
        get() = if (schema.isNullOrBlank()) "${kind.name}:$name" else "$schema.${kind.name}:$name"
}

data class DatabaseObjectField(
    val name: String,
    val type: String,
    val nullable: Boolean = true,
    val isPrimaryKey: Boolean = false,
    val defaultValue: String? = null,
    val isGenerated: Boolean = false,
    val isHidden: Boolean = false,
)

data class DatabaseObjectDetails(
    val obj: DatabaseObject,
    val fields: List<DatabaseObjectField>,
    val rowCountEstimate: Long? = null,
    val definitionSql: String? = null,
)

interface DatabaseMetadataProvider {
    suspend fun listObjects(): List<DatabaseObject>
    suspend fun describeObject(obj: DatabaseObject): DatabaseObjectDetails? = null
}

data class DatabaseIndexInfo(
    val name: String,
    val tableName: String,
    val columns: List<String>,
    val isUnique: Boolean,
    val origin: String? = null,
    val isPartial: Boolean = false,
    val definitionSql: String? = null,
)

data class CreateIndexRequest(
    val indexName: String,
    val tableName: String,
    val columns: List<String>,
    val isUnique: Boolean = false,
    val ifNotExists: Boolean = true,
    val whereClause: String? = null,
)

/**
 * Optional capability interface for drivers that expose structured index metadata.
 */
interface DatabaseIndexProvider {
    suspend fun listIndexes(tableName: String? = null): List<DatabaseIndexInfo>
}

/**
 * Optional capability interface for drivers that support creating and dropping indexes.
 */
interface DatabaseIndexManager {
    suspend fun createIndex(request: CreateIndexRequest): Result<Unit>
    suspend fun dropIndex(indexName: String, ifExists: Boolean = true): Result<Unit>
}

enum class RelationshipCardinality {
    ONE_TO_ONE,
    ONE_TO_MANY,
    MANY_TO_MANY,
}

data class SchemaRelationship(
    val id: String = "",
    val fromEntityId: String = "",
    val toEntityId: String = "",
    val fromTable: String,
    val fromColumns: List<String>,
    val toTable: String,
    val toColumns: List<String>,
    val cardinality: RelationshipCardinality = RelationshipCardinality.ONE_TO_MANY,
    val isFromOptional: Boolean = true,
    val isToOptional: Boolean = false,
    val onUpdate: String? = null,
    val onDelete: String? = null,
) {
    val resolvedFromEntityId: String get() = fromEntityId.ifEmpty { "${DatabaseObjectKind.TABLE.name}:$fromTable" }
    val resolvedToEntityId: String get() = toEntityId.ifEmpty { "${DatabaseObjectKind.TABLE.name}:$toTable" }
    val resolvedId: String
        get() = id.ifEmpty {
            "$resolvedFromEntityId(${fromColumns.joinToString(",")})->$resolvedToEntityId(${toColumns.joinToString(",")})"
        }
    val isSelfReferencing: Boolean get() = resolvedFromEntityId == resolvedToEntityId
}

data class SchemaTableNode(
    val obj: DatabaseObject,
    val fields: List<DatabaseObjectField>,
    val rowCountEstimate: Long? = null,
    val entityId: String = obj.stableId,
)

data class SchemaDiagram(
    val tables: List<SchemaTableNode>,
    val relationships: List<SchemaRelationship>,
)

/**
 * Optional capability interface for relational/schema-graph drivers that expose
 * tables, keys, and relationships for ER diagram visualization.
 */
interface DatabaseDiagramProvider {
    suspend fun loadSchemaDiagram(): SchemaDiagram
}

data class IntegrityCheckResult(
    val isOk: Boolean,
    val messages: List<String>,
)

data class ForeignKeyViolation(
    val table: String,
    val rowId: Long,
    val parentTable: String,
    val fkIndex: Int,
)

data class DatabaseProperties(
    val engineVersion: String,
    val details: Map<String, String>,
)

data class AttachedDatabaseInfo(
    val seq: Int,
    val name: String,
    val file: String,
)

/**
 * Optional capability interface for database diagnostics, maintenance,
 * properties inspection, and attachment management.
 */
interface DatabaseMaintenanceProvider {
    suspend fun checkIntegrity(): IntegrityCheckResult
    suspend fun checkForeignKeys(): List<ForeignKeyViolation>
    suspend fun runVacuum(): Result<Unit>
    suspend fun runAnalyze(): Result<Unit>
    suspend fun runReindex(): Result<Unit>
    suspend fun getDatabaseProperties(): DatabaseProperties
    suspend fun listAttachedDatabases(): List<AttachedDatabaseInfo>
    suspend fun attachDatabase(file: File, alias: String): Result<Unit>
    suspend fun detachDatabase(alias: String): Result<Unit>
}

sealed interface DataValue {
    data object Missing : DataValue
    data object Null : DataValue
    data class BooleanValue(val value: Boolean) : DataValue
    data class Integer(val value: Long) : DataValue
    data class Real(val value: Double) : DataValue
    data class Text(val value: String) : DataValue
    data class Blob(val value: ByteArray) : DataValue {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Blob) return false
            return value.contentEquals(other.value)
        }

        override fun hashCode(): Int = value.contentHashCode()
    }
    data class ArrayValue(val elements: List<DataValue>) : DataValue
    data class DocumentValue(val fields: Map<String, DataValue>) : DataValue
}

sealed interface RecordKey {
    data class RowId(val value: Long) : RecordKey
    data class PrimaryKey(val columns: Map<String, CellValue>) : RecordKey
    data class DocumentId(val id: String) : RecordKey
}

data class DataRecord(
    val key: RecordKey?,
    val values: List<CellValue>,
)

data class ObjectDataPage(
    val obj: DatabaseObject,
    val columns: List<DatabaseObjectField>,
    val rows: List<DataRecord>,
    val page: Int,
    val pageSize: Int,
    val hasMore: Boolean,
    val isEditable: Boolean,
)

enum class ImportAtomicityPolicy {
    /** Wrap all row inserts in a single transaction; roll back everything if any row fails. */
    ATOMIC,
    /** Insert row-by-row and keep successful rows even if other rows fail. */
    PARTIAL_BEST_EFFORT,
}

data class DataImportResult(
    val insertedCount: Int,
    val failedCount: Int,
    val rolledBack: Boolean = false,
    val errors: List<String> = emptyList(),
)

/**
 * Optional capability interface for drivers that support browsing and/or mutating
 * records, documents, or key-value entries directly from the workspace.
 */
interface DatabaseDataProvider {
    suspend fun browseObject(
        obj: DatabaseObject,
        page: Int = 0,
        pageSize: Int = 50,
    ): ObjectDataPage

    suspend fun insertRecord(
        obj: DatabaseObject,
        values: Map<String, DataValue>,
    ): Result<Unit>

    /**
     * Inserts [rows] into [obj] honoring [atomicity]. Implementations must not silently
     * fall back to partial inserts when [ImportAtomicityPolicy.ATOMIC] is requested.
     */
    suspend fun insertRecords(
        obj: DatabaseObject,
        rows: List<Map<String, DataValue>>,
        atomicity: ImportAtomicityPolicy,
    ): DataImportResult

    suspend fun updateRecord(
        obj: DatabaseObject,
        key: RecordKey,
        updates: Map<String, DataValue>,
    ): Result<Unit>

    suspend fun deleteRecord(
        obj: DatabaseObject,
        key: RecordKey,
    ): Result<Unit>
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

    fun registeredEngines(): List<DatabaseEngine> {
        val preferredOrder = mapOf(
            "sqlite" to 0,
            "postgres" to 1,
            "mysql" to 2,
            "mariadb" to 3,
        )
        return drivers.values
            .map { it.engine }
            .sortedWith(compareBy({ preferredOrder[it.id] ?: Int.MAX_VALUE }, { it.displayName }))
    }
}
