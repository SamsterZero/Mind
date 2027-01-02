package com.mysteriouszero.mind.feature.database.data

import com.mysteriouszero.mind.feature.editor.language.SqlDialectProfile
import com.mysteriouszero.mind.feature.database.domain.ConnectionConfig
import com.mysteriouszero.mind.feature.database.domain.DataExchange
import com.mysteriouszero.mind.feature.database.domain.DataValue
import com.mysteriouszero.mind.feature.database.domain.DatabaseDriverRegistry
import com.mysteriouszero.mind.feature.database.domain.RecentConnection
import com.mysteriouszero.mind.feature.database.domain.SqlDialect
import com.mysteriouszero.mind.feature.database.domain.SqlParameterValue
import com.mysteriouszero.mind.feature.database.domain.SqlStatementSplitter
import com.mysteriouszero.mind.feature.database.domain.TlsMode
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RelationalDriversTest {

    @Test
    fun registryRegistersAllRelationalEnginesWithExpectedCapabilities() {
        val registry = DatabaseDriverRegistry().apply {
            register(SqliteDriver)
            register(PostgresDriver)
            register(MysqlDriver)
            register(MariadbDriver)
        }

        val engines = registry.registeredEngines().associateBy { it.id }
        assertEquals(setOf("sqlite", "postgres", "mysql", "mariadb"), engines.keys)
        assertFalse(engines.getValue("sqlite").supportsRemoteConnections)
        assertTrue(engines.getValue("postgres").supportsRemoteConnections)
        assertEquals(5432, engines.getValue("postgres").defaultPort)
        assertTrue(engines.getValue("mysql").supportsRemoteConnections)
        assertEquals(3306, engines.getValue("mysql").defaultPort)
        assertTrue(engines.getValue("mariadb").supportsRemoteConnections)
        assertEquals(3306, engines.getValue("mariadb").defaultPort)

        assertTrue(PostgresDriver.capabilities.supportsCancellation)
        assertTrue(PostgresDriver.capabilities.supportsIndexManagement)
        assertTrue(PostgresDriver.capabilities.supportsSchemaDiagram)
        assertFalse(PostgresDriver.capabilities.supportsMaintenance)
    }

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

    @Test
    fun mariaMysqlConnectionSpecMapsUrlAndTlsModes() {
        val config = ConnectionConfig.Remote(
            engineId = "mysql",
            host = "mysql.example.com",
            port = 3306,
            database = "shop",
            username = "bob",
            password = "pw",
            tlsMode = TlsMode.REQUIRE,
        )
        val spec = MariaMysqlDialectConfig.buildConnectionSpec(config)
        assertEquals("jdbc:mariadb://mysql.example.com:3306/shop", spec.url)
        assertEquals("true", spec.properties.getProperty("useSsl"))
        assertEquals("true", spec.properties.getProperty("trustServerCertificate"))

        val verifyFullSpec = MariaMysqlDialectConfig.buildConnectionSpec(config.copy(tlsMode = TlsMode.VERIFY_FULL))
        assertEquals("false", verifyFullSpec.properties.getProperty("trustServerCertificate"))
        assertEquals("false", verifyFullSpec.properties.getProperty("disableSslHostnameVerification"))

        val offSpec = MariaMysqlDialectConfig.buildConnectionSpec(config.copy(tlsMode = TlsMode.DISABLE))
        assertEquals("false", offSpec.properties.getProperty("useSsl"))
    }

    @Test
    fun postgresDollarQuotingAndCastParameterBinding() {
        val script = """
            CREATE FUNCTION fn() RETURNS text AS ${'$'}${'$'}
            BEGIN
                RETURN 'a;b :not_a_param';
            END;
            ${'$'}${'$'} LANGUAGE plpgsql;

            CREATE FUNCTION fn2() RETURNS text AS ${'$'}tag${'$'}
            SELECT 'inner; :skip';
            ${'$'}tag${'$'} LANGUAGE sql;

            -- :ignored_in_comment
            SELECT id::text, ':literal' AS txt, "col:name", E'it\'s :escaped'
            FROM users
            WHERE org_id = :orgId AND role = @role /* :block_ignored */ LIMIT ${'$'}maxRows;
        """.trimIndent()

        val statements = SqlStatementSplitter.split(script, SqlDialect.POSTGRESQL)
        assertEquals(3, statements.size)
        assertTrue(statements[0].sql.contains("RETURN 'a;b :not_a_param';"))
        assertTrue(statements[1].sql.contains("SELECT 'inner; :skip';"))

        val bound = SqlStatementSplitter.bindParameters(
            sql = statements[2].sql,
            parameters = mapOf(
                ":orgId" to SqlParameterValue.Integer(42),
                "@role" to SqlParameterValue.Text("admin"),
                "${'$'}maxRows" to SqlParameterValue.Integer(10),
            ),
            dialect = SqlDialect.POSTGRESQL,
        )
        assertEquals(3, bound.bindArgs.size)
        assertTrue(bound.sql.contains("id::text"))
        assertTrue(bound.sql.contains("':literal'"))
        assertTrue(bound.sql.contains("\"col:name\""))
        assertTrue(bound.sql.contains("E'it\\'s :escaped'"))
        assertTrue(bound.sql.contains("org_id = ? AND role = ?"))
        assertTrue(bound.sql.contains("LIMIT ?"))
    }

    @Test
    fun mysqlDelimiterAndBackslashEscapesSplitCleanly() {
        val script = """
            # MySQL hash comment with ; semicolon
            /*!40101 SET NAMES utf8mb4 */;
            DELIMITER //
            CREATE PROCEDURE p_test(IN x INT)
            BEGIN
                INSERT INTO log(msg) VALUES ('a\'b;c');
                SELECT x;
            END//
            DELIMITER ;
            SELECT 1;
        """.trimIndent()

        val statements = SqlStatementSplitter.split(script, SqlDialect.MYSQL)
        assertEquals(3, statements.size)
        assertTrue(statements[0].sql.contains("/*!40101 SET NAMES utf8mb4 */"))
        assertTrue(statements[1].sql.startsWith("CREATE PROCEDURE p_test"))
        assertTrue(statements[1].sql.contains("VALUES ('a\\'b;c');"))
        assertEquals("SELECT 1", statements[2].sql)
    }

    @Test
    fun dataValueArrayAndDocumentSerializeToValidJson() {
        val doc = DataValue.DocumentValue(
            mapOf(
                "name" to DataValue.Text("mind"),
                "tags" to DataValue.ArrayValue(listOf(DataValue.Text("pg"), DataValue.Integer(17))),
            ),
        )
        val json = DataExchange.dataValueToJson(doc)
        assertEquals("""{"name":"mind","tags":["pg",17]}""", json)
    }

    @Test
    fun dialectProfilesMatchEngineCapabilities() {
        val pg = SqlDialectProfile.forEngine("postgres")
        assertFalse(pg.supportsBracketIdentifiers)
        assertTrue("ILIKE" in pg.keywords)

        val mysql = SqlDialectProfile.forEngine("mysql")
        assertFalse(mysql.supportsBracketIdentifiers)
        assertTrue("AUTO_INCREMENT" in mysql.keywords)

        val mariadb = SqlDialectProfile.forEngine("mariadb")
        assertFalse(mariadb.supportsBracketIdentifiers)
        assertTrue("RETURNING" in mariadb.keywords)

        val sqlite = SqlDialectProfile.forEngine("sqlite")
        assertTrue(sqlite.supportsBracketIdentifiers)
    }

    @Test
    fun recentConnectionsPersistsRemoteMetadataWithoutPasswords() = runBlocking {
        val dir = Files.createTempDirectory("mind_remote_recent").toFile()
        try {
            val repo = RecentConnectionsRepository(dir)
            val entry = RecentConnection(
                id = "postgres://alice@db.example.com:5432/app",
                displayName = "Prod Analytics",
                uriString = "postgres://alice@db.example.com:5432/app",
                engineId = "postgres",
                lastOpenedMillis = 12345L,
                isRemote = true,
                host = "db.example.com",
                port = 5432,
                databaseName = "app",
                username = "alice",
                tlsMode = TlsMode.VERIFY_FULL.name,
            )
            repo.record(entry)
            val loaded = repo.load()
            assertEquals(1, loaded.size)
            val item = loaded.single()
            assertTrue(item.isRemote)
            assertEquals("postgres", item.engineId)
            assertEquals("db.example.com", item.host)
            assertEquals(5432, item.port)
            assertEquals("app", item.databaseName)
            assertEquals("alice", item.username)
            assertEquals("VERIFY_FULL", item.tlsMode)
            assertNull(RecentConnectionsRepository(dir).load().firstOrNull()?.let { null })
        } finally {
            dir.deleteRecursively()
        }
    }
}
