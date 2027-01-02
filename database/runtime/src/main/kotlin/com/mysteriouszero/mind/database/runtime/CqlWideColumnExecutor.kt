package com.mysteriouszero.mind.database.runtime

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
import com.mysteriouszero.mind.database.common.SqlDialect
import com.mysteriouszero.mind.database.common.SqlStatementSplitter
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
 * Shared CQL Binary Protocol v4 wide-column executor for Apache Cassandra and ScyllaDB.
 */
class CqlWideColumnExecutor(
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
    private var client: CqlClient? = null

    @Volatile
    private var currentConfig: ConnectionConfig.Remote? = null

    private val _activeConnection = MutableStateFlow<DatabaseConnectionInfo?>(null)
    override val activeConnection: StateFlow<DatabaseConnectionInfo?> = _activeConnection.asStateFlow()

    override suspend fun testConnection(config: ConnectionConfig.Remote): Result<String> = withContext(ioDispatcher) {
        runCatching {
            val socket = SocketTlsHelper.connect(
                host = config.host,
                port = config.port,
                tlsMode = config.tlsMode,
                caCertificatePem = config.caCertificatePem,
            )
            socket.use { s ->
                val temp = CqlClient(s)
                temp.connectAndAuthenticate(config.username, config.password)
                val res = temp.query("SELECT release_version FROM system.local") as? CqlResult.Rows
                val version = res?.rows?.firstOrNull()?.firstOrNull()?.displayText() ?: "unknown"
                if (config.database.isNotBlank()) {
                    temp.query("USE ${quoteIdent(config.database.trim())}")
                }
                "Connected to ${engine.displayName} $version"
            }
        }
    }

    override suspend fun open(config: ConnectionConfig): DatabaseConnectionInfo = withContext(ioDispatcher) {
        val remote = config as? ConnectionConfig.Remote
            ?: throw UnsupportedOperationException("${engine.displayName} only supports remote CQL connections.")
        mutex.withLock {
            val socket = SocketTlsHelper.connect(
                host = remote.host,
                port = remote.port,
                tlsMode = remote.tlsMode,
                caCertificatePem = remote.caCertificatePem,
            )
            val newClient = CqlClient(socket)
            try {
                newClient.connectAndAuthenticate(remote.username, remote.password)
                val ks = remote.database.trim()
                if (ks.isNotEmpty()) {
                    newClient.query("USE ${quoteIdent(ks)}")
                }
            } catch (e: Exception) {
                runCatching { newClient.close() }
                throw e
            }
            client?.close()
            client = newClient
            activeSocket.set(socket)
            currentConfig = remote
            val ks = remote.database.trim()
            val display = remote.displayNameOverride?.takeIf { it.isNotBlank() }
                ?: cleanDatabaseDisplayName(if (ks.isNotEmpty()) "$ks@${remote.host}" else remote.host)
            val info = DatabaseConnectionInfo(
                id = "${engine.id}://${remote.host.trim()}:${remote.port}/$ks",
                displayName = display,
                path = "${remote.host.trim()}:${remote.port}/$ks",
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

        val statements = splitCqlStatements(command)
        if (statements.isEmpty()) return@withContext QueryExecutionSummary(emptyList(), 0L)

        val boundedPageSize = if (maxRows > 0) maxRows + 1 else 500
        val results = ArrayList<QueryResult>(statements.size)
        for (stmt in statements) {
            if (cancelled.get()) {
                results.add(
                    QueryResult.Error(
                        message = "CQL execution cancelled.",
                        statementSql = stmt.sql,
                        statementStartOffset = stmt.startOffset,
                        durationMs = 0L,
                    ),
                )
                break
            }
            val stmtStart = System.nanoTime()
            try {
                val res = mutex.withLock {
                    if (cancelled.get()) error("CQL execution cancelled.")
                    val activeClient = ensureClient()
                    try {
                        val first = activeClient.query(stmt.sql, pageSize = boundedPageSize)
                        if (first is CqlResult.Rows && first.pagingState != null && first.rows.size <= maxRows) {
                            val combined = first.rows.toMutableList()
                            var nextState = first.pagingState
                            while (nextState != null && combined.size <= maxRows) {
                                if (cancelled.get()) error("CQL execution cancelled.")
                                val remaining = (maxRows + 1 - combined.size).coerceAtLeast(1)
                                val nextPage = activeClient.query(stmt.sql, pageSize = remaining, pagingState = nextState)
                                    as? CqlResult.Rows ?: break
                                combined.addAll(nextPage.rows)
                                nextState = nextPage.pagingState
                            }
                            CqlResult.Rows(first.columns, combined, nextState)
                        } else {
                            first
                        }
                    } catch (e: IOException) {
                        invalidateConnectionSync()
                        throw e
                    } catch (e: IllegalStateException) {
                        invalidateConnectionSync()
                        throw e
                    }
                }
                val duration = elapsedMs(stmtStart)
                results.add(
                    when (res) {
                        CqlResult.Void -> QueryResult.Update(0L, "OK", duration)
                        is CqlResult.SetKeyspace -> QueryResult.Update(0L, "Keyspace set to ${res.keyspace}", duration)
                        is CqlResult.SchemaChange -> QueryResult.Update(0L, res.summary, duration)
                        is CqlResult.Rows -> {
                            val truncated = res.rows.size > maxRows || res.pagingState != null
                            QueryResult.Rows(
                                columns = res.columns.map { it.name },
                                rows = if (res.rows.size > maxRows) res.rows.take(maxRows) else res.rows,
                                truncated = truncated,
                                durationMs = duration,
                            )
                        }
                    },
                )
            } catch (e: Exception) {
                results.add(
                    QueryResult.Error(
                        message = e.message ?: if (cancelled.get()) "CQL execution cancelled." else "CQL query failed.",
                        statementSql = stmt.sql,
                        statementStartOffset = stmt.startOffset,
                        durationMs = elapsedMs(stmtStart),
                    ),
                )
                break
            }
        }
        QueryExecutionSummary(results = results, totalDurationMs = elapsedMs(scriptStart))
    }

    override suspend fun listObjects(): List<DatabaseObject> = withContext(ioDispatcher) {
        val activeClient = client ?: return@withContext emptyList()
        val targetKs = currentConfig?.database?.trim().orEmpty()
        val where = if (targetKs.isNotEmpty()) {
            "WHERE keyspace_name = '${escapeLiteral(targetKs)}'"
        } else {
            ""
        }
        val query = "SELECT keyspace_name, table_name FROM system_schema.tables $where"
        val res = mutex.withLock { runCatching { activeClient.query(query) }.getOrNull() } as? CqlResult.Rows
            ?: return@withContext emptyList()

        res.rows.mapNotNull { row ->
            val ks = row.getOrNull(0)?.displayText() ?: return@mapNotNull null
            val tbl = row.getOrNull(1)?.displayText() ?: return@mapNotNull null
            if (targetKs.isEmpty() && ks in SYSTEM_KEYSPACES) return@mapNotNull null
            DatabaseObject(name = tbl, kind = DatabaseObjectKind.TABLE, schema = ks)
        }.sortedWith(compareBy({ it.schema.orEmpty() }, { it.name }))
    }

    override suspend fun describeObject(obj: DatabaseObject): DatabaseObjectDetails? = withContext(ioDispatcher) {
        val activeClient = client ?: return@withContext null
        val ks = obj.schema?.takeIf { it.isNotBlank() } ?: currentConfig?.database?.trim().orEmpty()
        if (ks.isEmpty()) return@withContext null
        val query = "SELECT column_name, type, kind FROM system_schema.columns " +
            "WHERE keyspace_name = '${escapeLiteral(ks)}' AND table_name = '${escapeLiteral(obj.name)}'"
        val res = mutex.withLock { runCatching { activeClient.query(query) }.getOrNull() } as? CqlResult.Rows
            ?: return@withContext null
        val fields = res.rows.mapNotNull { row ->
            val name = row.getOrNull(0)?.displayText() ?: return@mapNotNull null
            val type = row.getOrNull(1)?.displayText() ?: "text"
            val kind = row.getOrNull(2)?.displayText().orEmpty()
            DatabaseObjectField(
                name = name,
                type = type,
                nullable = kind != "partition_key" && kind != "clustering",
                isPrimaryKey = kind == "partition_key" || kind == "clustering",
            )
        }
        DatabaseObjectDetails(obj = obj, fields = fields)
    }

    override suspend fun browseObject(
        obj: DatabaseObject,
        page: Int,
        pageSize: Int,
    ): ObjectDataPage = withContext(ioDispatcher) {
        val activeClient = client ?: error("No active ${engine.displayName} connection.")
        val details = describeObject(obj)
        val ks = obj.schema?.takeIf { it.isNotBlank() } ?: currentConfig?.database?.trim().orEmpty()
        val qualified = if (ks.isNotEmpty()) "${quoteIdent(ks)}.${quoteIdent(obj.name)}" else quoteIdent(obj.name)
        val safePage = page.coerceAtLeast(0)
        val safeSize = pageSize.coerceAtLeast(1)
        var pagingState: ByteArray? = null
        var res: CqlResult.Rows = mutex.withLock {
            activeClient.query("SELECT * FROM $qualified", pageSize = safeSize)
        } as? CqlResult.Rows ?: error("Expected row result from CQL browse.")
        pagingState = res.pagingState
        for (p in 1..safePage) {
            if (pagingState == null) {
                return@withContext ObjectDataPage(
                    obj = obj,
                    columns = details?.fields ?: res.columns.map { DatabaseObjectField(it.name, "text") },
                    rows = emptyList(),
                    page = safePage,
                    pageSize = safeSize,
                    hasMore = false,
                    isEditable = false,
                )
            }
            res = mutex.withLock {
                activeClient.query("SELECT * FROM $qualified", pageSize = safeSize, pagingState = pagingState)
            } as? CqlResult.Rows ?: error("Expected row result from CQL browse.")
            pagingState = res.pagingState
        }
        val hasMore = pagingState != null
        val detailsByName = details?.fields?.associateBy { it.name }.orEmpty()
        val columns = res.columns.map { col ->
            detailsByName[col.name] ?: DatabaseObjectField(col.name, "text")
        }
        ObjectDataPage(
            obj = obj,
            columns = columns,
            rows = res.rows.map { DataRecord(key = null, values = it) },
            page = safePage,
            pageSize = safeSize,
            hasMore = hasMore,
            isEditable = false,
        )
    }

    override suspend fun insertRecord(obj: DatabaseObject, values: Map<String, DataValue>): Result<Unit> =
        Result.failure(UnsupportedOperationException("Use CQL INSERT statements in the editor for ${engine.displayName}."))

    override suspend fun insertRecords(
        obj: DatabaseObject,
        rows: List<Map<String, DataValue>>,
        atomicity: ImportAtomicityPolicy,
    ): DataImportResult = DataImportResult(
        insertedCount = 0,
        failedCount = rows.size,
        errors = listOf("Batch tabular import is not supported for ${engine.displayName}."),
    )

    override suspend fun updateRecord(obj: DatabaseObject, key: RecordKey, updates: Map<String, DataValue>): Result<Unit> =
        Result.failure(UnsupportedOperationException("Use CQL UPDATE statements in the editor for ${engine.displayName}."))

    override suspend fun deleteRecord(obj: DatabaseObject, key: RecordKey): Result<Unit> =
        Result.failure(UnsupportedOperationException("Use CQL DELETE statements in the editor for ${engine.displayName}."))

    private fun ensureClient(): CqlClient {
        val existing = client
        val sock = activeSocket.get()
        if (existing != null && sock != null && !sock.isClosed) {
            return existing
        }
        val remote = currentConfig ?: error("No active ${engine.displayName} connection.")
        val socket = SocketTlsHelper.connect(
            host = remote.host,
            port = remote.port,
            tlsMode = remote.tlsMode,
            caCertificatePem = remote.caCertificatePem,
        )
        val newClient = CqlClient(socket)
        try {
            newClient.connectAndAuthenticate(remote.username, remote.password)
            val ks = remote.database.trim()
            if (ks.isNotEmpty()) {
                newClient.query("USE ${quoteIdent(ks)}")
            }
        } catch (e: Exception) {
            runCatching { newClient.close() }
            throw e
        }
        client = newClient
        activeSocket.set(socket)
        return newClient
    }

    private fun invalidateConnectionSync() {
        client = null
        activeSocket.getAndSet(null)?.let { runCatching { it.close() } }
    }

    private fun invalidateConnectionAsync() {
        client = null
        val sock = activeSocket.getAndSet(null) ?: return
        Thread({ runCatching { sock.close() } }, "mind-cql-cancel").apply {
            isDaemon = true
            start()
        }
    }

    private data class CqlStatement(val sql: String, val startOffset: Int)

    private fun splitCqlStatements(source: CharSequence): List<CqlStatement> {
        val statements = ArrayList<CqlStatement>()
        val len = source.length
        var i = 0
        var stmtStart = 0
        var inBatch = false
        val recentWords = ArrayDeque<String>(4)

        fun recordWord(word: String) {
            val upper = word.uppercase()
            if (recentWords.size == 4) recentWords.removeFirst()
            recentWords.addLast(upper)
            if (upper == "BATCH") {
                val prev = recentWords.elementAtOrNull(recentWords.size - 2)
                val prev2 = recentWords.elementAtOrNull(recentWords.size - 3)
                when {
                    prev == "BEGIN" || (prev2 == "BEGIN" && (prev == "UNLOGGED" || prev == "COUNTER")) -> inBatch = true
                    prev == "APPLY" -> inBatch = false
                }
            }
        }

        fun emitStatement(endIdx: Int) {
            val raw = source.subSequence(stmtStart, endIdx).toString().trim()
            if (raw.isNotEmpty()) {
                val leadingTrim = source.subSequence(stmtStart, endIdx).indexOfFirst { !it.isWhitespace() }
                val startOffset = if (leadingTrim >= 0) stmtStart + leadingTrim else stmtStart
                statements.add(CqlStatement(raw, startOffset))
            }
            stmtStart = endIdx + 1
            recentWords.clear()
        }

        while (i < len) {
            val c = source[i]
            when {
                c.isWhitespace() -> i++
                (c == '-' && i + 1 < len && source[i + 1] == '-') ||
                    (c == '/' && i + 1 < len && source[i + 1] == '/') -> {
                    while (i < len && source[i] != '\n') i++
                }
                c == '/' && i + 1 < len && source[i + 1] == '*' -> {
                    i += 2
                    while (i + 1 < len && !(source[i] == '*' && source[i + 1] == '/')) i++
                    i = (i + 2).coerceAtMost(len)
                }
                c == '\'' || c == '"' -> {
                    val q = c
                    i++
                    while (i < len) {
                        if (source[i] == q) {
                            i++
                            if (i < len && source[i] == q) i++ else break
                        } else {
                            i++
                        }
                    }
                }
                c == '$' && i + 1 < len && source[i + 1] == '$' -> {
                    i += 2
                    while (i + 1 < len && !(source[i] == '$' && source[i + 1] == '$')) i++
                    i = (i + 2).coerceAtMost(len)
                }
                c == ';' && !inBatch -> {
                    emitStatement(i)
                    i++
                }
                c.isLetterOrDigit() || c == '_' -> {
                    val wStart = i
                    while (i < len && (source[i].isLetterOrDigit() || source[i] == '_')) i++
                    recordWord(source.subSequence(wStart, i).toString())
                }
                else -> i++
            }
        }
        if (stmtStart < len) {
            emitStatement(len)
        }
        return statements
    }

    private fun quoteIdent(name: String): String = "\"${name.replace("\"", "\"\"")}\""

    private fun escapeLiteral(value: String): String = value.replace("'", "''")

    private fun elapsedMs(startNanos: Long): Long =
        ((System.nanoTime() - startNanos) / 1_000_000L).coerceAtLeast(0L)

    companion object {
        private val SYSTEM_KEYSPACES = setOf(
            "system",
            "system_auth",
            "system_distributed",
            "system_schema",
            "system_traces",
            "system_views",
            "system_virtual_schema",
        )
    }
}
