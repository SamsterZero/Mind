package com.mysteriouszero.mind.database.drivers.postgresql

import com.mysteriouszero.mind.database.api.ConnectionConfig
import com.mysteriouszero.mind.database.api.TlsMode
import org.junit.Assert.assertEquals
import org.junit.Test

class PostgresDriverTest {

    @Test
    fun postgresConnectionSpecMapsUrlAndTlsModes() {
        val config = ConnectionConfig.Remote(
            engineId = "postgres",
            host = "db.example.com",
            port = 5432,
            database = "analytics",
            username = "alice",
            password = "secret",
            tlsMode = TlsMode.VERIFY_FULL,
        )
        val spec = PostgresDialectConfig.buildConnectionSpec(config)
        assertEquals("jdbc:postgresql://db.example.com:5432/analytics", spec.url)
        assertEquals("alice", spec.properties.getProperty("user"))
        assertEquals("secret", spec.properties.getProperty("password"))
        assertEquals("verify-full", spec.properties.getProperty("sslmode"))

        val disableSpec = PostgresDialectConfig.buildConnectionSpec(config.copy(tlsMode = TlsMode.DISABLE))
        assertEquals("disable", disableSpec.properties.getProperty("sslmode"))
    }
}
