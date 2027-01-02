package com.mysteriouszero.mind.database.drivers.clickhouse

import com.mysteriouszero.mind.database.api.CellValue
import com.mysteriouszero.mind.database.api.ConnectionConfig
import com.mysteriouszero.mind.database.api.ConnectionTestProvider
import com.mysteriouszero.mind.database.api.DataImportResult
import com.mysteriouszero.mind.database.api.DataRecord
import com.mysteriouszero.mind.database.api.DataValue
import com.mysteriouszero.mind.database.api.DatabaseCapabilities
import com.mysteriouszero.mind.database.api.DatabaseCategory
import com.mysteriouszero.mind.database.api.DatabaseConnectionInfo
import com.mysteriouszero.mind.database.api.DatabaseDataProvider
import com.mysteriouszero.mind.database.api.DatabaseDriver
import com.mysteriouszero.mind.database.api.DatabaseEngine
import com.mysteriouszero.mind.database.api.DatabaseExecutor
import com.mysteriouszero.mind.database.api.DatabaseMetadataProvider
import com.mysteriouszero.mind.database.api.DatabaseObject
import com.mysteriouszero.mind.database.api.DatabaseObjectDetails
import com.mysteriouszero.mind.database.api.DatabaseObjectField
import com.mysteriouszero.mind.database.api.DatabaseObjectKind
import com.mysteriouszero.mind.database.api.ImportAtomicityPolicy
import com.mysteriouszero.mind.database.api.ObjectDataPage
import com.mysteriouszero.mind.database.api.QueryExecutionSummary
import com.mysteriouszero.mind.database.api.QueryResult
import com.mysteriouszero.mind.database.api.RecordKey
import com.mysteriouszero.mind.database.api.SqlExecutor
import com.mysteriouszero.mind.database.api.SqlParameterValue
import com.mysteriouszero.mind.database.api.TlsMode
import com.mysteriouszero.mind.database.api.cleanDatabaseDisplayName
import com.mysteriouszero.mind.database.common.HttpTlsHelper
import com.mysteriouszero.mind.database.common.JsonCodec
import com.mysteriouszero.mind.database.common.SqlDialect
import com.mysteriouszero.mind.database.common.SqlStatementSplitter
import com.mysteriouszero.mind.database.common.StatementExecutionKind
import java.io.EOFException
import java.io.File
import java.net.HttpURLConnection
import java.net.URLEncoder
import java.util.UUID
import java.util.concurrent.CancellationException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private val clickhouseCapabilities = DatabaseCapabilities(
    queryLanguages = setOf("sql"),
    supportsTransactions = false,
    supportsParameters = false,
    supportsCancellation = true,
    supportsSchemaInspection = true,
    supportsDataBrowsing = true,
    supportsDataMutation = false,
    supportsAtomicBatchImport = false,
    supportsIndexInspection = false,
    supportsIndexManagement = false,
    supportsSchemaDiagram = false,
    supportsMaintenance = false,
)

object ClickhouseDriver : DatabaseDriver {
    override val engine: DatabaseEngine = DatabaseEngine(
        id = "clickhouse",
        displayName = "ClickHouse",
        category = DatabaseCategory.ANALYTICAL,
        defaultQueryLanguage = "sql",
        defaultPort = 8123,
        supportsRemoteConnections = true,
        requiresDatabaseName = false,
        requiresUsername = false,
        databaseFieldLabel = "Database (optional)",
        databaseFieldPlaceholder = "default",
    )

    override val capabilities: DatabaseCapabilities = clickhouseCapabilities

    override fun createExecutor(): DatabaseExecutor = ClickhouseExecutor()
}

/**
 * ClickHouse driver over the official HTTP(S) interface (`FORMAT JSONCompact`),
 * supporting SQL execution, `system.tables`/`system.columns` schema exploration,
 * analytical table browsing, TLS, and query cancellation via `KILL QUERY`.
 */
