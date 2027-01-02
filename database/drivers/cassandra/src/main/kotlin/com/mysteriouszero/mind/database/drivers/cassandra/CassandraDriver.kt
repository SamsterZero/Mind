package com.mysteriouszero.mind.database.drivers.cassandra

import com.mysteriouszero.mind.database.api.DatabaseCapabilities
import com.mysteriouszero.mind.database.api.DatabaseCategory
import com.mysteriouszero.mind.database.api.DatabaseDriver
import com.mysteriouszero.mind.database.api.DatabaseEngine
import com.mysteriouszero.mind.database.api.DatabaseExecutor
import com.mysteriouszero.mind.database.runtime.CqlWideColumnExecutor

private val cassandraCapabilities = DatabaseCapabilities(
    queryLanguages = setOf("cql"),
    supportsTransactions = false,
    supportsParameters = false,
    supportsCancellation = true,
    supportsSchemaInspection = true,
    supportsDataBrowsing = true,
    supportsDataMutation = false,
    supportsAtomicBatchImport = false,
    supportsIndexInspection = false,
    supportsIndexManagement = false,
    supportsSchemaDiagram = false,
    supportsMaintenance = false,
)

object CassandraDriver : DatabaseDriver {
    override val engine: DatabaseEngine = DatabaseEngine(
        id = "cassandra",
        displayName = "Cassandra",
        category = DatabaseCategory.WIDE_COLUMN,
        defaultQueryLanguage = "cql",
        defaultPort = 9042,
        supportsRemoteConnections = true,
        requiresDatabaseName = false,
        requiresUsername = false,
        databaseFieldLabel = "Keyspace (optional)",
        databaseFieldPlaceholder = "All keyspaces",
    )

    override val capabilities: DatabaseCapabilities = cassandraCapabilities

    override fun createExecutor(): DatabaseExecutor = CqlWideColumnExecutor(
        engine = engine,
        capabilities = capabilities,
    )
}
