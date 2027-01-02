package com.mysteriouszero.mind.database.drivers.valkey

import com.mysteriouszero.mind.database.api.DatabaseCapabilities
import com.mysteriouszero.mind.database.api.DatabaseCategory
import com.mysteriouszero.mind.database.api.DatabaseDriver
import com.mysteriouszero.mind.database.api.DatabaseEngine
import com.mysteriouszero.mind.database.api.DatabaseExecutor
import com.mysteriouszero.mind.database.runtime.RespKeyValueExecutor

private val valkeyCapabilities = DatabaseCapabilities(
    queryLanguages = setOf("command"),
    supportsTransactions = false,
    supportsParameters = false,
    supportsCancellation = true,
    supportsSchemaInspection = true,
    supportsDataBrowsing = true,
    supportsDataMutation = true,
    supportsAtomicBatchImport = false,
    supportsIndexInspection = false,
    supportsIndexManagement = false,
    supportsSchemaDiagram = false,
    supportsMaintenance = false,
)

object ValkeyDriver : DatabaseDriver {
    override val engine: DatabaseEngine = DatabaseEngine(
        id = "valkey",
        displayName = "Valkey",
        category = DatabaseCategory.KEY_VALUE,
        defaultQueryLanguage = "command",
        defaultPort = 6379,
        supportsRemoteConnections = true,
        requiresDatabaseName = false,
        requiresUsername = false,
        databaseFieldLabel = "Database Index (optional)",
        databaseFieldPlaceholder = "0",
    )

    override val capabilities: DatabaseCapabilities = valkeyCapabilities

    override fun createExecutor(): DatabaseExecutor = RespKeyValueExecutor(
        engine = engine,
        capabilities = capabilities,
    )
}
