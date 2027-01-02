package com.mysteriouszero.mind.feature.database.domain

import com.mysteriouszero.mind.database.api.ConnectionConfig
import com.mysteriouszero.mind.database.api.DatabaseCapabilities
import com.mysteriouszero.mind.database.api.DatabaseCategory
import com.mysteriouszero.mind.database.api.DatabaseConnectionInfo
import com.mysteriouszero.mind.database.api.DatabaseDriver
import com.mysteriouszero.mind.database.runtime.DatabaseDriverRegistry
import com.mysteriouszero.mind.database.api.DatabaseEngine
import com.mysteriouszero.mind.database.api.DatabaseExecutor
import com.mysteriouszero.mind.database.api.SqlExecutor
import com.mysteriouszero.mind.database.drivers.sqlite.SqliteDriver
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DatabasePlatformTest {

    @Test
    fun `driver registry registers SqliteDriver and non-SQL drivers without forcing SqlExecutor`() {
        val registry = DatabaseDriverRegistry()
        registry.register(SqliteDriver)

        val sqliteDriver = registry.get("sqlite")
        assertNotNull(sqliteDriver)
        assertEquals("SQLite", sqliteDriver!!.engine.displayName)
        assertEquals(DatabaseCategory.RELATIONAL, sqliteDriver.engine.category)
        assertTrue(sqliteDriver.capabilities.supportsTransactions)
        assertTrue(sqliteDriver.capabilities.supportsParameters)
        assertTrue(sqliteDriver.capabilities.supportsCancellation)
        assertTrue(sqliteDriver.capabilities.supportsSchemaInspection)
        assertTrue(sqliteDriver.createExecutor() is SqlExecutor)

        // Verify a non-SQL driver can register using DatabaseExecutor without implementing SqlExecutor
        val docEngine = DatabaseEngine(
            id = "doc-sample",
            displayName = "Sample Document DB",
            category = DatabaseCategory.DOCUMENT,
            defaultQueryLanguage = "json-query",
        )
        val docCaps = DatabaseCapabilities(
            queryLanguages = setOf("json-query"),
            supportsTransactions = false,
            supportsParameters = false,
            supportsCancellation = true,
            supportsSchemaInspection = true,
        )
        val docDriver = object : DatabaseDriver {
            override val engine = docEngine
            override val capabilities = docCaps

            override fun createExecutor(): DatabaseExecutor = object : DatabaseExecutor {
                override val engine = docEngine
                override val capabilities = docCaps
                override val activeConnection: StateFlow<DatabaseConnectionInfo?> =
                    MutableStateFlow<DatabaseConnectionInfo?>(null).asStateFlow()

                override suspend fun open(config: ConnectionConfig) =
                    DatabaseConnectionInfo("doc", "doc", ":memory:", true)

                override suspend fun close() = Unit
            }
        }

        registry.register(docDriver)
        val resolvedDoc = registry.get("doc-sample")
        assertNotNull(resolvedDoc)
        assertFalse(resolvedDoc!!.createExecutor() is SqlExecutor)
        assertFalse(resolvedDoc.capabilities.supportsTransactions)
        assertNull(registry.get("postgres"))
        assertEquals(2, registry.registeredEngines().size)

        val localCfg = ConnectionConfig.LocalFile("sqlite", File("/tmp/test.db"))
        assertEquals("sqlite", localCfg.engineId)
    }
}
