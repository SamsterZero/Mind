package com.mysteriouszero.mind.feature.database.domain

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class DatabasePlatformTest {

    @Test
    fun `driver registry registers and resolves engines by id`() {
        val registry = DatabaseDriverRegistry()
        val fakeEngine = DatabaseEngine(
            id = "sqlite",
            displayName = "SQLite",
            category = DatabaseCategory.RELATIONAL,
            defaultQueryLanguage = "sql-sqlite",
        )
        val fakeDriver = object : DatabaseDriver {
            override val engine = fakeEngine
            override val capabilities = DatabaseCapabilities(
                queryLanguages = setOf("sql-sqlite"),
                supportsTransactions = true,
                supportsParameters = true,
                supportsCancellation = true,
                supportsSchemaInspection = true,
            )
            override fun createExecutor(): SqlExecutor = throw UnsupportedOperationException()
        }

        registry.register(fakeDriver)
        assertNotNull(registry.get("sqlite"))
        assertNull(registry.get("postgres"))
        assertEquals(listOf(fakeEngine), registry.registeredEngines())

        val localCfg = ConnectionConfig.LocalFile("sqlite", File("/tmp/test.db"))
        assertEquals("sqlite", localCfg.engineId)
    }
}
