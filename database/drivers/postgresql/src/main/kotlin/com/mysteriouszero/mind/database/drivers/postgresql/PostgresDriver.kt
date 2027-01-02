package com.mysteriouszero.mind.database.drivers.postgresql

import com.mysteriouszero.mind.database.api.ConnectionConfig
import com.mysteriouszero.mind.database.api.DatabaseCapabilities
import com.mysteriouszero.mind.database.api.DatabaseCategory
import com.mysteriouszero.mind.database.api.DatabaseDriver
import com.mysteriouszero.mind.database.api.DatabaseEngine
import com.mysteriouszero.mind.database.api.DatabaseExecutor
import com.mysteriouszero.mind.database.api.TlsMode
import com.mysteriouszero.mind.database.common.SqlDialect
import com.mysteriouszero.mind.database.common.SystemOrCustomCaSslSocketFactory
import com.mysteriouszero.mind.database.runtime.JdbcConnectionSpec
import com.mysteriouszero.mind.database.runtime.JdbcDialectConfig
import com.mysteriouszero.mind.database.runtime.JdbcRelationalExecutor
import java.sql.Driver
import java.util.Properties

private val postgresCapabilities = DatabaseCapabilities(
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
    override val sqlDialect: SqlDialect = SqlDialect.POSTGRESQL
    override val identifierQuote: Char = '"'
    override val defaultSchema: String? = null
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
            if (config.tlsMode == TlsMode.VERIFY_CA || config.tlsMode == TlsMode.VERIFY_FULL) {
                if (!config.caCertificatePem.isNullOrBlank()) {
                    setProperty("sslfactory", "org.postgresql.ssl.SingleCertValidatingFactory")
                    setProperty("sslfactoryarg", config.caCertificatePem)
                } else {
                    setProperty("sslfactory", SystemOrCustomCaSslSocketFactory::class.java.name)
                }
            }
        }
        val url = "jdbc:postgresql://${config.host.trim()}:${config.port}/${config.database.trim()}"
        return JdbcConnectionSpec(url = url, properties = props)
    }

    override fun listTriggersSql(database: String): String =
        "SELECT trigger_schema, trigger_name FROM information_schema.triggers " +
            "WHERE trigger_schema NOT IN ('pg_catalog', 'information_schema') " +
            "ORDER BY trigger_schema, trigger_name"

    override fun listMaterializedViewsSql(): String =
        "SELECT schemaname, matviewname FROM pg_matviews " +
            "WHERE schemaname NOT IN ('pg_catalog', 'information_schema') " +
            "ORDER BY schemaname, matviewname"
}

internal fun TlsMode.toPostgresSslMode(): String = when (this) {
    TlsMode.DISABLE -> "disable"
    TlsMode.PREFER -> "prefer"
    TlsMode.REQUIRE -> "require"
    TlsMode.VERIFY_CA -> "verify-ca"
    TlsMode.VERIFY_FULL -> "verify-full"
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

    override val capabilities: DatabaseCapabilities = postgresCapabilities

    override fun createExecutor(): DatabaseExecutor = JdbcRelationalExecutor(
        engine = engine,
        capabilities = capabilities,
        dialect = PostgresDialectConfig,
    )
}
