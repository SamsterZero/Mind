package com.mysteriouszero.mind.feature.database.data

import com.mysteriouszero.mind.feature.database.domain.CellValue
import com.mysteriouszero.mind.feature.database.domain.ConnectionConfig
import com.mysteriouszero.mind.feature.database.domain.CreateIndexRequest
import com.mysteriouszero.mind.feature.database.domain.DataImportResult
import com.mysteriouszero.mind.feature.database.domain.DataRecord
import com.mysteriouszero.mind.feature.database.domain.DataValue
import com.mysteriouszero.mind.feature.database.domain.DatabaseCapabilities
import com.mysteriouszero.mind.feature.database.domain.DatabaseConnectionInfo
import com.mysteriouszero.mind.feature.database.domain.DatabaseDataProvider
import com.mysteriouszero.mind.feature.database.domain.DatabaseDiagramProvider
import com.mysteriouszero.mind.feature.database.domain.DatabaseEngine
import com.mysteriouszero.mind.feature.database.domain.DatabaseIndexInfo
import com.mysteriouszero.mind.feature.database.domain.DatabaseIndexManager
import com.mysteriouszero.mind.feature.database.domain.DatabaseIndexProvider
import com.mysteriouszero.mind.feature.database.domain.DatabaseMetadataProvider
import com.mysteriouszero.mind.feature.database.domain.DatabaseObject
import com.mysteriouszero.mind.feature.database.domain.DatabaseObjectDetails
import com.mysteriouszero.mind.feature.database.domain.DatabaseObjectField
import com.mysteriouszero.mind.feature.database.domain.DatabaseObjectKind
import com.mysteriouszero.mind.feature.database.domain.ImportAtomicityPolicy
import com.mysteriouszero.mind.feature.database.domain.ObjectDataPage
import com.mysteriouszero.mind.feature.database.domain.QueryExecutionSummary
import com.mysteriouszero.mind.feature.database.domain.QueryResult
import com.mysteriouszero.mind.feature.database.domain.RecordKey
import com.mysteriouszero.mind.feature.database.domain.RelationshipCardinality
import com.mysteriouszero.mind.feature.database.domain.SchemaDiagram
import com.mysteriouszero.mind.feature.database.domain.SchemaRelationship
import com.mysteriouszero.mind.feature.database.domain.SchemaTableNode
import com.mysteriouszero.mind.feature.database.domain.SqlExecutor
import com.mysteriouszero.mind.feature.database.domain.SqlParameterValue
import com.mysteriouszero.mind.feature.database.domain.SqlStatementSplitter
import com.mysteriouszero.mind.feature.database.domain.TlsMode
import java.io.File
import java.sql.Connection
import java.sql.DatabaseMetaData
import java.sql.Driver
import java.sql.PreparedStatement
import java.sql.ResultSet
import java.sql.SQLException
import java.sql.Statement
import java.sql.Types
import java.util.Properties
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class JdbcConnectionSpec(
    val url: String,
    val properties: Properties,
)

interface JdbcDialectConfig {
    val identifierQuote: Char
    val defaultSchema: String?
    val systemSchemas: Set<String>
    val supportsIfNotExistsOnCreateIndex: Boolean
    val supportsPartialIndexWhere: Boolean
    val dropIndexRequiresTable: Boolean

    fun createDriver(): Driver
    fun buildConnectionSpec(config: ConnectionConfig.Remote): JdbcConnectionSpec
    fun listTriggersSql(database: String): String? = null
}

internal data class RewrittenParameterizedSql(
    val sql: String,
    val parameterNames: List<String>,
)

internal object NamedSqlParameterRewriter {
    fun rewrite(sql: String): RewrittenParameterizedSql {
        val out = StringBuilder(sql.length)
        val names = mutableListOf<String>()
        var i = 0
        val n = sql.length
        while (i < n) {
            val ch = sql[i]
            when {
                ch == '\'' -> {
                    val end = scanQuoted(sql, i, '\'')
                    out.append(sql, i, end)
                    i = end
                }
                ch == '"' -> {
                    val end = scanQuoted(sql, i, '"')
                    out.append(sql, i, end)
                    i = end
                }
                ch == '`' -> {
                    val end = scanQuoted(sql, i, '`')
                    out.append(sql, i, end)
                    i = end
                }
                ch == '-' && i + 1 < n && sql[i + 1] == '-' -> {
                    val nl = sql.indexOf('\n', i + 2).let { if (it == -1) n else it + 1 }
                    out.append(sql, i, nl)
                    i = nl
                }
                ch == '/' && i + 1 < n && sql[i + 1] == '*' -> {
                    val close = sql.indexOf("*/", i + 2).let { if (it == -1) n else it + 2 }
                    out.append(sql, i, close)
                    i = close
                }
                (ch == ':' || ch == '@' || ch == '$') && i + 1 < n && isParamStart(sql[i + 1]) -> {
                    // Avoid treating PostgreSQL cast '::type' as a named parameter.
                    if (ch == ':' && i > 0 && sql[i - 1] == ':') {
                        out.append(ch)
                        i++
                    } else if (ch == ':' && i + 1 < n && sql[i + 1] == ':') {
                        out.append("::")
                        i += 2
                    } else {
                        var end = i + 2
                        while (end < n && isParamPart(sql[end])) end++
                        names += sql.substring(i + 1, end)
                        out.append('?')
                        i = end
                    }
                }
                else -> {
                    out.append(ch)
                    i++
                }
            }
        }
        return RewrittenParameterizedSql(out.toString(), names)
    }

