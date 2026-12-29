package com.mysteriouszero.mind.feature.database.data

import com.mysteriouszero.mind.feature.database.domain.ConnectionConfig
import com.mysteriouszero.mind.feature.database.domain.DatabaseCapabilities
import com.mysteriouszero.mind.feature.database.domain.DatabaseCategory
import com.mysteriouszero.mind.feature.database.domain.DatabaseDriver
import com.mysteriouszero.mind.feature.database.domain.DatabaseEngine
import com.mysteriouszero.mind.feature.database.domain.DatabaseExecutor
import com.mysteriouszero.mind.feature.database.domain.TlsMode
import java.sql.Driver
import java.util.Properties

private val relationalRemoteCapabilities = DatabaseCapabilities(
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

internal object PostgresDialectConfig : JdbcDialectConfig {
    override val identifierQuote: Char = '"'
    override val defaultSchema: String = "public"
    override val systemSchemas: Set<String> = setOf("pg_catalog", "information_schema", "pg_toast")
    override val supportsIfNotExistsOnCreateIndex: Boolean = true
    override val supportsPartialIndexWhere: Boolean = true
    override val dropIndexRequiresTable: Boolean = false

    override fun createDriver(): Driver = org.postgresql.Driver()

    override fun buildConnectionSpec(config: ConnectionConfig.Remote): JdbcConnectionSpec {
        val props = Properties().apply {
            setProperty("user", config.username)
            setProperty("password", config.password)
            setProperty("sslmode", config.tlsMode.toPostgresSslMode())
            setProperty("connectTimeout", "10")
            setProperty("socketTimeout", "30")
            setProperty("ApplicationName", "Mind")
        }
        val url = "jdbc:postgresql://${config.host.trim()}:${config.port}/${config.database.trim()}"
        return JdbcConnectionSpec(url = url, properties = props)
    }

    override fun listTriggersSql(database: String): String =
        "SELECT trigger_schema, trigger_name FROM information_schema.triggers " +
            "WHERE trigger_schema NOT IN ('pg_catalog', 'information_schema') " +
            "ORDER BY trigger_schema, trigger_name"
}

internal object MariaMysqlDialectConfig : JdbcDialectConfig {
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
            when (config.tlsMode) {
                TlsMode.DISABLE -> setProperty("useSsl", "false")
                TlsMode.PREFER, TlsMode.REQUIRE -> {
                    setProperty("useSsl", "true")
                    setProperty("trustServerCertificate", "true")
                    setProperty("disableSslHostnameVerification", "true")
                }
                TlsMode.VERIFY_CA -> {
                    setProperty("useSsl", "true")
                    setProperty("trustServerCertificate", "false")
                    setProperty("disableSslHostnameVerification", "true")
                }
                TlsMode.VERIFY_FULL -> {
                    setProperty("useSsl", "true")
                    setProperty("trustServerCertificate", "false")
                    setProperty("disableSslHostnameVerification", "false")
                }
            }
        }
        val url = "jdbc:mariadb://${config.host.trim()}:${config.port}/${config.database.trim()}"
        return JdbcConnectionSpec(url = url, properties = props)
    }

    override fun listTriggersSql(database: String): String {
        val escapedDb = database.replace("'", "''")
        return "SELECT TRIGGER_SCHEMA, TRIGGER_NAME FROM information_schema.TRIGGERS " +
            "WHERE TRIGGER_SCHEMA = '$escapedDb' ORDER BY TRIGGER_NAME"
    }
}

object PostgresDriver : DatabaseDriver {
    override val engine: DatabaseEngine = DatabaseEngine(
        id = "postgres",
        displayName = "PostgreSQL",
        category = DatabaseCategory.RELATIONAL,
        defaultQueryLanguage = "sql",
        defaultPort = 5432,
        supportsRemoteConnections = true,
    )

    override val capabilities: DatabaseCapabilities = relationalRemoteCapabilities

    override fun createExecutor(): DatabaseExecutor = JdbcRelationalExecutor(
        engine = engine,
        capabilities = capabilities,
        dialect = PostgresDialectConfig,
    )
}

object MysqlDriver : DatabaseDriver {
    override val engine: DatabaseEngine = DatabaseEngine(
        id = "mysql",
        displayName = "MySQL",
        category = DatabaseCategory.RELATIONAL,
        defaultQueryLanguage = "sql",
        defaultPort = 3306,
        supportsRemoteConnections = true,
    )

    override val capabilities: DatabaseCapabilities = relationalRemoteCapabilities

    override fun createExecutor(): DatabaseExecutor = JdbcRelationalExecutor(
        engine = engine,
        capabilities = capabilities,
        dialect = MariaMysqlDialectConfig,
    )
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

    override val capabilities: DatabaseCapabilities = relationalRemoteCapabilities

    override fun createExecutor(): DatabaseExecutor = JdbcRelationalExecutor(
        engine = engine,
        capabilities = capabilities,
        dialect = MariaMysqlDialectConfig,
    )
}
