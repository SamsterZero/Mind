package com.mysteriouszero.mind.database.runtime

import com.mysteriouszero.mind.database.api.ConnectionConfig
import com.mysteriouszero.mind.database.api.DatabaseCapabilities
import com.mysteriouszero.mind.database.api.DatabaseCategory
import com.mysteriouszero.mind.database.api.DatabaseConnectionInfo
import com.mysteriouszero.mind.database.api.DatabaseDriver
import com.mysteriouszero.mind.database.api.DatabaseEngine
import com.mysteriouszero.mind.database.api.DatabaseExecutor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class DatabaseDriverRegistryTest {

    private fun fakeDriver(
        id: String,
        displayName: String,
        category: DatabaseCategory,
        queryLanguage: String,
    ): DatabaseDriver = object : DatabaseDriver {
        override val engine: DatabaseEngine = DatabaseEngine(
            id = id,
            displayName = displayName,
            category = category,
            defaultQueryLanguage = queryLanguage,
            supportsRemoteConnections = true,
        )
        override val capabilities: DatabaseCapabilities = DatabaseCapabilities(
            queryLanguages = setOf(queryLanguage),
            supportsTransactions = false,
            supportsParameters = false,
            supportsCancellation = false,
            supportsSchemaInspection = true,
        )

        override fun createExecutor(): DatabaseExecutor {
            val driverEngine = engine
            val driverCapabilities = capabilities
            return object : DatabaseExecutor {
                override val engine: DatabaseEngine = driverEngine
                override val capabilities: DatabaseCapabilities = driverCapabilities
                override val activeConnection: StateFlow<DatabaseConnectionInfo?> =
                    MutableStateFlow<DatabaseConnectionInfo?>(null).asStateFlow()

                override suspend fun open(config: ConnectionConfig): DatabaseConnectionInfo =
                    DatabaseConnectionInfo(id, displayName, "")

                override suspend fun close() {}
            }
        }
    }

    @Test
    fun `registeredEngines preserves registration order for arbitrary engines and updates in place`() {
        val registry = DatabaseDriverRegistry()
        val sqlite = fakeDriver("sqlite", "SQLite", DatabaseCategory.RELATIONAL, "sql")
        val redis = fakeDriver("redis", "Redis", DatabaseCategory.KEY_VALUE, "command")
        val couch = fakeDriver("couchdb", "CouchDB", DatabaseCategory.DOCUMENT, "json")
        val updatedRedis = fakeDriver("redis", "Redis 7", DatabaseCategory.KEY_VALUE, "command")

        registry.register(sqlite)
        registry.register(redis)
        registry.register(couch)
        registry.register(updatedRedis)

        assertEquals(listOf("sqlite", "redis", "couchdb"), registry.registeredEngines().map { it.id })
        assertEquals("Redis 7", registry.registeredEngines()[1].displayName)
        assertSame(updatedRedis, registry.get("redis"))
    }
}
