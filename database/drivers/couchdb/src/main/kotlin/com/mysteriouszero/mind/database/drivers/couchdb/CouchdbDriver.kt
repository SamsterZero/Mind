package com.mysteriouszero.mind.database.drivers.couchdb

import com.mysteriouszero.mind.database.api.CellValue
import com.mysteriouszero.mind.database.api.CommandExecutor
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
import com.mysteriouszero.mind.database.api.TlsMode
import com.mysteriouszero.mind.database.api.cleanDatabaseDisplayName
import com.mysteriouszero.mind.database.common.HttpTlsHelper
import com.mysteriouszero.mind.database.common.JsonCodec
import java.net.HttpURLConnection
import java.net.URLEncoder
import java.util.Base64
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

private val couchdbCapabilities = DatabaseCapabilities(
    queryLanguages = setOf("json"),
    supportsTransactions = false,
    supportsParameters = false,
    supportsCancellation = true,
    supportsSchemaInspection = true,
    supportsDataBrowsing = true,
    supportsDataMutation = true,
    supportsAtomicBatchImport = false,
    supportsIndexInspection = false,
    supportsIndexManagement = false,
    supportsSchemaDiagram = false,
    supportsMaintenance = false,
)

object CouchdbDriver : DatabaseDriver {
    override val engine: DatabaseEngine = DatabaseEngine(
        id = "couchdb",
        displayName = "CouchDB",
        category = DatabaseCategory.DOCUMENT,
        defaultQueryLanguage = "json",
        defaultPort = 5984,
        supportsRemoteConnections = true,
        requiresDatabaseName = false,
        requiresUsername = false,
        databaseFieldLabel = "Database (optional)",
        databaseFieldPlaceholder = "All databases",
    )

    override val capabilities: DatabaseCapabilities = couchdbCapabilities

    override fun createExecutor(): DatabaseExecutor = CouchdbExecutor()
}

/**
 * Apache CouchDB driver over the standard HTTP/HTTPS JSON REST API.
 * Supports server/database exploration, `_all_docs` browsing, `_id`/`_rev` document CRUD,
 * Mango `_find` queries, design document views, and `_replicate` commands.
 */
