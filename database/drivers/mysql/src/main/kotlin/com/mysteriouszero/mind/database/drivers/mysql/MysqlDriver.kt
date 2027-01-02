package com.mysteriouszero.mind.database.drivers.mysql

import com.mysteriouszero.mind.database.api.DatabaseCapabilities
import com.mysteriouszero.mind.database.api.DatabaseCategory
import com.mysteriouszero.mind.database.api.DatabaseDriver
import com.mysteriouszero.mind.database.api.DatabaseEngine
import com.mysteriouszero.mind.database.api.DatabaseExecutor
import com.mysteriouszero.mind.database.common.SqlDialect
import com.mysteriouszero.mind.database.drivers.mariadb.MariaMysqlDialectConfig
import com.mysteriouszero.mind.database.runtime.JdbcDialectConfig
import com.mysteriouszero.mind.database.runtime.JdbcRelationalExecutor

private val mysqlCapabilities = DatabaseCapabilities(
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

/**
 * MySQL driver backed by MariaDB Connector/J (wire-protocol compatible with MySQL 5.7/8.x).
 * Uses `SqlDialect.MYSQL` for SQL splitting/parameter parsing and `MariaMysqlDialectConfig` for JDBC/TLS.
 */
object MysqlDriver : DatabaseDriver {
    override val engine: DatabaseEngine = DatabaseEngine(
        id = "mysql",
        displayName = "MySQL",
        category = DatabaseCategory.RELATIONAL,
        defaultQueryLanguage = "sql",
        defaultPort = 3306,
        supportsRemoteConnections = true,
    )

    override val capabilities: DatabaseCapabilities = mysqlCapabilities

    override fun createExecutor(): DatabaseExecutor = JdbcRelationalExecutor(
        engine = engine,
        capabilities = capabilities,
        dialect = object : JdbcDialectConfig by MariaMysqlDialectConfig {
            override val sqlDialect: SqlDialect = SqlDialect.MYSQL
        },
    )
}