    private fun scanQuoted(sql: String, start: Int, quote: Char): Int {
        var i = start + 1
        while (i < sql.length) {
            if (sql[i] == quote) {
                if (i + 1 < sql.length && sql[i + 1] == quote) {
                    i += 2
                } else {
                    return i + 1
                }
            } else if (quote == '\'' && sql[i] == '\\' && i + 1 < sql.length) {
                i += 2
            } else {
                i++
            }
        }
        return sql.length
    }

    private fun isParamStart(c: Char): Boolean = c.isLetter() || c == '_'
    private fun isParamPart(c: Char): Boolean = c.isLetterOrDigit() || c == '_'
}

/**
 * Shared JDBC-backed relational [SqlExecutor] supporting PostgreSQL, MySQL, and MariaDB
 * via [JdbcDialectConfig] without duplicating execution, metadata, or data-browsing logic.
 */
class JdbcRelationalExecutor(
    override val engine: DatabaseEngine,
    override val capabilities: DatabaseCapabilities,
    private val dialect: JdbcDialectConfig,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : SqlExecutor,
    DatabaseMetadataProvider,
    DatabaseDataProvider,
    DatabaseIndexProvider,
    DatabaseIndexManager,
    DatabaseDiagramProvider {

    private val mutex = Mutex()
    private val activeStatement = AtomicReference<Statement?>(null)

    @Volatile
    private var connection: Connection? = null

    @Volatile
    private var currentConfig: ConnectionConfig.Remote? = null

    private val _activeConnection = MutableStateFlow<DatabaseConnectionInfo?>(null)
    override val activeConnection: StateFlow<DatabaseConnectionInfo?> = _activeConnection.asStateFlow()

    override suspend fun open(config: ConnectionConfig): DatabaseConnectionInfo = withContext(ioDispatcher) {
        val remote = config as? ConnectionConfig.Remote
            ?: throw UnsupportedOperationException("${engine.displayName} requires a remote server connection.")
        mutex.withLock {
            runCatching { connection?.close() }
            connection = null

            val spec = dialect.buildConnectionSpec(remote)
            val driver = dialect.createDriver()
            val conn = driver.connect(spec.url, spec.properties)
                ?: throw SQLException("Driver ${engine.displayName} returned null connection for ${remote.host}:${remote.port}")
            conn.autoCommit = true
            connection = conn
            currentConfig = remote

            val label = remote.displayNameOverride?.takeIf { it.isNotBlank() }
                ?: "${remote.database}@${remote.host}:${remote.port}"
            val info = DatabaseConnectionInfo(
                id = "${engine.id}://${remote.username}@${remote.host}:${remote.port}/${remote.database}",
                displayName = label,
                path = "${remote.host}:${remote.port}/${remote.database}",
                isInMemory = false,
                engineId = engine.id,
                isRemote = true,
            )
            _activeConnection.value = info
            info
        }
    }

    override suspend fun openOrCreateDatabase(file: File): DatabaseConnectionInfo {
        throw UnsupportedOperationException("${engine.displayName} does not support local file databases.")
    }

    override suspend fun openInMemory(name: String): DatabaseConnectionInfo {
        throw UnsupportedOperationException("${engine.displayName} does not support in-memory databases.")
    }

    override suspend fun close() {
        withContext(ioDispatcher) {
            mutex.withLock {
                activeStatement.getAndSet(null)?.let { runCatching { it.cancel() } }
                runCatching { connection?.close() }
                connection = null
                currentConfig = null
                _activeConnection.value = null
            }
        }
    }

    override suspend fun executeScript(
        sql: String,
        parameters: Map<String, SqlParameterValue>,
        maxRows: Int,
        onCancelHook: ((() -> Unit) -> Unit)?,
    ): QueryExecutionSummary = withContext(ioDispatcher) {
        mutex.withLock {
            val conn = connection ?: return@withLock QueryExecutionSummary(
                results = listOf(
                    QueryResult.Error(
                        message = "No active ${engine.displayName} connection.",
                        statementSql = sql,
                        statementStartOffset = 0,
                        durationMs = 0L,
                    ),
                ),
                totalDurationMs = 0L,
            )

            val statements = SqlStatementSplitter.split(sql)
            if (statements.isEmpty()) {
                return@withLock QueryExecutionSummary(emptyList(), 0L)
            }

            onCancelHook?.invoke {
                activeStatement.get()?.let { stmt ->
                    runCatching { stmt.cancel() }
                }
            }

            val results = mutableListOf<QueryResult>()
            val totalStart = System.nanoTime()

            for (stmtChunk in statements) {
                val stmtStart = System.nanoTime()
                val rewritten = NamedSqlParameterRewriter.rewrite(stmtChunk.sql)
                val result = try {
                    if (rewritten.parameterNames.isEmpty()) {
                        conn.createStatement().use { stmt ->
                            activeStatement.set(stmt)
                            val hasResultSet = stmt.execute(rewritten.sql)
                            extractStatementResult(stmt, hasResultSet, maxRows, stmtStart)
                        }
                    } else {
                        conn.prepareStatement(rewritten.sql).use { pstmt ->
                            activeStatement.set(pstmt)
                            bindParameters(pstmt, rewritten.parameterNames, parameters)
                            val hasResultSet = pstmt.execute()
                            extractStatementResult(pstmt, hasResultSet, maxRows, stmtStart)
                        }
                    }
                } catch (e: SQLException) {
                    QueryResult.Error(
                        message = e.message ?: "SQL execution failed",
                        statementSql = stmtChunk.sql,
                        statementStartOffset = stmtChunk.startOffset,
                        durationMs = elapsedMs(stmtStart),
                    )
                } finally {
                    activeStatement.set(null)
                }

                results += result
                if (result is QueryResult.Error) break
            }

            QueryExecutionSummary(
                results = results,
                totalDurationMs = elapsedMs(totalStart),
            )
        }
    }

    override suspend fun listObjects(): List<DatabaseObject> = withContext(ioDispatcher) {
        mutex.withLock {
            val conn = connection ?: return@withLock emptyList()
            val meta = conn.metaData
            val catalog = conn.catalog?.takeIf { it.isNotBlank() }
            val objects = mutableListOf<DatabaseObject>()

            meta.getTables(catalog, dialect.defaultSchema, "%", arrayOf("TABLE", "VIEW")).use { rs ->
                while (rs.next()) {
                    val schema = rs.getString("TABLE_SCHEM")?.takeIf { it.isNotBlank() }
                    if (schema != null && schema.lowercase() in dialect.systemSchemas) continue
                    val name = rs.getString("TABLE_NAME") ?: continue
                    val tableType = rs.getString("TABLE_TYPE")?.uppercase() ?: "TABLE"
                    val kind = if (tableType.contains("VIEW")) {
                        DatabaseObjectKind.VIEW
                    } else {
                        DatabaseObjectKind.TABLE
                    }
                    objects += DatabaseObject(name = name, kind = kind, schema = schema)
                }
            }

            val triggerSql = currentConfig?.database?.let { dialect.listTriggersSql(it) }
            if (triggerSql != null) {
                runCatching {
                    conn.createStatement().use { stmt ->
                        stmt.executeQuery(triggerSql).use { rs ->
                            while (rs.next()) {
                                val schema = rs.getString(1)?.takeIf { it.isNotBlank() }
                                val name = rs.getString(2) ?: continue
                                objects += DatabaseObject(
                                    name = name,
                                    kind = DatabaseObjectKind.TRIGGER,
                                    schema = schema,
                                )
                            }
                        }
                    }
                }
            }

            objects.sortedWith(compareBy({ it.kind.ordinal }, { it.schema ?: "" }, { it.name.lowercase() }))
        }
    }

    override suspend fun describeObject(obj: DatabaseObject): DatabaseObjectDetails? = withContext(ioDispatcher) {
        mutex.withLock {
            val conn = connection ?: return@withLock null
            val meta = conn.metaData
            val catalog = conn.catalog?.takeIf { it.isNotBlank() }
            val schema = obj.schema ?: dialect.defaultSchema

            val primaryKeys = mutableSetOf<String>()
            if (obj.kind == DatabaseObjectKind.TABLE) {
                meta.getPrimaryKeys(catalog, schema, obj.name).use { rs ->
                    while (rs.next()) {
                        rs.getString("COLUMN_NAME")?.let { primaryKeys += it }
                    }
                }
            }

            val fields = mutableListOf<DatabaseObjectField>()
            if (obj.kind == DatabaseObjectKind.TABLE || obj.kind == DatabaseObjectKind.VIEW) {
                meta.getColumns(catalog, schema, obj.name, "%").use { rs ->
                    while (rs.next()) {
                        val colName = rs.getString("COLUMN_NAME") ?: continue
                        val typeName = rs.getString("TYPE_NAME") ?: "TEXT"
                        val nullable = rs.getInt("NULLABLE") != DatabaseMetaData.columnNoNulls
                        val defaultVal = rs.getString("COLUMN_DEF")
                        val isGenerated = runCatching {
                            rs.getString("IS_GENERATEDCOLUMN")?.equals("YES", ignoreCase = true) == true
                        }.getOrDefault(false)
                        fields += DatabaseObjectField(
                            name = colName,
                            type = typeName,
                            nullable = nullable,
                            isPrimaryKey = colName in primaryKeys,
                            defaultValue = defaultVal,
                            isGenerated = isGenerated,
                        )
                    }
                }
            }

            DatabaseObjectDetails(
                obj = obj,
                fields = fields,
                rowCountEstimate = null,
                definitionSql = null,
            )
        }
    }

    override suspend fun listIndexes(tableName: String?): List<DatabaseIndexInfo> = withContext(ioDispatcher) {
        mutex.withLock {
            val conn = connection ?: return@withLock emptyList()
            val meta = conn.metaData
            val catalog = conn.catalog?.takeIf { it.isNotBlank() }
            val tables = if (tableName != null) {
                listOf(DatabaseObject(tableName, DatabaseObjectKind.TABLE, dialect.defaultSchema))
            } else {
                val list = mutableListOf<DatabaseObject>()
                meta.getTables(catalog, dialect.defaultSchema, "%", arrayOf("TABLE")).use { rs ->
                    while (rs.next()) {
                        val schema = rs.getString("TABLE_SCHEM")?.takeIf { it.isNotBlank() }
                        if (schema != null && schema.lowercase() in dialect.systemSchemas) continue
                        val name = rs.getString("TABLE_NAME") ?: continue
                        list += DatabaseObject(name, DatabaseObjectKind.TABLE, schema)
                    }
                }
                list
            }

            val result = mutableListOf<DatabaseIndexInfo>()
            for (table in tables) {
                val grouped = linkedMapOf<String, MutableList<Pair<Int, String>>>()
                val uniqueMap = mutableMapOf<String, Boolean>()
                runCatching {
                    meta.getIndexInfo(catalog, table.schema ?: dialect.defaultSchema, table.name, false, true).use { rs ->
                        while (rs.next()) {
                            val type = rs.getShort("TYPE").toInt()
                            if (type == DatabaseMetaData.tableIndexStatistic.toInt()) continue
                            val idxName = rs.getString("INDEX_NAME") ?: continue
                            val colName = rs.getString("COLUMN_NAME") ?: continue
                            val ordinal = rs.getShort("ORDINAL_POSITION").toInt()
                            val nonUnique = rs.getBoolean("NON_UNIQUE")
                            uniqueMap[idxName] = !nonUnique
                            grouped.getOrPut(idxName) { mutableListOf() }.add(ordinal to colName)
                        }
                    }
                }
                for ((idxName, cols) in grouped) {
                    result += DatabaseIndexInfo(
                        name = idxName,
                        tableName = table.name,
                        columns = cols.sortedBy { it.first }.map { it.second },
                        isUnique = uniqueMap[idxName] == true,
                    )
                }
            }
            result.sortedWith(compareBy({ it.tableName.lowercase() }, { it.name.lowercase() }))
        }
    }

    override suspend fun createIndex(request: CreateIndexRequest): Result<Unit> = withContext(ioDispatcher) {
        mutex.withLock {
            val conn = connection ?: return@withLock Result.failure(IllegalStateException("No active connection."))
            if (request.indexName.isBlank() || request.tableName.isBlank() || request.columns.isEmpty()) {
                return@withLock Result.failure(IllegalArgumentException("Index name, table, and columns are required."))
            }
            runCatching {
                val uniqueSql = if (request.isUnique) "UNIQUE " else ""
                val ifNotExistsSql = if (request.ifNotExists && dialect.supportsIfNotExistsOnCreateIndex) "IF NOT EXISTS " else ""
                val colsSql = request.columns.joinToString(", ") { quoteIdent(it) }
                val whereSql = if (dialect.supportsPartialIndexWhere && !request.whereClause.isNullOrBlank()) {
                    " WHERE ${request.whereClause.trim()}"
                } else {
                    ""
                }
                val sql = "CREATE ${uniqueSql}INDEX $ifNotExistsSql${quoteIdent(request.indexName)} " +
                    "ON ${quoteIdent(request.tableName)} ($colsSql)$whereSql"
                conn.createStatement().use { it.execute(sql) }
                Unit
            }
        }
    }

    override suspend fun dropIndex(indexName: String, ifExists: Boolean): Result<Unit> = withContext(ioDispatcher) {
        val ownerTable = if (dialect.dropIndexRequiresTable) {
            listIndexes().firstOrNull { it.name.equals(indexName, ignoreCase = true) }?.tableName
        } else {
            null
        }
        mutex.withLock {
            val conn = connection ?: return@withLock Result.failure(IllegalStateException("No active connection."))
            runCatching {
                val sql = if (dialect.dropIndexRequiresTable) {
                    val table = ownerTable
                        ?: throw IllegalArgumentException("Could not determine table for index '$indexName'.")
                    "DROP INDEX ${quoteIdent(indexName)} ON ${quoteIdent(table)}"
                } else {
                    val ifExistsSql = if (ifExists) "IF EXISTS " else ""
                    "DROP INDEX $ifExistsSql${quoteIdent(indexName)}"
                }
                conn.createStatement().use { it.execute(sql) }
                Unit
            }
        }
    }

    override suspend fun loadSchemaDiagram(): SchemaDiagram = withContext(ioDispatcher) {
        mutex.withLock {
            val conn = connection ?: return@withLock SchemaDiagram(emptyList(), emptyList())
            val meta = conn.metaData
            val catalog = conn.catalog?.takeIf { it.isNotBlank() }

            val tableObjs = mutableListOf<DatabaseObject>()
            meta.getTables(catalog, dialect.defaultSchema, "%", arrayOf("TABLE")).use { rs ->
                while (rs.next()) {
                    val schema = rs.getString("TABLE_SCHEM")?.takeIf { it.isNotBlank() }
                    if (schema != null && schema.lowercase() in dialect.systemSchemas) continue
                    val name = rs.getString("TABLE_NAME") ?: continue
                    tableObjs += DatabaseObject(name, DatabaseObjectKind.TABLE, schema)
                }
            }

            val nodes = mutableListOf<SchemaTableNode>()
            val fieldsByTable = mutableMapOf<String, List<DatabaseObjectField>>()
            val uniqueColSetsByTable = mutableMapOf<String, Set<Set<String>>>()

            for (tbl in tableObjs) {
                val schema = tbl.schema ?: dialect.defaultSchema
                val pks = mutableSetOf<String>()
                meta.getPrimaryKeys(catalog, schema, tbl.name).use { rs ->
                    while (rs.next()) {
                        rs.getString("COLUMN_NAME")?.let { pks += it }
                    }
                }
                val fields = mutableListOf<DatabaseObjectField>()
                meta.getColumns(catalog, schema, tbl.name, "%").use { rs ->
                    while (rs.next()) {
                        val col = rs.getString("COLUMN_NAME") ?: continue
                        fields += DatabaseObjectField(
                            name = col,
                            type = rs.getString("TYPE_NAME") ?: "TEXT",
                            nullable = rs.getInt("NULLABLE") != DatabaseMetaData.columnNoNulls,
                            isPrimaryKey = col in pks,
                            defaultValue = rs.getString("COLUMN_DEF"),
                        )
                    }
                }
                fieldsByTable[tbl.name] = fields
                val uniqueSets = mutableSetOf<Set<String>>()
                if (pks.isNotEmpty()) uniqueSets += pks
                val idxCols = mutableMapOf<String, MutableSet<String>>()
                runCatching {
                    meta.getIndexInfo(catalog, schema, tbl.name, true, true).use { rs ->
                        while (rs.next()) {
                            val idx = rs.getString("INDEX_NAME") ?: continue
                            val col = rs.getString("COLUMN_NAME") ?: continue
                            idxCols.getOrPut(idx) { mutableSetOf() }.add(col)
                        }
                    }
                }
                uniqueSets += idxCols.values
                uniqueColSetsByTable[tbl.name] = uniqueSets
                nodes += SchemaTableNode(obj = tbl, fields = fields, entityId = tbl.stableId)
            }

            val entityIdByTable = nodes.associate { it.obj.name to it.entityId }
            val relationships = mutableListOf<SchemaRelationship>()

            for (tbl in tableObjs) {
                val schema = tbl.schema ?: dialect.defaultSchema
                data class FkAcc(
                    val pkTable: String,
                    val pairs: MutableList<Triple<Int, String, String>> = mutableListOf(),
                    val updateRule: Short = 0,
                    val deleteRule: Short = 0,
                )
                val grouped = linkedMapOf<String, FkAcc>()
                runCatching {
                    meta.getImportedKeys(catalog, schema, tbl.name).use { rs ->
                        while (rs.next()) {
                            val fkName = rs.getString("FK_NAME")
                                ?: "${tbl.name}_${rs.getString("PKTABLE_NAME")}_${rs.getString("FKCOLUMN_NAME")}"
                            val pkTable = rs.getString("PKTABLE_NAME") ?: continue
                            val fkCol = rs.getString("FKCOLUMN_NAME") ?: continue
                            val pkCol = rs.getString("PKCOLUMN_NAME") ?: continue
                            val seq = rs.getShort("KEY_SEQ").toInt()
                            val acc = grouped.getOrPut(fkName) {
                                FkAcc(
                                    pkTable = pkTable,
                                    updateRule = rs.getShort("UPDATE_RULE"),
                                    deleteRule = rs.getShort("DELETE_RULE"),
                                )
                            }
                            acc.pairs += Triple(seq, fkCol, pkCol)
                        }
                    }
                }

                for ((fkName, acc) in grouped) {
                    val sorted = acc.pairs.sortedBy { it.first }
                    val fromCols = sorted.map { it.second }
                    val toCols = sorted.map { it.third }
                    val fromSet = fromCols.toSet()
                    val isOneToOne = uniqueColSetsByTable[tbl.name]?.any { it == fromSet } == true
                    val isOptional = fieldsByTable[tbl.name]
                        ?.filter { it.name in fromSet }
                        ?.any { it.nullable } == true
                    relationships += SchemaRelationship(
                        id = "${tbl.stableId}:$fkName",
                        fromEntityId = entityIdByTable[tbl.name] ?: "${DatabaseObjectKind.TABLE.name}:${tbl.name}",
                        toEntityId = entityIdByTable[acc.pkTable] ?: "${DatabaseObjectKind.TABLE.name}:${acc.pkTable}",
                        fromTable = tbl.name,
                        fromColumns = fromCols,
                        toTable = acc.pkTable,
                        toColumns = toCols,
                        cardinality = if (isOneToOne) RelationshipCardinality.ONE_TO_ONE else RelationshipCardinality.ONE_TO_MANY,
                        isFromOptional = isOptional,
                        isToOptional = false,
                        onUpdate = fkRuleName(acc.updateRule),
                        onDelete = fkRuleName(acc.deleteRule),
                    )
                }
            }

            SchemaDiagram(tables = nodes, relationships = relationships)
        }
    }

    override suspend fun browseObject(
        obj: DatabaseObject,
        page: Int,
        pageSize: Int,
    ): ObjectDataPage = withContext(ioDispatcher) {
        val details = describeObject(obj)
        val columns = details?.fields ?: emptyList()
        val pkCols = columns.filter { it.isPrimaryKey }.map { it.name }

        mutex.withLock {
            val conn = connection ?: throw IllegalStateException("No active connection.")
            val qualified = qualifiedName(obj)
            val orderSql = if (pkCols.isNotEmpty()) {
                " ORDER BY ${pkCols.joinToString(", ") { quoteIdent(it) }}"
            } else {
                ""
            }
            val offset = page * pageSize
            val sql = "SELECT * FROM $qualified$orderSql LIMIT ? OFFSET ?"
            val rows = mutableListOf<DataRecord>()
            var hasMore = false

            conn.prepareStatement(sql).use { pstmt ->
                pstmt.setInt(1, pageSize + 1)
                pstmt.setInt(2, offset)
                pstmt.executeQuery().use { rs ->
                    val colCount = rs.metaData.columnCount
                    val colNames = (1..colCount).map { rs.metaData.getColumnLabel(it) }
                    while (rs.next()) {
                        if (rows.size >= pageSize) {
                            hasMore = true
                            break
                        }
                        val values = (1..colCount).map { idx -> readCellValue(rs, idx) }
                        val key = if (pkCols.isNotEmpty()) {
                            val pkMap = pkCols.associateWith { pk ->
                                val colIdx = colNames.indexOfFirst { it.equals(pk, ignoreCase = true) }
                                if (colIdx >= 0) values[colIdx] else CellValue.Null
                            }
                            RecordKey.PrimaryKey(pkMap)
                        } else {
                            null
                        }
                        rows += DataRecord(key = key, values = values)
                    }
                }
            }

            ObjectDataPage(
                obj = obj,
                columns = columns,
                rows = rows,
                page = page,
                pageSize = pageSize,
                hasMore = hasMore,
                isEditable = obj.kind == DatabaseObjectKind.TABLE && pkCols.isNotEmpty(),
            )
        }
    }

    override suspend fun insertRecord(
        obj: DatabaseObject,
        values: Map<String, DataValue>,
    ): Result<Unit> = withContext(ioDispatcher) {
        mutex.withLock {
            val conn = connection ?: return@withLock Result.failure(IllegalStateException("No active connection."))
            runCatching {
                executeInsert(conn, obj, values)
                Unit
            }
        }
    }

    override suspend fun insertRecords(
        obj: DatabaseObject,
        rows: List<Map<String, DataValue>>,
        atomicity: ImportAtomicityPolicy,
    ): DataImportResult = withContext(ioDispatcher) {
        if (rows.isEmpty()) return@withContext DataImportResult(0, 0)
        mutex.withLock {
            val conn = connection ?: return@withLock DataImportResult(
                insertedCount = 0,
                failedCount = rows.size,
                errors = listOf("No active connection."),
            )
            when (atomicity) {
                ImportAtomicityPolicy.ATOMIC -> {
                    val prevAutoCommit = conn.autoCommit
                    conn.autoCommit = false
                    var inserted = 0
                    val errors = mutableListOf<String>()
                    try {
                        for ((idx, row) in rows.withIndex()) {
                            try {
                                executeInsert(conn, obj, row)
                                inserted++
                            } catch (e: Exception) {
                                errors += "Row ${idx + 1}: ${e.message ?: "Insert failed"}"
                                conn.rollback()
                                return@withLock DataImportResult(
                                    insertedCount = 0,
                                    failedCount = rows.size,
                                    rolledBack = true,
                                    errors = errors,
                                )
                            }
                        }
                        conn.commit()
                        DataImportResult(insertedCount = inserted, failedCount = 0)
                    } finally {
                        runCatching { conn.autoCommit = prevAutoCommit }
                    }
                }
                ImportAtomicityPolicy.PARTIAL_BEST_EFFORT -> {
                    var inserted = 0
                    var failed = 0
                    val errors = mutableListOf<String>()
                    for ((idx, row) in rows.withIndex()) {
                        try {
                            executeInsert(conn, obj, row)
                            inserted++
                        } catch (e: Exception) {
                            failed++
                            errors += "Row ${idx + 1}: ${e.message ?: "Insert failed"}"
                        }
                    }
                    DataImportResult(insertedCount = inserted, failedCount = failed, errors = errors)
                }
            }
        }
    }

    override suspend fun updateRecord(
        obj: DatabaseObject,
        key: RecordKey,
        updates: Map<String, DataValue>,
    ): Result<Unit> = withContext(ioDispatcher) {
        val pk = key as? RecordKey.PrimaryKey
            ?: return@withContext Result.failure(IllegalArgumentException("Primary key required for ${engine.displayName} updates."))
        val entries = updates.entries.filter { it.value !is DataValue.Missing }
        if (entries.isEmpty()) return@withContext Result.success(Unit)
        mutex.withLock {
            val conn = connection ?: return@withLock Result.failure(IllegalStateException("No active connection."))
            runCatching {
                val setSql = entries.joinToString(", ") { "${quoteIdent(it.key)} = ?" }
                val whereSql = pk.columns.keys.joinToString(" AND ") { "${quoteIdent(it)} = ?" }
                val sql = "UPDATE ${qualifiedName(obj)} SET $setSql WHERE $whereSql"
                conn.prepareStatement(sql).use { pstmt ->
                    var idx = 1
                    for ((_, v) in entries) {
                        bindDataValue(pstmt, idx++, v)
                    }
                    for ((_, v) in pk.columns) {
                        bindCellValue(pstmt, idx++, v)
                    }
                    pstmt.executeUpdate()
                }
                Unit
            }
        }
    }

    override suspend fun deleteRecord(
        obj: DatabaseObject,
        key: RecordKey,
    ): Result<Unit> = withContext(ioDispatcher) {
        val pk = key as? RecordKey.PrimaryKey
            ?: return@withContext Result.failure(IllegalArgumentException("Primary key required for ${engine.displayName} deletes."))
        mutex.withLock {
            val conn = connection ?: return@withLock Result.failure(IllegalStateException("No active connection."))
            runCatching {
                val whereSql = pk.columns.keys.joinToString(" AND ") { "${quoteIdent(it)} = ?" }
                val sql = "DELETE FROM ${qualifiedName(obj)} WHERE $whereSql"
                conn.prepareStatement(sql).use { pstmt ->
                    var idx = 1
                    for ((_, v) in pk.columns) {
                        bindCellValue(pstmt, idx++, v)
                    }
                    pstmt.executeUpdate()
                }
                Unit
            }
        }
    }

    private fun executeInsert(conn: Connection, obj: DatabaseObject, values: Map<String, DataValue>) {
        val entries = values.entries.filter { it.value !is DataValue.Missing }
        val sql = if (entries.isEmpty()) {
            "INSERT INTO ${qualifiedName(obj)} DEFAULT VALUES"
        } else {
            val cols = entries.joinToString(", ") { quoteIdent(it.key) }
            val placeholders = entries.joinToString(", ") { "?" }
            "INSERT INTO ${qualifiedName(obj)} ($cols) VALUES ($placeholders)"
        }
        conn.prepareStatement(sql).use { pstmt ->
            entries.forEachIndexed { idx, (_, value) ->
                bindDataValue(pstmt, idx + 1, value)
            }
            pstmt.executeUpdate()
        }
    }

    private fun extractStatementResult(
        stmt: Statement,
        hasResultSet: Boolean,
        maxRows: Int,
        stmtStartNanos: Long,
    ): QueryResult {
        return if (hasResultSet) {
            stmt.resultSet.use { rs ->
                val meta = rs.metaData
                val colCount = meta.columnCount
                val columns = (1..colCount).map { meta.getColumnLabel(it) }
                val rows = mutableListOf<List<CellValue>>()
                var truncated = false
                while (rs.next()) {
                    if (rows.size >= maxRows) {
                        truncated = true
                        break
                    }
                    rows += (1..colCount).map { idx -> readCellValue(rs, idx) }
                }
                QueryResult.Rows(
                    columns = columns,
                    rows = rows,
                    truncated = truncated,
                    durationMs = elapsedMs(stmtStartNanos),
                )
            }
        } else {
            val affected = stmt.updateCount.toLong().coerceAtLeast(0L)
            QueryResult.Update(
                affectedRows = affected,
                message = "$affected row(s) affected",
                durationMs = elapsedMs(stmtStartNanos),
            )
        }
    }

    private fun bindParameters(
        pstmt: PreparedStatement,
        orderedNames: List<String>,
        values: Map<String, SqlParameterValue>,
    ) {
        orderedNames.forEachIndexed { idx, name ->
            val value = values[name]
                ?: throw SQLException("Missing value for parameter ':$name'")
            val pos = idx + 1
            when (value) {
                SqlParameterValue.Null -> pstmt.setNull(pos, Types.NULL)
                is SqlParameterValue.Integer -> pstmt.setLong(pos, value.value)
                is SqlParameterValue.Real -> pstmt.setDouble(pos, value.value)
                is SqlParameterValue.Text -> pstmt.setString(pos, value.value)
                is SqlParameterValue.Blob -> pstmt.setBytes(pos, value.value)
            }
        }
    }

    private fun bindDataValue(pstmt: PreparedStatement, pos: Int, value: DataValue) {
        when (value) {
            DataValue.Missing, DataValue.Null -> pstmt.setNull(pos, Types.NULL)
            is DataValue.BooleanValue -> pstmt.setBoolean(pos, value.value)
            is DataValue.Integer -> pstmt.setLong(pos, value.value)
            is DataValue.Real -> pstmt.setDouble(pos, value.value)
            is DataValue.Text -> pstmt.setString(pos, value.value)
            is DataValue.Blob -> pstmt.setBytes(pos, value.value)
            is DataValue.ArrayValue, is DataValue.DocumentValue -> pstmt.setString(pos, value.toString())
        }
    }

    private fun bindCellValue(pstmt: PreparedStatement, pos: Int, value: CellValue) {
        when (value) {
            CellValue.Null -> pstmt.setNull(pos, Types.NULL)
            is CellValue.Integer -> pstmt.setLong(pos, value.value)
            is CellValue.Real -> pstmt.setDouble(pos, value.value)
            is CellValue.Text -> pstmt.setString(pos, value.value)
            is CellValue.Blob -> {
                if (value.bytes != null) pstmt.setBytes(pos, value.bytes)
                else pstmt.setNull(pos, Types.BLOB)
            }
        }
    }

    private fun readCellValue(rs: ResultSet, colIndex: Int): CellValue {
        val raw = rs.getObject(colIndex) ?: return CellValue.Null
        return when (raw) {
            is ByteArray -> CellValue.Blob(raw.size, raw)
            is Boolean -> CellValue.Integer(if (raw) 1L else 0L)
            is Byte -> CellValue.Integer(raw.toLong())
            is Short -> CellValue.Integer(raw.toLong())
            is Int -> CellValue.Integer(raw.toLong())
            is Long -> CellValue.Integer(raw)
            is Float -> CellValue.Real(raw.toDouble())
            is Double -> CellValue.Real(raw)
            else -> CellValue.Text(raw.toString())
        }
    }

    private fun quoteIdent(identifier: String): String {
        val q = dialect.identifierQuote
        return "$q${identifier.replace(q.toString(), "$q$q")}$q"
    }

    private fun qualifiedName(obj: DatabaseObject): String =
        if (!obj.schema.isNullOrBlank()) "${quoteIdent(obj.schema)}.${quoteIdent(obj.name)}"
        else quoteIdent(obj.name)

    private fun fkRuleName(rule: Short): String? = when (rule.toInt()) {
        DatabaseMetaData.importedKeyCascade -> "CASCADE"
        DatabaseMetaData.importedKeySetNull -> "SET NULL"
        DatabaseMetaData.importedKeySetDefault -> "SET DEFAULT"
        DatabaseMetaData.importedKeyRestrict -> "RESTRICT"
        DatabaseMetaData.importedKeyNoAction -> "NO ACTION"
        else -> null
    }

    private fun elapsedMs(startNanos: Long): Long =
        ((System.nanoTime() - startNanos) / 1_000_000L).coerceAtLeast(0L)
}

internal fun TlsMode.toPostgresSslMode(): String = when (this) {
    TlsMode.DISABLE -> "disable"
    TlsMode.PREFER -> "prefer"
    TlsMode.REQUIRE -> "require"
    TlsMode.VERIFY_CA -> "verify-ca"
    TlsMode.VERIFY_FULL -> "verify-full"
}