class ClickhouseExecutor(
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : SqlExecutor,
    ConnectionTestProvider,
    DatabaseMetadataProvider,
    DatabaseDataProvider {

    override val engine: DatabaseEngine = ClickhouseDriver.engine
    override val capabilities: DatabaseCapabilities = ClickhouseDriver.capabilities

    private val mutex = Mutex()
    private val activeHttp = AtomicReference<HttpURLConnection?>(null)
    private val activeQueryId = AtomicReference<String?>(null)

    @Volatile
    private var currentConfig: ConnectionConfig.Remote? = null

    @Volatile
    private var resolvedUseHttps: Boolean = false

    private val _activeConnection = MutableStateFlow<DatabaseConnectionInfo?>(null)
    override val activeConnection: StateFlow<DatabaseConnectionInfo?> = _activeConnection.asStateFlow()

    private data class HttpResponse(val status: Int, val body: String)

    override suspend fun openOrCreateDatabase(file: File): DatabaseConnectionInfo =
        throw UnsupportedOperationException("ClickHouse requires a remote HTTP(S) connection.")

    override suspend fun openInMemory(name: String): DatabaseConnectionInfo =
        throw UnsupportedOperationException("ClickHouse requires a remote HTTP(S) connection.")

    override suspend fun testConnection(config: ConnectionConfig.Remote): Result<String> = withContext(ioDispatcher) {
        runCatching {
            val (useHttps, resp) = requestWithTlsFallback(config, "SELECT version() FORMAT JSONCompact", queryId = null)
            if (resp.status !in 200..299) {
                error("ClickHouse returned HTTP ${resp.status}: ${resp.body.take(300)}")
            }
            val parsed = JsonCodec.parse(resp.body) as? Map<*, *>
            val data = parsed?.get("data") as? List<*>
            val firstRow = data?.firstOrNull() as? List<*>
            val version = firstRow?.firstOrNull()?.toString() ?: "unknown"
            val proto = if (useHttps) "HTTPS" else "HTTP"
            "Connected to ClickHouse $version ($proto)"
        }
    }

    override suspend fun open(config: ConnectionConfig): DatabaseConnectionInfo = withContext(ioDispatcher) {
        val remote = config as? ConnectionConfig.Remote
            ?: throw UnsupportedOperationException("ClickHouse only supports remote HTTP(S) connections.")
        mutex.withLock {
            val (useHttps, resp) = requestWithTlsFallback(remote, "SELECT version() FORMAT JSONCompact", queryId = null)
            if (resp.status !in 200..299) {
                throw IllegalStateException("ClickHouse returned HTTP ${resp.status}: ${resp.body.take(300)}")
            }
            currentConfig = remote
            resolvedUseHttps = useHttps
            val dbName = remote.database.trim().ifEmpty { "default" }
            val display = remote.displayNameOverride?.takeIf { it.isNotBlank() }
                ?: cleanDatabaseDisplayName("$dbName@${remote.host}")
            val info = DatabaseConnectionInfo(
                id = "clickhouse://${remote.host.trim()}:${remote.port}/$dbName",
                displayName = display,
                path = "${remote.host.trim()}:${remote.port}/$dbName",
                isInMemory = false,
                engineId = engine.id,
                isRemote = true,
            )
            _activeConnection.value = info
            info
        }
    }

    override suspend fun close() = withContext(ioDispatcher) {
        cancelActiveQuery()
        mutex.withLock {
            currentConfig = null
            _activeConnection.value = null
        }
    }

    override suspend fun executeScript(
        sql: String,
        parameters: Map<String, SqlParameterValue>,
        maxRows: Int,
        onCancelHook: ((() -> Unit) -> Unit)?,
    ): QueryExecutionSummary = withContext(ioDispatcher) {
        val scriptStart = System.nanoTime()
        val cfg = currentConfig ?: return@withContext QueryExecutionSummary(
            results = listOf(QueryResult.Error("No active ClickHouse connection.", sql, 0, durationMs = 0L)),
            totalDurationMs = 0L,
        )
        val cancelled = AtomicBoolean(false)
        val scriptHttp = AtomicReference<HttpURLConnection?>(null)
        val scriptQid = AtomicReference<String?>(null)
        onCancelHook?.invoke {
            cancelled.set(true)
            cancelActiveQuery(scriptHttp, scriptQid)
        }

        val statements = SqlStatementSplitter.split(sql, SqlDialect.CLICKHOUSE)
        if (statements.isEmpty()) {
            return@withContext QueryExecutionSummary(emptyList(), 0L)
        }

        val results = ArrayList<QueryResult>(statements.size)
        for (stmt in statements) {
            if (cancelled.get()) {
                results.add(
                    QueryResult.Error(
                        message = "Query cancelled.",
                        statementSql = stmt.sql,
                        statementStartOffset = stmt.startOffset,
                        durationMs = 0L,
                    ),
                )
                break
            }
            val stmtStart = System.nanoTime()
            val kind = SqlStatementSplitter.classifyExecution(stmt.sql)
            val isRowQuery = kind == StatementExecutionKind.QUERY_WITH_ROWS ||
                stmt.sql.trimStart().let { s ->
                    s.startsWith("SHOW", ignoreCase = true) ||
                        s.startsWith("DESCRIBE", ignoreCase = true) ||
                        s.startsWith("DESC ", ignoreCase = true) ||
                        s.startsWith("EXISTS ", ignoreCase = true)
                }
            val qid = "mind_${UUID.randomUUID().toString().replace("-", "")}"
            scriptQid.set(qid)
            activeQueryId.set(qid)
            if (cancelled.get()) {
                scriptQid.compareAndSet(qid, null)
                activeQueryId.compareAndSet(qid, null)
                results.add(
                    QueryResult.Error(
                        message = "Query cancelled.",
                        statementSql = stmt.sql,
                        statementStartOffset = stmt.startOffset,
                        durationMs = 0L,
                    ),
                )
                break
            }
            val nonJsonFormat = hasExplicitNonJsonFormat(stmt.sql)
            val defaultFormat = if (isRowQuery && !nonJsonFormat) "JSONCompact" else null
            val serverMaxRows = if (isRowQuery && !nonJsonFormat && maxRows > 0) maxRows + 1 else null
            try {
                val resp = executeHttp(
                    config = cfg,
                    useHttps = resolvedUseHttps,
                    query = stmt.sql,
                    queryId = qid,
                    defaultFormat = defaultFormat,
                    maxResultRows = serverMaxRows,
                    cancelConnSlot = scriptHttp,
                    cancelledFlag = cancelled,
                )
                val duration = elapsedMs(stmtStart)
                if (resp.status !in 200..299) {
                    results.add(
                        QueryResult.Error(
                            message = resp.body.trim().ifBlank { "ClickHouse HTTP ${resp.status}" },
                            statementSql = stmt.sql,
                            statementStartOffset = stmt.startOffset,
                            durationMs = duration,
                        ),
                    )
                    break
                }
                val bodyException = detectClickHouseBodyException(resp.body)
                if (bodyException != null) {
                    results.add(
                        QueryResult.Error(
                            message = bodyException,
                            statementSql = stmt.sql,
                            statementStartOffset = stmt.startOffset,
                            durationMs = duration,
                        ),
                    )
                    break
                }
                if (isRowQuery && !nonJsonFormat) {
                    results.add(parseJsonCompactResult(resp.body, maxRows, duration))
                } else {
                    results.add(
                        QueryResult.Update(
                            affectedRows = 0L,
                            message = resp.body.trim().ifBlank { "OK" },
                            durationMs = duration,
                        ),
                    )
                }
            } catch (e: Exception) {
                results.add(
                    QueryResult.Error(
                        message = e.message ?: if (cancelled.get()) "Query cancelled." else "ClickHouse query failed.",
                        statementSql = stmt.sql,
                        statementStartOffset = stmt.startOffset,
                        durationMs = elapsedMs(stmtStart),
                    ),
                )
                break
            } finally {
                scriptQid.compareAndSet(qid, null)
                activeQueryId.compareAndSet(qid, null)
            }
        }
        QueryExecutionSummary(results = results, totalDurationMs = elapsedMs(scriptStart))
    }

    override suspend fun listObjects(): List<DatabaseObject> = withContext(ioDispatcher) {
        val cfg = currentConfig ?: return@withContext emptyList()
        val targetDb = cfg.database.trim()
        val filter = if (targetDb.isNotEmpty()) {
            "database = '${escapeSqlLiteral(targetDb)}'"
        } else {
            "database NOT IN ('system', 'INFORMATION_SCHEMA', 'information_schema')"
        }
        val query = "SELECT database, name, engine FROM system.tables WHERE $filter ORDER BY database, name FORMAT JSONCompact"
        val resp = executeHttp(cfg, resolvedUseHttps, query, queryId = null)
        if (resp.status !in 200..299) return@withContext emptyList()
        val parsed = runCatching { JsonCodec.parse(resp.body) as? Map<*, *> }.getOrNull() ?: return@withContext emptyList()
        val rows = parsed["data"] as? List<*> ?: return@withContext emptyList()
        rows.mapNotNull { row ->
            val cols = row as? List<*> ?: return@mapNotNull null
            val db = cols.getOrNull(0)?.toString() ?: return@mapNotNull null
            val name = cols.getOrNull(1)?.toString() ?: return@mapNotNull null
            val eng = cols.getOrNull(2)?.toString().orEmpty()
            val kind = when {
                eng.equals("MaterializedView", ignoreCase = true) -> DatabaseObjectKind.MATERIALIZED_VIEW
                eng.contains("View", ignoreCase = true) -> DatabaseObjectKind.VIEW
                else -> DatabaseObjectKind.TABLE
            }
            DatabaseObject(name = name, kind = kind, schema = db)
        }
    }

    override suspend fun describeObject(obj: DatabaseObject): DatabaseObjectDetails? = withContext(ioDispatcher) {
        val cfg = currentConfig ?: return@withContext null
        val db = obj.schema?.takeIf { it.isNotBlank() } ?: cfg.database.trim().ifEmpty { "default" }
        val query = "SELECT name, type, default_kind, is_in_primary_key " +
            "FROM system.columns " +
            "WHERE database = '${escapeSqlLiteral(db)}' AND table = '${escapeSqlLiteral(obj.name)}' " +
            "ORDER BY position FORMAT JSONCompact"
        val resp = executeHttp(cfg, resolvedUseHttps, query, queryId = null)
        if (resp.status !in 200..299) return@withContext null
        val parsed = runCatching { JsonCodec.parse(resp.body) as? Map<*, *> }.getOrNull() ?: return@withContext null
        val rows = parsed["data"] as? List<*> ?: emptyList<Any?>()
        val fields = rows.mapNotNull { row ->
            val cols = row as? List<*> ?: return@mapNotNull null
            val name = cols.getOrNull(0)?.toString() ?: return@mapNotNull null
            val type = cols.getOrNull(1)?.toString() ?: "String"
            val defaultKind = cols.getOrNull(2)?.toString().orEmpty()
            val isPk = (cols.getOrNull(3) as? Number)?.toInt() == 1
            DatabaseObjectField(
                name = name,
                type = type,
                nullable = type.startsWith("Nullable("),
                isPrimaryKey = isPk,
                isGenerated = defaultKind.equals("MATERIALIZED", ignoreCase = true) ||
                    defaultKind.equals("ALIAS", ignoreCase = true),
            )
        }
        DatabaseObjectDetails(obj = obj, fields = fields)
    }

    override suspend fun browseObject(
        obj: DatabaseObject,
        page: Int,
        pageSize: Int,
    ): ObjectDataPage = withContext(ioDispatcher) {
        val cfg = currentConfig ?: error("No active ClickHouse connection.")
        val details = describeObject(obj)
        val db = obj.schema?.takeIf { it.isNotBlank() } ?: cfg.database.trim().ifEmpty { "default" }
        val qualified = "${quoteIdent(db)}.${quoteIdent(obj.name)}"
        val offset = page.coerceAtLeast(0) * pageSize.coerceAtLeast(1)
        val limit = pageSize.coerceAtLeast(1) + 1
        val resp = executeHttp(cfg, resolvedUseHttps, "SELECT * FROM $qualified LIMIT $limit OFFSET $offset FORMAT JSONCompact", null)
        if (resp.status !in 200..299) {
            error(resp.body.trim().ifBlank { "ClickHouse HTTP ${resp.status}" })
        }
        val parsed = parseJsonCompactResult(resp.body, pageSize, 0L)
        val detailsByName = details?.fields?.associateBy { it.name }.orEmpty()
        val fields = parsed.columns.map { colName ->
            detailsByName[colName] ?: DatabaseObjectField(colName, "String")
        }
        ObjectDataPage(
            obj = obj,
            columns = fields,
            rows = parsed.rows.map { DataRecord(key = null, values = it) },
            page = page,
            pageSize = pageSize,
            hasMore = parsed.truncated,
            isEditable = false,
        )
    }

    override suspend fun insertRecord(obj: DatabaseObject, values: Map<String, DataValue>): Result<Unit> =
        Result.failure(UnsupportedOperationException("Direct row mutation is not supported by ClickHouse."))

    override suspend fun insertRecords(
        obj: DatabaseObject,
        rows: List<Map<String, DataValue>>,
        atomicity: ImportAtomicityPolicy,
    ): DataImportResult = DataImportResult(
        insertedCount = 0,
        failedCount = rows.size,
        errors = listOf("Direct row import is not supported by ClickHouse; use SQL INSERT."),
    )

    override suspend fun updateRecord(obj: DatabaseObject, key: RecordKey, updates: Map<String, DataValue>): Result<Unit> =
        Result.failure(UnsupportedOperationException("Direct row update is not supported by ClickHouse."))

    override suspend fun deleteRecord(obj: DatabaseObject, key: RecordKey): Result<Unit> =
        Result.failure(UnsupportedOperationException("Direct row delete is not supported by ClickHouse."))

    private fun parseJsonCompactResult(
        body: String,
        maxRows: Int,
        durationMs: Long,
    ): QueryResult.Rows {
        val parsed = JsonCodec.parse(body) as? Map<*, *> ?: emptyMap<String, Any?>()
        val meta = (parsed["meta"] as? List<*>)?.mapNotNull { it as? Map<*, *> } ?: emptyList()
        val columns = meta.map { it["name"]?.toString().orEmpty() }
        val data = (parsed["data"] as? List<*>)?.mapNotNull { it as? List<*> } ?: emptyList()
        val truncated = data.size > maxRows
        val slice = if (truncated) data.take(maxRows) else data
        val rows = slice.map { rawRow ->
            rawRow.map { cell -> toCellValue(cell) }
        }
        return QueryResult.Rows(
            columns = columns,
            rows = rows,
            truncated = truncated,
            durationMs = durationMs,
        )
    }

    private fun toCellValue(value: Any?): CellValue = when (value) {
        null -> CellValue.Null
        is Long -> CellValue.Integer(value)
        is Int -> CellValue.Integer(value.toLong())
        is Double -> CellValue.Real(value)
        is Float -> CellValue.Real(value.toDouble())
        is Boolean -> CellValue.Text(value.toString())
        is String -> CellValue.Text(value)
        else -> CellValue.Text(JsonCodec.stringify(value))
    }

    private fun cancelActiveQuery(
        connSlot: AtomicReference<HttpURLConnection?> = activeHttp,
        qidSlot: AtomicReference<String?> = activeQueryId,
    ) {
        val qid = qidSlot.getAndSet(null)
        val conn = connSlot.getAndSet(null)
        val cfg = currentConfig
        if (conn == null && (qid == null || cfg == null)) return
        Thread(
            {
                runCatching { conn?.disconnect() }
                if (qid != null && cfg != null) {
                    runCatching {
                        executeHttp(cfg, resolvedUseHttps, "KILL QUERY WHERE query_id = '${escapeSqlLiteral(qid)}' SYNC", null)
                    }
                }
            },
            "mind-ch-cancel",
        ).apply {
            isDaemon = true
            start()
        }
    }

    private fun requestWithTlsFallback(
        config: ConnectionConfig.Remote,
        query: String,
        queryId: String?,
    ): Pair<Boolean, HttpResponse> {
        val useHttpsFirst = config.tlsMode != TlsMode.DISABLE
        return try {
            useHttpsFirst to executeHttp(config, useHttpsFirst, query, queryId, isProbe = true)
        } catch (e: Exception) {
            if (config.tlsMode == TlsMode.PREFER && HttpTlsHelper.isTlsHandshakeFailure(e)) {
                false to executeHttp(config, false, query, queryId, isProbe = true)
            } else {
                throw e
            }
        }
    }

    private fun executeHttp(
        config: ConnectionConfig.Remote,
        useHttps: Boolean,
        query: String,
        queryId: String?,
        defaultFormat: String? = null,
        maxResultRows: Int? = null,
        isProbe: Boolean = false,
        cancelConnSlot: AtomicReference<HttpURLConnection?>? = null,
        cancelledFlag: AtomicBoolean? = null,
    ): HttpResponse {
        val params = buildList {
            val db = config.database.trim()
            if (db.isNotEmpty()) add("database=${encodeParam(db)}")
            if (!queryId.isNullOrBlank()) add("query_id=${encodeParam(queryId)}")
            if (!defaultFormat.isNullOrBlank()) add("default_format=${encodeParam(defaultFormat)}")
            if (maxResultRows != null && maxResultRows > 0) {
                add("max_result_rows=$maxResultRows")
                add("result_overflow_mode=break")
            }
        }
        val path = if (params.isEmpty()) "/" else "/?${params.joinToString("&")}"
        val conn = HttpTlsHelper.openConnection(
            host = config.host,
            port = config.port,
            pathAndQuery = path,
            useHttps = useHttps,
            tlsMode = config.tlsMode,
            caCertificatePem = config.caCertificatePem,
            isProbe = isProbe,
        )
        conn.instanceFollowRedirects = false
        cancelConnSlot?.set(conn)
        if (cancelledFlag?.get() == true) {
            cancelConnSlot?.compareAndSet(conn, null)
            runCatching { conn.disconnect() }
            throw CancellationException("Query cancelled.")
        }
        return try {
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "text/plain; charset=utf-8")
            if (config.username.isNotBlank()) {
                conn.setRequestProperty("X-ClickHouse-User", config.username)
            }
            if (config.password.isNotEmpty()) {
                conn.setRequestProperty("X-ClickHouse-Key", config.password)
            }
            conn.outputStream.use { it.write(query.toByteArray(Charsets.UTF_8)) }
            val status = conn.responseCode
            val stream = if (status in 200..299) conn.inputStream else (conn.errorStream ?: conn.inputStream)
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            HttpResponse(status, text)
        } finally {
            cancelConnSlot?.compareAndSet(conn, null)
            conn.disconnect()
        }
    }

    private fun hasExplicitNonJsonFormat(sql: String): Boolean {
        val tail = stripTrailingSqlCommentsAndSemicolons(sql)
        val match = Regex("""\bFORMAT\s+([A-Za-z0-9_]+)\s*$""", RegexOption.IGNORE_CASE).find(tail)
        return match != null && !match.groupValues[1].equals("JSONCompact", ignoreCase = true)
    }

    private fun stripTrailingSqlCommentsAndSemicolons(sql: String): String {
        val tokens = ArrayList<String>()
        var i = 0
        val len = sql.length
        while (i < len) {
            val c = sql[i]
            when {
                c.isWhitespace() -> i++
                c == '-' && i + 1 < len && sql[i + 1] == '-' -> {
                    while (i < len && sql[i] != '\n') i++
                }
                c == '#' -> {
                    while (i < len && sql[i] != '\n') i++
                }
                c == '/' && i + 1 < len && sql[i + 1] == '*' -> {
                    i += 2
                    while (i + 1 < len && !(sql[i] == '*' && sql[i + 1] == '/')) i++
                    i = (i + 2).coerceAtMost(len)
                }
                c == '\'' || c == '"' || c == '`' -> {
                    val q = c
                    val start = i
                    i++
                    while (i < len) {
                        if (q == '\'' && sql[i] == '\\' && i + 1 < len) {
                            i += 2
                        } else if (sql[i] == q) {
                            i++
                            if (i < len && sql[i] == q) i++ else break
                        } else {
                            i++
                        }
                    }
                    tokens.add(sql.substring(start, i))
                }
                c == ';' -> i++
                c.isLetterOrDigit() || c == '_' -> {
                    val start = i
                    while (i < len && (sql[i].isLetterOrDigit() || sql[i] == '_')) i++
                    tokens.add(sql.substring(start, i))
                }
                else -> {
                    tokens.add(c.toString())
                    i++
                }
            }
        }
        return tokens.takeLast(2).joinToString(" ")
    }

    private fun detectClickHouseBodyException(body: String): String? {
        val idx = body.lastIndexOf("DB::Exception:")
        if (idx < 0) return null
        val prefix = body.substring(0, idx)
        if (!Regex("""Code:\s*\d+\.\s*$""").containsMatchIn(prefix)) return null
        val lineStart = prefix.lastIndexOf('\n').let { if (it < 0) 0 else it + 1 }
        return body.substring(lineStart).trim().take(500)
    }

    private fun quoteIdent(name: String): String = "`${name.replace("`", "``")}`"

    private fun escapeSqlLiteral(value: String): String = value.replace("'", "''")

    private fun encodeParam(value: String): String =
        URLEncoder.encode(value, Charsets.UTF_8.name())

    private fun elapsedMs(startNanos: Long): Long =
        ((System.nanoTime() - startNanos) / 1_000_000L).coerceAtLeast(0L)
}
