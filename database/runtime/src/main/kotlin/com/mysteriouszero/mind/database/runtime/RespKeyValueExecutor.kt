package com.mysteriouszero.mind.database.runtime

import com.mysteriouszero.mind.database.api.CellValue
import com.mysteriouszero.mind.database.api.CommandExecutor
import com.mysteriouszero.mind.database.api.ConnectionConfig
import com.mysteriouszero.mind.database.api.ConnectionTestProvider
import com.mysteriouszero.mind.database.api.DataImportResult
import com.mysteriouszero.mind.database.api.DataRecord
import com.mysteriouszero.mind.database.api.DataValue
import com.mysteriouszero.mind.database.api.DatabaseCapabilities
import com.mysteriouszero.mind.database.api.DatabaseConnectionInfo
import com.mysteriouszero.mind.database.api.DatabaseDataProvider
import com.mysteriouszero.mind.database.api.DatabaseEngine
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
import com.mysteriouszero.mind.database.api.cleanDatabaseDisplayName
import com.mysteriouszero.mind.database.common.SocketTlsHelper
import java.io.IOException
import java.net.Socket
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

/**
 * Shared RESP2/RESP3 key-value executor for Redis and Valkey drivers.
 */
class RespKeyValueExecutor(
    override val engine: DatabaseEngine,
    override val capabilities: DatabaseCapabilities,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : CommandExecutor,
    ConnectionTestProvider,
    DatabaseMetadataProvider,
    DatabaseDataProvider {

    private val mutex = Mutex()
    private val activeSocket = AtomicReference<Socket?>(null)

    @Volatile
    private var client: RespClient? = null

    @Volatile
    private var currentConfig: ConnectionConfig.Remote? = null

    private val _activeConnection = MutableStateFlow<DatabaseConnectionInfo?>(null)
    override val activeConnection: StateFlow<DatabaseConnectionInfo?> = _activeConnection.asStateFlow()

    override suspend fun testConnection(config: ConnectionConfig.Remote): Result<String> = withContext(ioDispatcher) {
        runCatching {
            val socket = openAndAuthenticate(config)
            socket.use { s ->
                val tempClient = RespClient(s)
                val pong = tempClient.execute("PING")
                val info = runCatching { tempClient.execute("INFO", "server") }.getOrNull()
                val version = extractServerVersion(info)
                val dbIdx = parseDbIndex(config.database)
                val suffix = if (version != null) " ($version, db $dbIdx)" else " (db $dbIdx)"
                val reply = (pong as? RespValue.SimpleString)?.value ?: "PONG"
                "Connected to ${engine.displayName}: $reply$suffix"
            }
        }
    }

    override suspend fun open(config: ConnectionConfig): DatabaseConnectionInfo = withContext(ioDispatcher) {
        val remote = config as? ConnectionConfig.Remote
            ?: throw UnsupportedOperationException("${engine.displayName} only supports remote TCP/TLS connections.")
        mutex.withLock {
            val socket = openAndAuthenticate(remote)
            val newClient = RespClient(socket)
            runCatching { newClient.execute("PING") }.onFailure {
                runCatching { newClient.close() }
                throw it
            }
            client?.close()
            client = newClient
            activeSocket.set(socket)
            currentConfig = remote
            val dbIdx = parseDbIndex(remote.database)
            val display = remote.displayNameOverride?.takeIf { it.isNotBlank() }
                ?: cleanDatabaseDisplayName("${remote.host}:$dbIdx")
            val info = DatabaseConnectionInfo(
                id = "${engine.id}://${remote.host.trim()}:${remote.port}/$dbIdx",
                displayName = display,
                path = "${remote.host.trim()}:${remote.port}/$dbIdx",
                isInMemory = false,
                engineId = engine.id,
                isRemote = true,
            )
            _activeConnection.value = info
            info
        }
    }

    override suspend fun close() = withContext(ioDispatcher) {
        activeSocket.getAndSet(null)?.let { runCatching { it.close() } }
        mutex.withLock {
            client?.close()
            client = null
            currentConfig = null
            _activeConnection.value = null
        }
    }

    override suspend fun executeCommand(
        command: String,
        maxRows: Int,
        onCancelHook: ((() -> Unit) -> Unit)?,
    ): QueryExecutionSummary = withContext(ioDispatcher) {
        val scriptStart = System.nanoTime()
        if (currentConfig == null && client == null) {
            return@withContext QueryExecutionSummary(
                results = listOf(QueryResult.Error("No active ${engine.displayName} connection.", command, 0, durationMs = 0L)),
                totalDurationMs = 0L,
            )
        }
        val cancelled = AtomicBoolean(false)
        onCancelHook?.invoke {
            cancelled.set(true)
            invalidateConnectionAsync()
        }

        val lines = command.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") && !it.startsWith("//") }
        if (lines.isEmpty()) return@withContext QueryExecutionSummary(emptyList(), 0L)

        val results = ArrayList<QueryResult>(lines.size)
        for (line in lines) {
            if (cancelled.get()) {
                results.add(
                    QueryResult.Error(
                        message = "${engine.displayName} command cancelled.",
                        statementSql = line,
                        statementStartOffset = 0,
                        durationMs = 0L,
                    ),
                )
                break
            }
            val cmdStart = System.nanoTime()
            try {
                val tokens = tokenizeCommand(line)
                if (tokens.isEmpty()) continue
                val resp = mutex.withLock {
                    if (cancelled.get()) error("${engine.displayName} command cancelled.")
                    val activeClient = ensureClient()
                    try {
                        activeClient.execute(tokens)
                    } catch (e: RespServerException) {
                        // Top-level server errors leave the RESP stream aligned on the next reply.
                        throw e
                    } catch (e: Exception) {
                        // Transport/framing/timeout errors may leave unread or partial bytes on the socket.
                        invalidateConnectionSync()
                        throw e
                    }
                }
                results.add(mapRespToQueryResult(resp, maxRows, elapsedMs(cmdStart)))
            } catch (e: Exception) {
                results.add(
                    QueryResult.Error(
                        message = e.message ?: if (cancelled.get()) "${engine.displayName} command cancelled." else "${engine.displayName} command failed.",
                        statementSql = line,
                        statementStartOffset = 0,
                        durationMs = elapsedMs(cmdStart),
                    ),
                )
                break
            }
        }
        QueryExecutionSummary(results = results, totalDurationMs = elapsedMs(scriptStart))
    }

    override suspend fun listObjects(): List<DatabaseObject> = withContext(ioDispatcher) {
        val activeClient = client ?: return@withContext emptyList()
        val keys = LinkedHashSet<String>()
        mutex.withLock {
            var cursor = "0"
            var iterations = 0
            do {
                val resp = activeClient.execute("SCAN", cursor, "COUNT", "200")
                val arr = (resp as? RespValue.ArrayValue)?.items ?: break
                if (arr.size < 2) break
                cursor = scalarText(arr[0]) ?: "0"
                val batch = (arr[1] as? RespValue.ArrayValue)?.items.orEmpty()
                for (item in batch) {
                    val key = scalarText(item) ?: continue
                    keys.add(key)
                    if (keys.size >= 500) break
                }
                iterations++
            } while (cursor != "0" && keys.size < 500 && iterations < 20)
        }
        keys.sorted().map { DatabaseObject(name = it, kind = DatabaseObjectKind.OTHER) }
    }

    override suspend fun describeObject(obj: DatabaseObject): DatabaseObjectDetails? = withContext(ioDispatcher) {
        val activeClient = client ?: return@withContext null
        val (typeStr, ttl) = mutex.withLock {
            val t = scalarText(activeClient.execute("TYPE", obj.name)) ?: "none"
            val ttlVal = (activeClient.execute("TTL", obj.name) as? RespValue.Integer)?.value ?: -2L
            t to ttlVal
        }
        if (typeStr == "none") return@withContext null
        DatabaseObjectDetails(
            obj = obj,
            fields = listOf(
                DatabaseObjectField("key", "string", nullable = false, isPrimaryKey = true),
                DatabaseObjectField("type", typeStr, nullable = false),
                DatabaseObjectField("ttl_seconds", "integer ($ttl)", nullable = false),
                DatabaseObjectField("value", typeStr, nullable = true),
            ),
        )
    }

    override suspend fun browseObject(
        obj: DatabaseObject,
        page: Int,
        pageSize: Int,
    ): ObjectDataPage = withContext(ioDispatcher) {
        val activeClient = client ?: error("No active ${engine.displayName} connection.")
        val safePage = page.coerceAtLeast(0)
        val safeSize = pageSize.coerceAtLeast(1)
        val start = safePage * safeSize
        val stop = start + safeSize

        mutex.withLock {
            val typeStr = scalarText(activeClient.execute("TYPE", obj.name)) ?: "none"
            val ttl = (activeClient.execute("TTL", obj.name) as? RespValue.Integer)?.value ?: -2L
            when (typeStr.lowercase()) {
                "string" -> {
                    val raw = executeSafe { it.execute("GET", obj.name) } as? RespValue.BulkString
                    val bytes = raw?.bytes
                    val isUtf8 = bytes == null || RespClient.isValidUtf8(bytes)
                    val cell = when {
                        bytes == null -> CellValue.Null
                        isUtf8 -> CellValue.Text(bytes.toString(Charsets.UTF_8))
                        else -> CellValue.Blob(bytes.size, bytes)
                    }
                    ObjectDataPage(
                        obj = obj,
                        columns = listOf(
                            DatabaseObjectField("key", "string", nullable = false, isPrimaryKey = true),
                            DatabaseObjectField("ttl_seconds", "integer", nullable = false),
                            DatabaseObjectField("value", if (isUtf8) "string" else "blob", nullable = true),
                        ),
                        rows = listOf(
                            DataRecord(
                                key = RecordKey.DocumentId(obj.name),
                                values = listOf(
                                    CellValue.Text(obj.name),
                                    CellValue.Integer(ttl),
                                    cell,
                                ),
                            ),
                        ),
                        page = 0,
                        pageSize = safeSize,
                        hasMore = false,
                        isEditable = isUtf8,
                    )
                }
                "hash" -> {
                    val resp = executeSafe { it.execute("HGETALL", obj.name) }
                    val pairs = when (resp) {
                        is RespValue.MapValue -> resp.entries.entries.map { (k, v) ->
                            (scalarText(k) ?: "") to (scalarText(v) ?: "")
                        }
                        is RespValue.ArrayValue -> resp.items.orEmpty().chunked(2).mapNotNull { chunk ->
                            if (chunk.size < 2) null else (scalarText(chunk[0]) ?: "") to (scalarText(chunk[1]) ?: "")
                        }
                        else -> emptyList()
                    }
                    val sliced = pairs.drop(start).take(safeSize + 1)
                    val hasMore = sliced.size > safeSize
                    val rows = sliced.take(safeSize).map { (field, value) ->
                        DataRecord(
                            key = RecordKey.DocumentId(field),
                            values = listOf(CellValue.Text(field), CellValue.Text(value)),
                        )
                    }
                    ObjectDataPage(
                        obj = obj,
                        columns = listOf(
                            DatabaseObjectField("field", "string", nullable = false, isPrimaryKey = true),
                            DatabaseObjectField("value", "string", nullable = true),
                        ),
                        rows = rows,
                        page = safePage,
                        pageSize = safeSize,
                        hasMore = hasMore,
                        isEditable = false,
                    )
                }
                "list" -> {
                    val items = (activeClient.execute("LRANGE", obj.name, start.toString(), stop.toString()) as? RespValue.ArrayValue)?.items.orEmpty()
                    val hasMore = items.size > safeSize
                    val rows = items.take(safeSize).mapIndexed { idx, item ->
                        DataRecord(
                            key = null,
                            values = listOf(
                                CellValue.Integer((start + idx).toLong()),
                                scalarText(item)?.let { CellValue.Text(it) } ?: CellValue.Null,
                            ),
                        )
                    }
                    ObjectDataPage(
                        obj = obj,
                        columns = listOf(
                            DatabaseObjectField("index", "integer", nullable = false, isPrimaryKey = true),
                            DatabaseObjectField("element", "string", nullable = true),
                        ),
                        rows = rows,
                        page = safePage,
                        pageSize = safeSize,
                        hasMore = hasMore,
                        isEditable = false,
                    )
                }
                "set" -> {
                    val items = (activeClient.execute("SMEMBERS", obj.name) as? RespValue.ArrayValue)?.items.orEmpty()
                    val sliced = items.drop(start).take(safeSize + 1)
                    val hasMore = sliced.size > safeSize
                    val rows = sliced.take(safeSize).map { item ->
                        DataRecord(key = null, values = listOf(scalarText(item)?.let { CellValue.Text(it) } ?: CellValue.Null))
                    }
                    ObjectDataPage(
                        obj = obj,
                        columns = listOf(DatabaseObjectField("member", "string", nullable = false)),
                        rows = rows,
                        page = safePage,
                        pageSize = safeSize,
                        hasMore = hasMore,
                        isEditable = false,
                    )
                }
                "zset" -> {
                    val items = (executeSafe { it.execute("ZRANGE", obj.name, start.toString(), stop.toString(), "WITHSCORES") } as? RespValue.ArrayValue)?.items.orEmpty()
                    val pairs = if (items.firstOrNull() is RespValue.ArrayValue) {
                        items.mapNotNull { entry ->
                            val pair = (entry as? RespValue.ArrayValue)?.items ?: return@mapNotNull null
                            if (pair.size < 2) null else (scalarText(pair[0]) ?: "") to (scalarText(pair[1]) ?: "")
                        }
                    } else {
                        items.chunked(2).mapNotNull { chunk ->
                            if (chunk.size < 2) null else (scalarText(chunk[0]) ?: "") to (scalarText(chunk[1]) ?: "")
                        }
                    }
                    val hasMore = pairs.size > safeSize
                    val rows = pairs.take(safeSize).map { (member, score) ->
                        DataRecord(key = null, values = listOf(CellValue.Text(member), CellValue.Text(score)))
                    }
                    ObjectDataPage(
                        obj = obj,
                        columns = listOf(
                            DatabaseObjectField("member", "string", nullable = false),
                            DatabaseObjectField("score", "double", nullable = false),
                        ),
                        rows = rows,
                        page = safePage,
                        pageSize = safeSize,
                        hasMore = hasMore,
                        isEditable = false,
                    )
                }
                else -> ObjectDataPage(
                    obj = obj,
                    columns = listOf(
                        DatabaseObjectField("key", "string", nullable = false),
                        DatabaseObjectField("type", "string", nullable = false),
                        DatabaseObjectField("ttl_seconds", "integer", nullable = false),
                    ),
                    rows = listOf(
                        DataRecord(
                            key = RecordKey.DocumentId(obj.name),
                            values = listOf(CellValue.Text(obj.name), CellValue.Text(typeStr), CellValue.Integer(ttl)),
                        ),
                    ),
                    page = 0,
                    pageSize = safeSize,
                    hasMore = false,
                    isEditable = false,
                )
            }
        }
    }

    override suspend fun insertRecord(
        obj: DatabaseObject,
        values: Map<String, DataValue>,
    ): Result<Unit> = withContext(ioDispatcher) {
        runCatching {
            val activeClient = client ?: error("No active ${engine.displayName} connection.")
            val key = (values["key"] as? DataValue.Text)?.value?.takeIf { it.isNotBlank() } ?: obj.name
            val value = dataValueToString(values["value"] ?: DataValue.Text(""))
            val ttl = (values["ttl_seconds"] as? DataValue.Integer)?.value
            mutex.withLock {
                activeClient.execute("SET", key, value)
                if (ttl != null && ttl > 0) {
                    activeClient.execute("EXPIRE", key, ttl.toString())
                }
            }
            Unit
        }
    }

    override suspend fun insertRecords(
        obj: DatabaseObject,
        rows: List<Map<String, DataValue>>,
        atomicity: ImportAtomicityPolicy,
    ): DataImportResult = DataImportResult(
        insertedCount = 0,
        failedCount = rows.size,
        errors = listOf("Batch tabular import is not supported for ${engine.displayName}."),
    )

    override suspend fun updateRecord(
        obj: DatabaseObject,
        key: RecordKey,
        updates: Map<String, DataValue>,
    ): Result<Unit> = withContext(ioDispatcher) {
        runCatching {
            val targetKey = (key as? RecordKey.DocumentId)?.id ?: obj.name
            mutex.withLock {
                val activeClient = ensureClient()
                val valueUpdate = updates["value"]
                val ttlUpdate = updates["ttl_seconds"]
                if (valueUpdate != null && valueUpdate != DataValue.Missing) {
                    if (ttlUpdate !is DataValue.Integer) {
                        activeClient.execute("SET", targetKey, dataValueToString(valueUpdate), "KEEPTTL")
                    } else {
                        activeClient.execute("SET", targetKey, dataValueToString(valueUpdate))
                    }
                }
                if (ttlUpdate is DataValue.Integer) {
                    if (ttlUpdate.value < 0) activeClient.execute("PERSIST", targetKey)
                    else activeClient.execute("EXPIRE", targetKey, ttlUpdate.value.toString())
                }
            }
            Unit
        }
    }

    override suspend fun deleteRecord(
        obj: DatabaseObject,
        key: RecordKey,
    ): Result<Unit> = withContext(ioDispatcher) {
        runCatching {
            val activeClient = client ?: error("No active ${engine.displayName} connection.")
            val targetKey = (key as? RecordKey.DocumentId)?.id ?: obj.name
            mutex.withLock {
                activeClient.execute("DEL", targetKey)
            }
            Unit
        }
    }

    private fun openAndAuthenticate(config: ConnectionConfig.Remote): Socket {
        val socket = SocketTlsHelper.connect(
            host = config.host,
            port = config.port,
            tlsMode = config.tlsMode,
            caCertificatePem = config.caCertificatePem,
        )
        return try {
            val respClient = RespClient(socket)
            if (config.password.isNotEmpty()) {
                if (config.username.isNotBlank()) {
                    respClient.execute("AUTH", config.username, config.password)
                } else {
                    respClient.execute("AUTH", config.password)
                }
            }
            val dbIndex = parseDbIndex(config.database)
            if (dbIndex > 0) {
                respClient.execute("SELECT", dbIndex.toString())
            }
            socket
        } catch (e: Exception) {
            runCatching { socket.close() }
            throw e
        }
    }

    private fun parseDbIndex(raw: String): Int {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return 0
        val parsed = trimmed.toIntOrNull()
            ?: throw IllegalArgumentException("Database index must be a non-negative integer (got '$trimmed').")
        require(parsed >= 0) { "Database index must be >= 0 (got $parsed)." }
        return parsed
    }

    private fun mapRespToQueryResult(
        resp: RespValue,
        maxRows: Int,
        durationMs: Long,
    ): QueryResult = when (resp) {
        is RespValue.SimpleString -> {
            if (resp.value == "OK") QueryResult.Update(1L, "OK", durationMs)
            else QueryResult.Rows(listOf("result"), listOf(listOf(CellValue.Text(resp.value))), false, durationMs)
        }
        is RespValue.Error -> QueryResult.Error(resp.message, "", 0, durationMs = durationMs)
        is RespValue.Integer -> QueryResult.Rows(
            columns = listOf("integer"),
            rows = listOf(listOf(CellValue.Integer(resp.value))),
            truncated = false,
            durationMs = durationMs,
        )
        is RespValue.DoubleValue -> QueryResult.Rows(
            columns = listOf("double"),
            rows = listOf(listOf(CellValue.Real(resp.value))),
            truncated = false,
            durationMs = durationMs,
        )
        is RespValue.BooleanValue -> QueryResult.Rows(
            columns = listOf("boolean"),
            rows = listOf(listOf(CellValue.Text(resp.value.toString()))),
            truncated = false,
            durationMs = durationMs,
        )
        RespValue.Null -> QueryResult.Rows(listOf("result"), listOf(listOf(CellValue.Null)), false, durationMs)
        is RespValue.BulkString -> {
            val bytes = resp.bytes
            val cell = when {
                bytes == null -> CellValue.Null
                RespClient.isValidUtf8(bytes) -> CellValue.Text(bytes.toString(Charsets.UTF_8))
                else -> CellValue.Blob(bytes.size, bytes)
            }
            QueryResult.Rows(
                columns = listOf("value"),
                rows = listOf(listOf(cell)),
                truncated = false,
                durationMs = durationMs,
            )
        }
        is RespValue.ArrayValue -> {
            val items = resp.items.orEmpty()
            val truncated = items.size > maxRows
            val rows = items.take(maxRows).mapIndexed { idx, item ->
                listOf(CellValue.Integer(idx.toLong()), toCellValue(item))
            }
            QueryResult.Rows(listOf("index", "value"), rows, truncated, durationMs)
        }
        is RespValue.MapValue -> {
            val entries = resp.entries.entries.toList()
            val truncated = entries.size > maxRows
            val rows = entries.take(maxRows).map { (k, v) ->
                listOf(toCellValue(k), toCellValue(v))
            }
            QueryResult.Rows(listOf("key", "value"), rows, truncated, durationMs)
        }
    }

    private fun toCellValue(v: RespValue): CellValue = when (v) {
        is RespValue.SimpleString -> CellValue.Text(v.value)
        is RespValue.Error -> CellValue.Text("ERR: ${v.message}")
        is RespValue.BulkString -> {
            val bytes = v.bytes
            when {
                bytes == null -> CellValue.Null
                RespClient.isValidUtf8(bytes) -> CellValue.Text(bytes.toString(Charsets.UTF_8))
                else -> CellValue.Blob(bytes.size, bytes)
            }
        }
        is RespValue.Integer -> CellValue.Integer(v.value)
        is RespValue.DoubleValue -> CellValue.Real(v.value)
        is RespValue.BooleanValue -> CellValue.Text(v.value.toString())
        RespValue.Null -> CellValue.Null
        is RespValue.ArrayValue -> CellValue.Text(v.items?.joinToString(", ", "[", "]") { scalarText(it) ?: "null" } ?: "null")
        is RespValue.MapValue -> CellValue.Text(v.entries.entries.joinToString(", ", "{", "}") { (k, mv) ->
            "${scalarText(k) ?: "null"}: ${scalarText(mv) ?: "null"}"
        })
    }

    private fun scalarText(v: RespValue): String? = when (v) {
        is RespValue.SimpleString -> v.value
        is RespValue.Error -> "ERR: ${v.message}"
        is RespValue.BulkString -> {
            val bytes = v.bytes
            when {
                bytes == null -> null
                RespClient.isValidUtf8(bytes) -> bytes.toString(Charsets.UTF_8)
                else -> toCellValue(v).displayText()
            }
        }
        is RespValue.Integer -> v.value.toString()
        is RespValue.DoubleValue -> v.value.toString()
        is RespValue.BooleanValue -> v.value.toString()
        RespValue.Null -> null
        is RespValue.ArrayValue, is RespValue.MapValue -> toCellValue(v).displayText()
    }

    private fun dataValueToString(v: DataValue): String = when (v) {
        DataValue.Missing, DataValue.Null -> ""
        is DataValue.BooleanValue -> v.value.toString()
        is DataValue.Integer -> v.value.toString()
        is DataValue.Real -> v.value.toString()
        is DataValue.Text -> v.value
        is DataValue.Blob -> v.value.toString(Charsets.UTF_8)
        is DataValue.ArrayValue, is DataValue.DocumentValue -> v.toString()
    }

    private fun extractServerVersion(info: RespValue?): String? {
        val text = (info as? RespValue.BulkString)?.value ?: return null
        val valkeyLine = text.lines().firstOrNull { it.startsWith("valkey_version:") }
        val redisLine = text.lines().firstOrNull { it.startsWith("redis_version:") }
        return (valkeyLine ?: redisLine)?.substringAfter(':')?.trim()?.takeIf { it.isNotEmpty() }
    }

    internal fun tokenizeCommand(line: String): List<String> {
        val tokens = ArrayList<String>()
        val current = StringBuilder()
        var inToken = false
        var quoteChar: Char? = null
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            if (quoteChar != null) {
                if (ch == '\\' && i + 1 < line.length) {
                    val next = line[i + 1]
                    current.append(
                        when (next) {
                            'n' -> '\n'
                            'r' -> '\r'
                            't' -> '\t'
                            else -> next
                        },
                    )
                    i += 2
                    continue
                }
                if (ch == quoteChar) {
                    quoteChar = null
                } else {
                    current.append(ch)
                }
                i++
                continue
            }
            when {
                ch.isWhitespace() -> {
                    if (inToken) {
                        tokens.add(current.toString())
                        current.setLength(0)
                        inToken = false
                    }
                }
                ch == '"' || ch == '\'' -> {
                    quoteChar = ch
                    inToken = true
                }
                else -> {
                    current.append(ch)
                    inToken = true
                }
            }
            i++
        }
        if (quoteChar != null) {
            throw IllegalArgumentException("Unterminated quoted argument in command.")
        }
        if (inToken) tokens.add(current.toString())
        return tokens
    }

    private fun ensureClient(): RespClient {
        val existing = client
        val sock = activeSocket.get()
        if (existing != null && sock != null && !sock.isClosed) {
            return existing
        }
        val remote = currentConfig ?: error("No active ${engine.displayName} connection.")
        val newSock = openAndAuthenticate(remote)
        activeSocket.set(newSock)
        return RespClient(newSock).also { client = it }
    }

    private inline fun <T> executeSafe(block: (RespClient) -> T): T {
        val activeClient = ensureClient()
        return try {
            block(activeClient)
        } catch (e: RespServerException) {
            throw e
        } catch (e: Exception) {
            invalidateConnectionSync()
            throw e
        }
    }

    private fun invalidateConnectionSync() {
        client = null
        activeSocket.getAndSet(null)?.let { runCatching { it.close() } }
    }

    private fun invalidateConnectionAsync() {
        client = null
        val sock = activeSocket.getAndSet(null) ?: return
        Thread({ runCatching { sock.close() } }, "mind-resp-cancel").apply {
            isDaemon = true
            start()
        }
    }

    private fun elapsedMs(startNanos: Long): Long =
        ((System.nanoTime() - startNanos) / 1_000_000L).coerceAtLeast(0L)
}