class CouchdbExecutor(
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : CommandExecutor,
    ConnectionTestProvider,
    DatabaseMetadataProvider,
    DatabaseDataProvider {

    override val engine: DatabaseEngine = CouchdbDriver.engine
    override val capabilities: DatabaseCapabilities = CouchdbDriver.capabilities

    private val mutex = Mutex()
    private val activeHttp = AtomicReference<HttpURLConnection?>(null)

    @Volatile
    private var currentConfig: ConnectionConfig.Remote? = null

    @Volatile
    private var resolvedUseHttps: Boolean = false

    private val _activeConnection = MutableStateFlow<DatabaseConnectionInfo?>(null)
    override val activeConnection: StateFlow<DatabaseConnectionInfo?> = _activeConnection.asStateFlow()

    private data class HttpResponse(val status: Int, val body: String)

    override suspend fun testConnection(config: ConnectionConfig.Remote): Result<String> = withContext(ioDispatcher) {
        runCatching {
            val (useHttps, resp) = requestWithTlsFallback(config, "GET", "/")
            if (resp.status !in 200..299) {
                error("CouchDB returned HTTP ${resp.status}: ${extractError(resp.body)}")
            }
            val parsed = JsonCodec.parse(resp.body) as? Map<*, *>
            val version = parsed?.get("version")?.toString() ?: "unknown"
            if (config.database.isNotBlank()) {
                val dbPath = "/${encodeSegment(config.database.trim())}"
                val dbResp = executeHttp(config, useHttps, "GET", dbPath)
                if (dbResp.status !in 200..299) {
                    error("Database '${config.database}' check failed (HTTP ${dbResp.status}): ${extractError(dbResp.body)}")
                }
            }
            val proto = if (useHttps) "HTTPS" else "HTTP"
            "Connected to CouchDB $version ($proto)"
        }
    }

    override suspend fun open(config: ConnectionConfig): DatabaseConnectionInfo = withContext(ioDispatcher) {
        val remote = config as? ConnectionConfig.Remote
            ?: throw UnsupportedOperationException("CouchDB only supports remote HTTP/HTTPS connections.")
        mutex.withLock {
            val (useHttps, resp) = requestWithTlsFallback(remote, "GET", "/")
            if (resp.status !in 200..299) {
                throw IllegalStateException("CouchDB returned HTTP ${resp.status}: ${extractError(resp.body)}")
            }
            val dbName = remote.database.trim()
            if (dbName.isNotEmpty()) {
                val dbResp = executeHttp(remote, useHttps, "GET", "/${encodeSegment(dbName)}")
                if (dbResp.status !in 200..299) {
                    throw IllegalStateException("Database '$dbName' check failed (HTTP ${dbResp.status}): ${extractError(dbResp.body)}")
                }
            }
            currentConfig = remote
            resolvedUseHttps = useHttps
            val display = remote.displayNameOverride?.takeIf { it.isNotBlank() }
                ?: cleanDatabaseDisplayName(if (dbName.isNotEmpty()) "$dbName@${remote.host}" else remote.host)
            val info = DatabaseConnectionInfo(
                id = "couchdb://${remote.host.trim()}:${remote.port}/$dbName",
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
        activeHttp.getAndSet(null)?.disconnect()
        mutex.withLock {
            currentConfig = null
            _activeConnection.value = null
        }
    }

    override suspend fun listObjects(): List<DatabaseObject> = withContext(ioDispatcher) {
        val cfg = currentConfig ?: return@withContext emptyList()
        val targetDb = cfg.database.trim()
        if (targetDb.isNotEmpty()) {
            val list = mutableListOf(DatabaseObject(name = targetDb, kind = DatabaseObjectKind.COLLECTION))
            val designResp = executeHttp(
                cfg,
                resolvedUseHttps,
                "GET",
                "/${encodeSegment(targetDb)}/_all_docs?startkey=%22_design/%22&endkey=%22_design0%22&include_docs=true",
            )
            if (designResp.status in 200..299) {
                val parsed = runCatching { JsonCodec.parse(designResp.body) as? Map<*, *> }.getOrNull()
                val rows = parsed?.get("rows") as? List<*>
                rows?.forEach { row ->
                    val rowMap = row as? Map<*, *> ?: return@forEach
                    val id = rowMap["id"]?.toString() ?: return@forEach
                    val designName = id.removePrefix("_design/")
                    val doc = rowMap["doc"] as? Map<*, *>
                    val views = doc?.get("views") as? Map<*, *>
                    if (views != null && views.isNotEmpty()) {
                        views.keys.forEach { viewKey ->
                            val viewName = viewKey?.toString() ?: return@forEach
                            list.add(
                                DatabaseObject(
                                    name = "$designName/$viewName",
                                    kind = DatabaseObjectKind.VIEW,
                                    schema = targetDb,
                                ),
                            )
                        }
                    } else if (id.isNotBlank()) {
                        list.add(DatabaseObject(name = id, kind = DatabaseObjectKind.VIEW, schema = targetDb))
                    }
                }
            }
            return@withContext list
        }
        val resp = executeHttp(cfg, resolvedUseHttps, "GET", "/_all_dbs")
        if (resp.status !in 200..299) {
            throw IllegalStateException("Failed to list CouchDB databases (HTTP ${resp.status}): ${extractError(resp.body)}")
        }
        val dbs = JsonCodec.parse(resp.body) as? List<*> ?: emptyList<Any?>()
        dbs.mapNotNull { it?.toString() }
            .filterNot { it.startsWith("_") }
            .sorted()
            .map { DatabaseObject(name = it, kind = DatabaseObjectKind.COLLECTION) }
    }

    override suspend fun describeObject(obj: DatabaseObject): DatabaseObjectDetails? = withContext(ioDispatcher) {
        val cfg = currentConfig ?: return@withContext null
        val dbName = obj.schema ?: obj.name
        val resp = executeHttp(cfg, resolvedUseHttps, "GET", "/${encodeSegment(dbName)}")
        if (resp.status !in 200..299) return@withContext null
        val parsed = runCatching { JsonCodec.parse(resp.body) as? Map<*, *> }.getOrNull() ?: return@withContext null
        val docCount = (parsed["doc_count"] as? Number)?.toLong()
        DatabaseObjectDetails(
            obj = obj,
            fields = listOf(
                DatabaseObjectField("_id", "string", nullable = false, isPrimaryKey = true),
                DatabaseObjectField("_rev", "string", nullable = false),
                DatabaseObjectField("document", "json", nullable = true),
            ),
            rowCountEstimate = docCount,
        )
    }

    override suspend fun browseObject(
        obj: DatabaseObject,
        page: Int,
        pageSize: Int,
    ): ObjectDataPage = withContext(ioDispatcher) {
        val cfg = currentConfig ?: error("No active CouchDB connection.")
        val dbName = obj.schema ?: obj.name
        val skip = page.coerceAtLeast(0) * pageSize.coerceAtLeast(1)
        val limit = pageSize.coerceAtLeast(1) + 1
        val path = if (obj.kind == DatabaseObjectKind.VIEW && obj.name.contains('/')) {
            val slash = obj.name.indexOf('/')
            val design = obj.name.substring(0, slash).removePrefix("_design/")
            val view = obj.name.substring(slash + 1)
            "/${encodeSegment(dbName)}/_design/${encodeSegment(design)}/_view/${encodeSegment(view)}?include_docs=true&limit=$limit&skip=$skip"
        } else {
            "/${encodeSegment(dbName)}/_all_docs?include_docs=true&limit=$limit&skip=$skip"
        }
        val resp = executeHttp(
            cfg,
            resolvedUseHttps,
            "GET",
            path,
        )
        if (resp.status !in 200..299) {
            error("Failed to browse '$dbName' (HTTP ${resp.status}): ${extractError(resp.body)}")
        }
        val parsed = JsonCodec.parse(resp.body) as? Map<*, *> ?: emptyMap<String, Any?>()
        val rawRows = (parsed["rows"] as? List<*>)?.mapNotNull { it as? Map<*, *> } ?: emptyList()
        val hasMore = rawRows.size > pageSize
        val pageRows = if (hasMore) rawRows.take(pageSize) else rawRows

        val columns = listOf(
            DatabaseObjectField("_id", "string", nullable = false, isPrimaryKey = true),
            DatabaseObjectField("_rev", "string", nullable = false),
            DatabaseObjectField("document", "json", nullable = true),
        )
        val records = pageRows.map { row ->
            val id = row["id"]?.toString().orEmpty()
            val doc = row["doc"] as? Map<*, *>
            val rev = doc?.get("_rev")?.toString()
                ?: (row["value"] as? Map<*, *>)?.get("rev")?.toString()
                ?: ""
            val docJson = if (doc != null) JsonCodec.stringify(doc) else "{}"
            DataRecord(
                key = RecordKey.DocumentId(id),
                values = listOf(CellValue.Text(id), CellValue.Text(rev), CellValue.Text(docJson)),
            )
        }
        ObjectDataPage(
            obj = obj,
            columns = columns,
            rows = records,
            page = page,
            pageSize = pageSize,
            hasMore = hasMore,
            isEditable = obj.kind == DatabaseObjectKind.COLLECTION,
        )
    }

    override suspend fun insertRecord(
        obj: DatabaseObject,
        values: Map<String, DataValue>,
    ): Result<Unit> = withContext(ioDispatcher) {
        runCatching {
            val cfg = currentConfig ?: error("No active CouchDB connection.")
            val dbName = obj.schema ?: obj.name
            val payload = buildDocumentPayload(values)
            val id = payload["_id"]?.toString()?.takeIf { it.isNotBlank() }
            val resp = if (id != null) {
                executeHttp(
                    cfg,
                    resolvedUseHttps,
                    "PUT",
                    "/${encodeSegment(dbName)}/${encodeSegment(id)}",
                    JsonCodec.stringify(payload),
                )
            } else {
                payload.remove("_id")
                executeHttp(
                    cfg,
                    resolvedUseHttps,
                    "POST",
                    "/${encodeSegment(dbName)}",
                    JsonCodec.stringify(payload),
                )
            }
            if (resp.status !in 200..299) {
                error("Insert failed (HTTP ${resp.status}): ${extractError(resp.body)}")
            }
            Unit
        }
    }

    override suspend fun insertRecords(
        obj: DatabaseObject,
        rows: List<Map<String, DataValue>>,
        atomicity: ImportAtomicityPolicy,
    ): DataImportResult = withContext(ioDispatcher) {
        if (atomicity == ImportAtomicityPolicy.ATOMIC) {
            return@withContext DataImportResult(
                insertedCount = 0,
                failedCount = rows.size,
                rolledBack = false,
                errors = listOf("CouchDB does not support atomic multi-document transactions."),
            )
        }
        var inserted = 0
        val errors = mutableListOf<String>()
        rows.forEachIndexed { idx, row ->
            val res = insertRecord(obj, row)
            if (res.isSuccess) inserted++
            else errors.add("Row ${idx + 1}: ${res.exceptionOrNull()?.message ?: "Insert failed"}")
        }
        DataImportResult(insertedCount = inserted, failedCount = rows.size - inserted, errors = errors)
    }

    override suspend fun updateRecord(
        obj: DatabaseObject,
        key: RecordKey,
        updates: Map<String, DataValue>,
    ): Result<Unit> = withContext(ioDispatcher) {
        runCatching {
            val cfg = currentConfig ?: error("No active CouchDB connection.")
            val docId = (key as? RecordKey.DocumentId)?.id ?: error("CouchDB updates require a DocumentId key.")
            val dbName = obj.schema ?: obj.name
            val encodedPath = "/${encodeSegment(dbName)}/${encodeSegment(docId)}"

            val payload = buildDocumentPayload(updates)
            payload["_id"] = docId
            if (!payload.containsKey("_rev")) {
                val getResp = executeHttp(cfg, resolvedUseHttps, "GET", encodedPath)
                if (getResp.status !in 200..299) {
                    error("Unable to fetch revision for '$docId' (HTTP ${getResp.status}): ${extractError(getResp.body)}")
                }
                val existing = JsonCodec.parse(getResp.body) as? Map<*, *>
                val rev = existing?.get("_rev")?.toString() ?: error("Missing _rev on existing document '$docId'.")
                payload["_rev"] = rev
            }

            val putResp = executeHttp(cfg, resolvedUseHttps, "PUT", encodedPath, JsonCodec.stringify(payload))
            if (putResp.status !in 200..299) {
                error("Update failed (HTTP ${putResp.status}): ${extractError(putResp.body)}")
            }
            Unit
        }
    }

    override suspend fun deleteRecord(
        obj: DatabaseObject,
        key: RecordKey,
    ): Result<Unit> = withContext(ioDispatcher) {
        runCatching {
            val cfg = currentConfig ?: error("No active CouchDB connection.")
            val docId = (key as? RecordKey.DocumentId)?.id ?: error("CouchDB deletes require a DocumentId key.")
            val dbName = obj.schema ?: obj.name
            val basePath = "/${encodeSegment(dbName)}/${encodeSegment(docId)}"
            val getResp = executeHttp(cfg, resolvedUseHttps, "GET", basePath)
            if (getResp.status !in 200..299) {
                error("Unable to fetch revision for '$docId' (HTTP ${getResp.status}): ${extractError(getResp.body)}")
            }
            val rev = (JsonCodec.parse(getResp.body) as? Map<*, *>)?.get("_rev")?.toString()
                ?: error("Missing _rev on document '$docId'.")
            val delResp = executeHttp(cfg, resolvedUseHttps, "DELETE", "$basePath?rev=${encodeSegment(rev)}")
            if (delResp.status !in 200..299) {
                error("Delete failed (HTTP ${delResp.status}): ${extractError(delResp.body)}")
            }
            Unit
        }
    }

    override suspend fun executeCommand(
        command: String,
        maxRows: Int,
        onCancelHook: ((() -> Unit) -> Unit)?,
    ): QueryExecutionSummary = withContext(ioDispatcher) {
        val startNanos = System.nanoTime()
        val cfg = currentConfig ?: return@withContext QueryExecutionSummary(
            results = listOf(QueryResult.Error("No active CouchDB connection.", command, 0, durationMs = 0L)),
            totalDurationMs = 0L,
        )
        val cancelled = AtomicBoolean(false)
        val commandHttp = AtomicReference<HttpURLConnection?>(null)
        onCancelHook?.invoke {
            cancelled.set(true)
            val conn = commandHttp.getAndSet(null)
            if (conn != null) {
                Thread({ runCatching { conn.disconnect() } }, "mind-couch-cancel").apply {
                    isDaemon = true
                    start()
                }
            }
        }

        val trimmed = command.trim()
        if (trimmed.isEmpty()) {
            return@withContext QueryExecutionSummary(emptyList(), 0L)
        }
        if (cancelled.get()) {
            return@withContext QueryExecutionSummary(
                results = listOf(QueryResult.Error("Command cancelled.", command, 0, durationMs = 0L)),
                totalDurationMs = 0L,
            )
        }

        val result: QueryResult = try {
            if (trimmed.startsWith("{")) {
                executeJsonCommand(cfg, trimmed, maxRows, startNanos, commandHttp, cancelled)
            } else {
                executeHttpCommand(cfg, trimmed, maxRows, startNanos, commandHttp, cancelled)
            }
        } catch (e: Exception) {
            QueryResult.Error(
                message = e.message ?: if (cancelled.get()) "Command cancelled." else "CouchDB command failed.",
                statementSql = command,
                statementStartOffset = 0,
                durationMs = elapsedMs(startNanos),
            )
        } finally {
            commandHttp.set(null)
        }
        QueryExecutionSummary(results = listOf(result), totalDurationMs = elapsedMs(startNanos))
    }

    private fun executeJsonCommand(
        cfg: ConnectionConfig.Remote,
        jsonText: String,
        maxRows: Int,
        startNanos: Long,
        commandHttp: AtomicReference<HttpURLConnection?>,
        cancelled: AtomicBoolean,
    ): QueryResult {
        val parsed = JsonCodec.parse(jsonText) as? Map<*, *>
            ?: return QueryResult.Error("Command JSON must be an object.", jsonText, 0, durationMs = elapsedMs(startNanos))
        val db = cfg.database.trim()

        return when {
            parsed.containsKey("source") && parsed.containsKey("target") -> {
                val resp = executeHttp(cfg, resolvedUseHttps, "POST", "/_replicate", jsonText, cancelConnSlot = commandHttp, cancelledFlag = cancelled)
                mapHttpResponse(resp, jsonText, maxRows, startNanos)
            }
            parsed.containsKey("design") && parsed.containsKey("view") -> {
                require(db.isNotEmpty()) { "Select or configure a database to query a CouchDB view." }
                val design = encodeSegment(parsed["design"].toString())
                val view = encodeSegment(parsed["view"].toString())
                val resp = executeHttp(
                    cfg,
                    resolvedUseHttps,
                    "GET",
                    "/${encodeSegment(db)}/_design/$design/_view/$view?limit=${maxRows + 1}",
                    cancelConnSlot = commandHttp,
                    cancelledFlag = cancelled,
                )
                mapHttpResponse(resp, jsonText, maxRows, startNanos)
            }
            else -> {
                require(db.isNotEmpty()) { "Select or configure a database to run a Mango _find query." }
                val payload = LinkedHashMap<String, Any?>()
                for ((k, v) in parsed) payload[k.toString()] = v
                if (!payload.containsKey("limit")) payload["limit"] = maxRows + 1
                val resp = executeHttp(
                    cfg,
                    resolvedUseHttps,
                    "POST",
                    "/${encodeSegment(db)}/_find",
                    JsonCodec.stringify(payload),
                    cancelConnSlot = commandHttp,
                    cancelledFlag = cancelled,
                )
                mapHttpResponse(resp, jsonText, maxRows, startNanos)
            }
        }
    }

    private fun executeHttpCommand(
        cfg: ConnectionConfig.Remote,
        line: String,
        maxRows: Int,
        startNanos: Long,
        commandHttp: AtomicReference<HttpURLConnection?>,
        cancelled: AtomicBoolean,
    ): QueryResult {
        val parts = line.split(Regex("\\s+"), limit = 3)
        val method = parts[0].uppercase()
        if (method !in setOf("GET", "POST", "PUT", "DELETE", "HEAD") || parts.size < 2) {
            return QueryResult.Error(
                message = "Expected JSON Mango query ({ \"selector\": ... }) or HTTP command (e.g. GET /_all_dbs).",
                statementSql = line,
                statementStartOffset = 0,
                durationMs = elapsedMs(startNanos),
            )
        }
        val path = parts[1]
        val body = parts.getOrNull(2)
        val resp = executeHttp(
            cfg,
            resolvedUseHttps,
            method,
            path,
            body,
            cancelConnSlot = commandHttp,
            cancelledFlag = cancelled,
        )
        return mapHttpResponse(resp, line, maxRows, startNanos)
    }

    private fun mapHttpResponse(
        resp: HttpResponse,
        command: String,
        maxRows: Int,
        startNanos: Long,
    ): QueryResult {
        val duration = elapsedMs(startNanos)
        if (resp.status !in 200..299) {
            return QueryResult.Error(
                message = "HTTP ${resp.status}: ${extractError(resp.body)}",
                statementSql = command,
                statementStartOffset = 0,
                durationMs = duration,
            )
        }
        val parsed = runCatching { JsonCodec.parse(resp.body) }.getOrNull()
        if (parsed is Map<*, *>) {
            val docs = (parsed["docs"] as? List<*>) ?: (parsed["rows"] as? List<*>)
            if (docs != null) {
                val truncated = docs.size > maxRows
                val slice = if (truncated) docs.take(maxRows) else docs
                val rows = slice.map { item ->
                    val m = item as? Map<*, *>
                    val id = m?.get("_id")?.toString() ?: m?.get("id")?.toString() ?: ""
                    listOf(CellValue.Text(id), CellValue.Text(JsonCodec.stringify(item)))
                }
                return QueryResult.Rows(
                    columns = listOf("_id", "document"),
                    rows = rows,
                    truncated = truncated,
                    durationMs = duration,
                )
            }
            if (parsed["ok"] == true) {
                return QueryResult.Update(
                    affectedRows = 1L,
                    message = resp.body.trim(),
                    durationMs = duration,
                )
            }
        }
        return QueryResult.Rows(
            columns = listOf("response"),
            rows = listOf(listOf(CellValue.Text(resp.body.trim()))),
            truncated = false,
            durationMs = duration,
        )
    }

    private fun buildDocumentPayload(values: Map<String, DataValue>): LinkedHashMap<String, Any?> {
        val docText = (values["document"] as? DataValue.Text)?.value
        if (!docText.isNullOrBlank()) {
            val parsed = JsonCodec.parse(docText) as? Map<*, *>
                ?: throw IllegalArgumentException("Document must be a JSON object.")
            val map = LinkedHashMap<String, Any?>()
            for ((k, v) in parsed) map[k.toString()] = v
            (values["_id"] as? DataValue.Text)?.value?.takeIf { it.isNotBlank() }?.let { map["_id"] = it }
            (values["_rev"] as? DataValue.Text)?.value?.takeIf { it.isNotBlank() }?.let { map["_rev"] = it }
            return map
        }
        val map = LinkedHashMap<String, Any?>()
        for ((k, v) in values) {
            if (v is DataValue.Missing) continue
            map[k] = dataValueToJsonObject(v)
        }
        return map
    }

    private fun dataValueToJsonObject(v: DataValue): Any? = when (v) {
        DataValue.Missing, DataValue.Null -> null
        is DataValue.BooleanValue -> v.value
        is DataValue.Integer -> v.value
        is DataValue.Real -> v.value
        is DataValue.Text -> v.value
        is DataValue.Blob -> Base64.getEncoder().encodeToString(v.value)
        is DataValue.ArrayValue -> v.elements.map(::dataValueToJsonObject)
        is DataValue.DocumentValue -> v.fields.mapValues { (_, fv) -> dataValueToJsonObject(fv) }
    }

    private fun requestWithTlsFallback(
        config: ConnectionConfig.Remote,
        method: String,
        path: String,
        body: String? = null,
    ): Pair<Boolean, HttpResponse> {
        val useHttpsFirst = config.tlsMode != TlsMode.DISABLE
        return try {
            useHttpsFirst to executeHttp(config, useHttpsFirst, method, path, body, isProbe = true)
        } catch (e: Exception) {
            if (config.tlsMode == TlsMode.PREFER && HttpTlsHelper.isTlsHandshakeFailure(e)) {
                false to executeHttp(config, false, method, path, body, isProbe = true)
            } else {
                throw e
            }
        }
    }

    private fun executeHttp(
        config: ConnectionConfig.Remote,
        useHttps: Boolean,
        method: String,
        pathAndQuery: String,
        body: String? = null,
        isProbe: Boolean = false,
        cancelConnSlot: AtomicReference<HttpURLConnection?>? = null,
        cancelledFlag: AtomicBoolean? = null,
    ): HttpResponse {
        val conn = HttpTlsHelper.openConnection(
            host = config.host,
            port = config.port,
            pathAndQuery = pathAndQuery,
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
            throw CancellationException("Command cancelled.")
        }
        return try {
            conn.requestMethod = method
            conn.setRequestProperty("Accept", "application/json")
            if (config.username.isNotBlank() || config.password.isNotEmpty()) {
                val creds = "${config.username}:${config.password}".toByteArray(Charsets.UTF_8)
                conn.setRequestProperty("Authorization", "Basic ${Base64.getEncoder().encodeToString(creds)}")
            }
            if (body != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val status = conn.responseCode
            val stream = if (status in 200..299) conn.inputStream else (conn.errorStream ?: conn.inputStream)
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            HttpResponse(status, text)
        } finally {
            cancelConnSlot?.compareAndSet(conn, null)
            conn.disconnect()
        }
    }

    private fun extractError(body: String): String {
        val parsed = runCatching { JsonCodec.parse(body) as? Map<*, *> }.getOrNull()
        val err = parsed?.get("error")?.toString()
        val reason = parsed?.get("reason")?.toString()
        return listOfNotNull(err, reason).joinToString(": ").ifBlank { body.take(200).ifBlank { "Unknown error" } }
    }

    private fun encodeSegment(value: String): String =
        URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")

    private fun elapsedMs(startNanos: Long): Long =
        ((System.nanoTime() - startNanos) / 1_000_000L).coerceAtLeast(0L)
}
