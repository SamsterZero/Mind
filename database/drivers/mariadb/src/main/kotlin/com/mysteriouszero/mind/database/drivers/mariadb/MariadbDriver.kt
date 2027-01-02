package com.mysteriouszero.mind.database.drivers.mariadb

import com.mysteriouszero.mind.database.api.ConnectionConfig
import com.mysteriouszero.mind.database.api.DatabaseCapabilities
import com.mysteriouszero.mind.database.api.DatabaseCategory
import com.mysteriouszero.mind.database.api.DatabaseDriver
import com.mysteriouszero.mind.database.api.DatabaseEngine
import com.mysteriouszero.mind.database.api.DatabaseExecutor
import com.mysteriouszero.mind.database.api.TlsMode
import com.mysteriouszero.mind.database.common.SqlDialect
import com.mysteriouszero.mind.database.runtime.JdbcConnectionSpec
import com.mysteriouszero.mind.database.runtime.JdbcDialectConfig
import com.mysteriouszero.mind.database.runtime.JdbcRelationalExecutor
import java.sql.Connection
import java.sql.Driver
import java.sql.SQLNonTransientConnectionException
import java.util.Properties

private val mariadbCapabilities = DatabaseCapabilities(
    queryLanguages = setOf("sql"),
    supportsTransactions = true,
    supportsParameters = true,
    supportsCancellation = true,
    supportsSchemaInspection = true,
    supportsDataBrowsing = true,
    supportsDataMutation = true,
    supportsAtomicBatchImport = true,
    supportsIndexInspection = true,
    supportsIndexManagement = true,
    supportsSchemaDiagram = true,
    supportsMaintenance = false,
)

object MariaMysqlDialectConfig : JdbcDialectConfig {
    override val sqlDialect: SqlDialect = SqlDialect.MARIADB
    override val identifierQuote: Char = '`'
    override val defaultSchema: String? = null
    override val systemSchemas: Set<String> = setOf("information_schema", "mysql", "performance_schema", "sys")
    override val supportsIfNotExistsOnCreateIndex: Boolean = false
    override val supportsPartialIndexWhere: Boolean = false
    override val dropIndexRequiresTable: Boolean = true

    override fun createDriver(): Driver = org.mariadb.jdbc.Driver()

    override fun buildConnectionSpec(config: ConnectionConfig.Remote): JdbcConnectionSpec {
        val props = Properties().apply {
            setProperty("user", config.username)
            setProperty("password", config.password)
            setProperty("connectTimeout", "10000")
            setProperty("socketTimeout", "30000")
            setProperty("allowMultiQueries", "false")
            when (config.tlsMode) {
                TlsMode.DISABLE -> setProperty("useSsl", "false")
                TlsMode.PREFER, TlsMode.REQUIRE -> {
                    setProperty("useSsl", "true")
                    setProperty("enabledSslProtocolSuites", "TLSv1.2,TLSv1.3")
                    setProperty("trustServerCertificate", "true")
                    setProperty("disableSslHostnameVerification", "true")
                }
                TlsMode.VERIFY_CA -> {
                    setProperty("useSsl", "true")
                    setProperty("enabledSslProtocolSuites", "TLSv1.2,TLSv1.3")
                    setProperty("trustServerCertificate", "false")
                    setProperty("disableSslHostnameVerification", "true")
                    if (!config.caCertificatePem.isNullOrBlank()) {
                        setProperty("serverSslCert", config.caCertificatePem)
                    }
                }
                TlsMode.VERIFY_FULL -> {
                    setProperty("useSsl", "true")
                    setProperty("enabledSslProtocolSuites", "TLSv1.2,TLSv1.3")
                    setProperty("trustServerCertificate", "false")
                    setProperty("disableSslHostnameVerification", "false")
                    if (!config.caCertificatePem.isNullOrBlank()) {
                        setProperty("serverSslCert", config.caCertificatePem)
                    }
                }
            }
        }
        val url = "jdbc:mariadb://${config.host.trim()}:${config.port}/${config.database.trim()}"
        return JdbcConnectionSpec(url = url, properties = props)
    }

    override fun connectWithFallback(
        driver: Driver,
        config: ConnectionConfig.Remote,
    ): Connection {
        val primarySpec = buildConnectionSpec(config)
        return try {
            driver.connect(primarySpec.url, primarySpec.properties)
                ?: throw SQLNonTransientConnectionException("Driver returned null connection.")
        } catch (e: Exception) {
            if (config.tlsMode == TlsMode.PREFER && isTlsUnsupportedFailure(e)) {
                val plaintextSpec = buildConnectionSpec(config.copy(tlsMode = TlsMode.DISABLE))
                driver.connect(plaintextSpec.url, plaintextSpec.properties)
                    ?: throw e
            } else {
                throw e
            }
        }
    }

    private fun isTlsUnsupportedFailure(e: Throwable): Boolean {
        val msg = generateSequence(e) { it.cause }
            .mapNotNull { it.message?.lowercase() }
            .joinToString(" ")
        return msg.contains("ssl") &&
            (msg.contains("does not support") || msg.contains("not enabled") || msg.contains("handshake"))
    }

    override fun listTriggersSql(database: String): String {
        val escapedDb = database.replace("'", "''")
        return "SELECT TRIGGER_SCHEMA, TRIGGER_NAME FROM information_schema.TRIGGERS " +
            "WHERE TRIGGER_SCHEMA = '$escapedDb' ORDER BY TRIGGER_NAME"
    }
}

object MariadbDriver : DatabaseDriver {
    override val engine: DatabaseEngine = DatabaseEngine(
        id = "mariadb",
        displayName = "MariaDB",
        category = DatabaseCategory.RELATIONAL,
        defaultQueryLanguage = "sql",
        defaultPort = 3306,
        supportsRemoteConnections = true,
    )

    override val capabilities: DatabaseCapabilities = mariadbCapabilities

    override fun createExecutor(): DatabaseExecutor = JdbcRelationalExecutor(
        engine = engine,
        capabilities = capabilities,
        dialect = MariaMysqlDialectConfig,
    )
}
