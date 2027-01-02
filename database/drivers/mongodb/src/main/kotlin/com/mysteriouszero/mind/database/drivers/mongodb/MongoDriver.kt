package com.mysteriouszero.mind.database.drivers.mongodb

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
import com.mysteriouszero.mind.database.api.cleanDatabaseDisplayName
import com.mysteriouszero.mind.database.common.JsonCodec
import com.mysteriouszero.mind.database.common.SocketTlsHelper
import java.net.Socket
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private val mongoCapabilities = DatabaseCapabilities(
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

object MongoDriver : DatabaseDriver {
    override val engine: DatabaseEngine = DatabaseEngine(
        id = "mongodb",
        displayName = "MongoDB",
        category = DatabaseCategory.DOCUMENT,
        defaultQueryLanguage = "json",
        defaultPort = 27017,
        supportsRemoteConnections = true,
        requiresDatabaseName = false,
        requiresUsername = false,
        databaseFieldLabel = "Database (optional)",
        databaseFieldPlaceholder = "admin",
    )

    override val capabilities: DatabaseCapabilities = mongoCapabilities

    override fun createExecutor(): DatabaseExecutor = MongoExecutor()
}

/**
 * Pure-Kotlin MongoDB driver over the `OP_MSG` wire protocol with BSON encoding/decoding
 * and SCRAM-SHA-256 authentication. Supports database/collection discovery, document browsing,
 * CRUD, and JSON command execution (`find`, `aggregate`, `insert`, `update`, `delete`, etc.).
 */
class MongoExecutor(
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : CommandExecutor,
    ConnectionTestProvider,
    DatabaseMetadataProvider,
    DatabaseDataProvider {

    override val engine: DatabaseEngine = MongoDriver.engine
    override val capabilities: DatabaseCapabilities = MongoDriver.capabilities

    private val mutex = Mutex()
    private val activeSocket = AtomicReference<Socket?>(null)

    @Volatile
    private var client: MongoClient? = null

    @Volatile
    private var currentConfig: ConnectionConfig.Remote? = null

    private val _activeConnection = MutableStateFlow<DatabaseConnectionInfo?>(null)
    override val activeConnection: StateFlow<DatabaseConnectionInfo?> = _activeConnection.asStateFlow()

    override suspend fun testConnection(config: ConnectionConfig.Remote): Result<String> = withContext(ioDispatcher) {
        runCatching {
            val socket = openAndAuthenticate(config)
            socket.use { s ->
                val temp = MongoClient(s)
                val info = temp.runCommand("admin", linkedMapOf("buildInfo" to 1))
                val version = info["version"]?.toString() ?: "unknown"
                "Connected to MongoDB $version"
            }
        }
    }

    override suspend fun open(config: ConnectionConfig): DatabaseConnectionInfo = withContext(ioDispatcher) {
        val remote = config as? ConnectionConfig.Remote
            ?: throw UnsupportedOperationException("MongoDB only supports remote connections.")
        mutex.withLock {
            val socket = openAndAuthenticate(remote)
            val newClient = MongoClient(socket)
            runCatching { newClient.runCommand(remote.database.trim().ifEmpty { "admin" }, linkedMapOf("ping" to 1)) }
                .onFailure {
                    runCatching { newClient.close() }
                    throw it
                }
            client?.close()
            client = newClient
            activeSocket.set(socket)
            currentConfig = remote
            val dbName = remote.database.trim()
            val display = remote.displayNameOverride?.takeIf { it.isNotBlank() }
                ?: cleanDatabaseDisplayName(if (dbName.isNotEmpty()) "$dbName@${remote.host}" else remote.host)
            val info = DatabaseConnectionInfo(
                id = "mongodb://${remote.host.trim()}:${remote.port}/$dbName",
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
        val startNanos = System.nanoTime()
        val activeClient = client ?: return@withContext QueryExecutionSummary(
            results = listOf(QueryResult.Error("No active MongoDB connection.", command, 0, durationMs = 0L)),
            totalDurationMs = 0L,
        )
        onCancelHook?.invoke { activeSocket.get()?.let { runCatching { it.close() } } }

        val trimmed = command.trim()
        if (trimmed.isEmpty()) return@withContext QueryExecutionSummary(emptyList(), 0L)

        val parsed = runCatching { JsonCodec.parse(trimmed) as? Map<*, *> }.getOrNull()
        if (parsed == null) {
            return@withContext QueryExecutionSummary(
                results = listOf(
                    QueryResult.Error(
                        message = "MongoDB command must be a JSON object (e.g. {\"find\":\"users\",\"filter\":{}}).",
                        statementSql = command,
                        statementStartOffset = 0,
                        durationMs = elapsedMs(startNanos),
                    ),
                ),
                totalDurationMs = elapsedMs(startNanos),
            )
        }

        val cmdMap = LinkedHashMap<String, Any?>(parsed.size)
        for ((k, v) in parsed) cmdMap[k.toString()] = v
        val targetDb = currentConfig?.database?.trim()?.takeIf { it.isNotEmpty() } ?: "admin"

        val result = try {
            val resp = mutex.withLock {
                val first = activeClient.runCommand(targetDb, cmdMap)
                collectCursorPages(activeClient, targetDb, first, maxRows)
            }
            mapMongoResponse(resp, command, maxRows, elapsedMs(startNanos))
        } catch (e: Exception) {
            QueryResult.Error(
                message = e.message ?: "MongoDB command failed.",
                statementSql = command,
                statementStartOffset = 0,
                durationMs = elapsedMs(startNanos),
            )
        }
        QueryExecutionSummary(results = listOf(result), totalDurationMs = elapsedMs(startNanos))
    }

    override suspend fun listObjects(): List<DatabaseObject> = withContext(ioDispatcher) {
        val activeClient = client ?: return@withContext emptyList()
        val configuredDb = currentConfig?.database?.trim().orEmpty()
        val dbs = if (configuredDb.isNotEmpty()) {
            listOf(configuredDb)
        } else {
            val resp = mutex.withLock {
                runCatching { activeClient.runCommand("admin", linkedMapOf("listDatabases" to 1, "nameOnly" to true)) }.getOrNull()
            }
            val dbList = (resp?.get("databases") as? List<*>)?.mapNotNull { (it as? Map<*, *>)?.get("name")?.toString() }.orEmpty()
            dbList.filterNot { it in SYSTEM_DBS }.ifEmpty { dbList }
        }

        val objects = ArrayList<DatabaseObject>()
        for (db in dbs) {
            val resp = mutex.withLock {
                runCatching { activeClient.runCommand(db, linkedMapOf("listCollections" to 1)) }.getOrNull()
            } ?: continue
            val cursor = resp["cursor"] as? Map<*, *> ?: continue
            val batch = cursor["firstBatch"] as? List<*> ?: continue
            for (item in batch) {
                val m = item as? Map<*, *> ?: continue
                val name = m["name"]?.toString() ?: continue
                if (name.startsWith("system.")) continue
                val type = m["type"]?.toString().orEmpty()
                val kind = if (type.equals("view", ignoreCase = true)) DatabaseObjectKind.VIEW else DatabaseObjectKind.COLLECTION
                objects.add(DatabaseObject(name = name, kind = kind, schema = db))
            }
        }
        objects.sortedWith(compareBy({ it.schema.orEmpty() }, { it.name }))
    }

    override suspend fun describeObject(obj: DatabaseObject): DatabaseObjectDetails? = withContext(ioDispatcher) {
        val activeClient = client ?: return@withContext null
        val db = obj.schema?.takeIf { it.isNotBlank() } ?: currentConfig?.database?.trim()?.ifEmpty { "admin" } ?: "admin"
        val resp = mutex.withLock {
            runCatching {
                activeClient.runCommand(db, linkedMapOf("find" to obj.name, "limit" to 1))
            }.getOrNull()
        }
        val firstDoc = ((resp?.get("cursor") as? Map<*, *>)?.get("firstBatch") as? List<*>)?.firstOrNull() as? Map<*, *>
        val fields = linkedMapOf(
            "_id" to DatabaseObjectField("_id", "any", nullable = false, isPrimaryKey = true),
            "document" to DatabaseObjectField("document", "json", nullable = true),
        )
        firstDoc?.forEach { (k, v) ->
            val key = k.toString()
            if (key != "_id") {
                fields[key] = DatabaseObjectField(key, inferBsonTypeName(v), nullable = true)
            }
        }
        DatabaseObjectDetails(obj = obj, fields = fields.values.toList())
    }

    override suspend fun browseObject(
        obj: DatabaseObject,
        page: Int,
        pageSize: Int,
    ): ObjectDataPage = withContext(ioDispatcher) {
        val activeClient = client ?: error("No active MongoDB connection.")
        val db = obj.schema?.takeIf { it.isNotBlank() } ?: currentConfig?.database?.trim()?.ifEmpty { "admin" } ?: "admin"
        val skip = page.coerceAtLeast(0) * pageSize.coerceAtLeast(1)
        val limit = pageSize.coerceAtLeast(1) + 1
        val resp = mutex.withLock {
            activeClient.runCommand(db, linkedMapOf("find" to obj.name, "skip" to skip, "limit" to limit))
        }
        val ok = (resp["ok"] as? Number)?.toDouble() ?: 0.0
        if (ok != 1.0) {
            error(resp["errmsg"]?.toString() ?: "MongoDB find failed.")
        }
        val batch = ((resp["cursor"] as? Map<*, *>)?.get("firstBatch") as? List<*>)?.mapNotNull { it as? Map<*, *> }.orEmpty()
        val hasMore = batch.size > pageSize
        val pageDocs = if (hasMore) batch.take(pageSize) else batch
        val columns = listOf(
            DatabaseObjectField("_id", "any", nullable = false, isPrimaryKey = true),
            DatabaseObjectField("document", "json", nullable = true),
        )
        val records = pageDocs.map { doc ->
            val id = doc["_id"]?.toString().orEmpty()
            DataRecord(
                key = RecordKey.DocumentId(id),
                values = listOf(CellValue.Text(id), CellValue.Text(JsonCodec.stringify(doc))),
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
            val activeClient = client ?: error("No active MongoDB connection.")
            val db = obj.schema?.takeIf { it.isNotBlank() } ?: currentConfig?.database?.trim()?.ifEmpty { "admin" } ?: "admin"
            val doc = buildDocumentPayload(values)
            val resp = mutex.withLock {
                activeClient.runCommand(db, linkedMapOf("insert" to obj.name, "documents" to listOf(doc)))
            }
            requireOk(resp, "Insert")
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
                errors = listOf("Atomic multi-document import without replica-set transaction context is not supported."),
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
            val activeClient = client ?: error("No active MongoDB connection.")
            val docId = (key as? RecordKey.DocumentId)?.id ?: error("MongoDB updates require a DocumentId key.")
            val db = obj.schema?.takeIf { it.isNotBlank() } ?: currentConfig?.database?.trim()?.ifEmpty { "admin" } ?: "admin"
            val doc = buildDocumentPayload(updates)
            doc.remove("_id")
            val resp = mutex.withLock {
                activeClient.runCommand(
                    db,
                    linkedMapOf(
                        "update" to obj.name,
                        "updates" to listOf(
                            linkedMapOf(
                                "q" to idFilter(docId),
                                "u" to linkedMapOf("\$set" to doc),
                            ),
                        ),
                    ),
                )
            }
            requireOk(resp, "Update")
        }
    }

    override suspend fun deleteRecord(
        obj: DatabaseObject,
        key: RecordKey,
    ): Result<Unit> = withContext(ioDispatcher) {
        runCatching {
            val activeClient = client ?: error("No active MongoDB connection.")
            val docId = (key as? RecordKey.DocumentId)?.id ?: error("MongoDB deletes require a DocumentId key.")
            val db = obj.schema?.takeIf { it.isNotBlank() } ?: currentConfig?.database?.trim()?.ifEmpty { "admin" } ?: "admin"
            val resp = mutex.withLock {
                activeClient.runCommand(
                    db,
                    linkedMapOf(
                        "delete" to obj.name,
                        "deletes" to listOf(
                            linkedMapOf("q" to idFilter(docId), "limit" to 1),
                        ),
                    ),
                )
            }
            requireOk(resp, "Delete")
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
            val mongoClient = MongoClient(socket)
            mongoClient.runCommand("admin", linkedMapOf("hello" to 1))
            if (config.username.isNotBlank()) {
                val authDb = config.database.trim().ifEmpty { "admin" }
                try {
                    mongoClient.authenticateScramSha256(authDb, config.username, config.password)
                } catch (e: Exception) {
                    if (authDb != "admin") {
                        mongoClient.authenticateScramSha256("admin", config.username, config.password)
                    } else {
                        throw e
                    }
                }
            }
            socket
        } catch (e: Exception) {
            runCatching { socket.close() }
            throw e
        }
    }

    private fun idFilter(docId: String): LinkedHashMap<String, Any?> {
        val isHex24 = docId.length == 24 && docId.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
        return if (isHex24) {
            linkedMapOf("_id" to linkedMapOf("\$in" to listOf(docId, BsonObjectId(docId))))
        } else {
            linkedMapOf("_id" to docId)
        }
    }

    private fun collectCursorPages(
        activeClient: MongoClient,
        db: String,
        initial: LinkedHashMap<String, Any?>,
        maxRows: Int,
    ): LinkedHashMap<String, Any?> {
        val cursor = initial["cursor"] as? Map<*, *> ?: return initial
        var cursorId = (cursor["id"] as? Number)?.toLong() ?: 0L
        val ns = cursor["ns"]?.toString().orEmpty()
        val collName = ns.substringAfter('.', "")
        if (cursorId == 0L || collName.isEmpty()) return initial
        val combined = ((cursor["firstBatch"] as? List<*>) ?: emptyList<Any?>()).toMutableList()
        while (cursorId != 0L && combined.size <= maxRows) {
            val more = activeClient.runCommand(db, linkedMapOf("getMore" to cursorId, "collection" to collName))
            val ok = (more["ok"] as? Number)?.toDouble() ?: 0.0
            if (ok != 1.0) break
            val nextCursor = more["cursor"] as? Map<*, *> ?: break
            val nextBatch = nextCursor["nextBatch"] as? List<*> ?: break
            combined.addAll(nextBatch)
            cursorId = (nextCursor["id"] as? Number)?.toLong() ?: 0L
        }
        val updatedCursor = LinkedHashMap<String, Any?>(cursor.size).apply {
            for ((k, v) in cursor) put(k.toString(), v)
            put("firstBatch", combined)
            put("id", cursorId)
        }
        return LinkedHashMap<String, Any?>(initial.size).apply {
            putAll(initial)
            put("cursor", updatedCursor)
        }
    }

    private fun mapMongoResponse(
        resp: Map<String, Any?>,
        command: String,
        maxRows: Int,
        durationMs: Long,
    ): QueryResult {
        val ok = (resp["ok"] as? Number)?.toDouble() ?: 0.0
        if (ok != 1.0) {
            return QueryResult.Error(
                message = resp["errmsg"]?.toString() ?: "MongoDB command error",
                statementSql = command,
                statementStartOffset = 0,
                durationMs = durationMs,
            )
        }
        val cursor = resp["cursor"] as? Map<*, *>
        val batch = cursor?.get("firstBatch") as? List<*>
        if (batch != null) {
            val truncated = batch.size > maxRows
            val slice = if (truncated) batch.take(maxRows) else batch
            val rows = slice.map { item ->
                val m = item as? Map<*, *>
                val id = m?.get("_id")?.toString() ?: ""
                listOf(CellValue.Text(id), CellValue.Text(JsonCodec.stringify(item)))
            }
            return QueryResult.Rows(listOf("_id", "document"), rows, truncated, durationMs)
        }
        val n = (resp["n"] as? Number)?.toLong()
        if (n != null) {
            return QueryResult.Update(n, JsonCodec.stringify(resp), durationMs)
        }
        return QueryResult.Rows(
            columns = listOf("response"),
            rows = listOf(listOf(CellValue.Text(JsonCodec.stringify(resp)))),
            truncated = false,
            durationMs = durationMs,
        )
    }

    private fun buildDocumentPayload(values: Map<String, DataValue>): LinkedHashMap<String, Any?> {
        val docText = (values["document"] as? DataValue.Text)?.value
        if (!docText.isNullOrBlank()) {
            val parsed = JsonCodec.parse(docText) as? Map<*, *>
                ?: throw IllegalArgumentException("Document must be a JSON object.")
            val map = LinkedHashMap<String, Any?>(parsed.size)
            for ((k, v) in parsed) map[k.toString()] = v
            (values["_id"] as? DataValue.Text)?.value?.takeIf { it.isNotBlank() }?.let { map["_id"] = it }
            return map
        }
        val map = LinkedHashMap<String, Any?>()
        for ((k, v) in values) {
            if (v is DataValue.Missing) continue
            map[k] = dataValueToBsonValue(v)
        }
        return map
    }

    private fun dataValueToBsonValue(v: DataValue): Any? = when (v) {
        DataValue.Missing, DataValue.Null -> null
        is DataValue.BooleanValue -> v.value
        is DataValue.Integer -> v.value
        is DataValue.Real -> v.value
        is DataValue.Text -> v.value
        is DataValue.Blob -> v.value
        is DataValue.ArrayValue -> v.elements.map(::dataValueToBsonValue)
        is DataValue.DocumentValue -> v.fields.mapValues { (_, fv) -> dataValueToBsonValue(fv) }
    }

    private fun inferBsonTypeName(v: Any?): String = when (v) {
        null -> "null"
        is Boolean -> "boolean"
        is Int, is Long -> "integer"
        is Double, is Float -> "double"
        is ByteArray -> "binary"
        is List<*> -> "array"
        is Map<*, *> -> "object"
        else -> "string"
    }

    private fun requireOk(resp: Map<String, Any?>, op: String) {
        val ok = (resp["ok"] as? Number)?.toDouble() ?: 0.0
        if (ok != 1.0) {
            error("$op failed: ${resp["errmsg"]?.toString() ?: "Unknown error"}")
        }
    }

    private fun elapsedMs(startNanos: Long): Long =
        ((System.nanoTime() - startNanos) / 1_000_000L).coerceAtLeast(0L)

    companion object {
        private val SYSTEM_DBS = setOf("admin", "local", "config")
    }
}
