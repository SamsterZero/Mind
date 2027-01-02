package com.mysteriouszero.mind.database.runtime

import com.mysteriouszero.mind.database.api.CellValue
import com.mysteriouszero.mind.database.api.ConnectionConfig
import com.mysteriouszero.mind.database.api.DatabaseCapabilities
import com.mysteriouszero.mind.database.api.DatabaseCategory
import com.mysteriouszero.mind.database.api.DatabaseEngine
import com.mysteriouszero.mind.database.api.DatabaseObject
import com.mysteriouszero.mind.database.api.DatabaseObjectKind
import com.mysteriouszero.mind.database.api.QueryResult
import com.mysteriouszero.mind.database.api.TlsMode
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class CqlWideColumnExecutorTest {

    private lateinit var serverSocket: ServerSocket
    private val running = AtomicBoolean(true)

    @Before
    fun setUp() {
        serverSocket = ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"))
        thread(isDaemon = true) {
            while (running.get()) {
                val client = runCatching { serverSocket.accept() }.getOrNull() ?: break
                thread(isDaemon = true) {
                    client.use { sock ->
                        val inp = DataInputStream(BufferedInputStream(sock.getInputStream()))
                        val out = DataOutputStream(BufferedOutputStream(sock.getOutputStream()))
                        while (running.get()) {
                            val ver = runCatching { inp.readUnsignedByte() }.getOrNull() ?: break
                            inp.readUnsignedByte() // flags
                            val stream = inp.readShort().toInt()
                            val opcode = inp.readUnsignedByte()
                            val len = inp.readInt()
                            val body = ByteArray(len)
                            inp.readFully(body)
                            require(ver == CqlClient.VERSION_REQUEST)
                            val (respOp, respBody) = handleFrame(opcode, body)
                            out.writeByte(0x84)
                            out.writeByte(0)
                            out.writeShort(stream)
                            out.writeByte(respOp)
                            out.writeInt(respBody.size)
                            out.write(respBody)
                            out.flush()
                        }
                    }
                }
            }
        }
    }

    @After
    fun tearDown() {
        running.set(false)
        runCatching { serverSocket.close() }
    }

    private fun handleFrame(opcode: Int, body: ByteArray): Pair<Int, ByteArray> = when (opcode) {
        CqlClient.OP_STARTUP -> CqlClient.OP_AUTHENTICATE to encodeString("org.apache.cassandra.auth.PasswordAuthenticator")
        CqlClient.OP_AUTH_RESPONSE -> CqlClient.OP_AUTH_SUCCESS to ByteArray(0)
        CqlClient.OP_QUERY -> {
            val dis = DataInputStream(body.inputStream())
            val sqlLen = dis.readInt()
            val sqlBytes = ByteArray(sqlLen)
            dis.readFully(sqlBytes)
            val cql = sqlBytes.toString(Charsets.UTF_8).trim()
            when {
                cql.startsWith("USE ", ignoreCase = true) ->
                    CqlClient.OP_RESULT to encodeSetKeyspace("app_ks")
                cql.contains("system.local", ignoreCase = true) ->
                    CqlClient.OP_RESULT to encodeRows(
                        listOf("release_version" to CqlClient.TYPE_VARCHAR),
                        listOf(listOf("5.0.0".toByteArray(Charsets.UTF_8))),
                    )
                cql.contains("system_schema.tables", ignoreCase = true) ->
                    CqlClient.OP_RESULT to encodeRows(
                        listOf("keyspace_name" to CqlClient.TYPE_VARCHAR, "table_name" to CqlClient.TYPE_VARCHAR),
                        listOf(listOf("app_ks".toByteArray(Charsets.UTF_8), "events".toByteArray(Charsets.UTF_8))),
                    )
                cql.contains("system_schema.columns", ignoreCase = true) ->
                    CqlClient.OP_RESULT to encodeRows(
                        listOf(
                            "column_name" to CqlClient.TYPE_VARCHAR,
                            "type" to CqlClient.TYPE_VARCHAR,
                            "kind" to CqlClient.TYPE_VARCHAR,
                        ),
                        listOf(
                            listOf("id".toByteArray(), "int".toByteArray(), "partition_key".toByteArray()),
                            listOf("msg".toByteArray(), "text".toByteArray(), "regular".toByteArray()),
                        ),
                    )
                cql.startsWith("SELECT * FROM", ignoreCase = true) ->
                    CqlClient.OP_RESULT to encodeRows(
                        listOf("id" to CqlClient.TYPE_INT, "msg" to CqlClient.TYPE_VARCHAR),
                        listOf(listOf(ByteBuffer.allocate(4).putInt(42).array(), "hello".toByteArray())),
                    )
                cql.startsWith("SELECT BAD", ignoreCase = true) ->
                    CqlClient.OP_ERROR to encodeError(0x2000, "Syntax error")
                else -> CqlClient.OP_RESULT to encodeVoid()
            }
        }
        else -> CqlClient.OP_ERROR to encodeError(0x000A, "Unsupported opcode")
    }

    private fun encodeString(s: String): ByteArray {
        val baos = ByteArrayOutputStream()
        DataOutputStream(baos).apply {
            val b = s.toByteArray(Charsets.UTF_8)
            writeShort(b.size)
            write(b)
        }
        return baos.toByteArray()
    }

    private fun encodeVoid(): ByteArray = ByteBuffer.allocate(4).putInt(CqlClient.RESULT_VOID).array()

    private fun encodeSetKeyspace(ks: String): ByteArray {
        val baos = ByteArrayOutputStream()
        DataOutputStream(baos).apply {
            writeInt(CqlClient.RESULT_SET_KEYSPACE)
            val b = ks.toByteArray(Charsets.UTF_8)
            writeShort(b.size)
            write(b)
        }
        return baos.toByteArray()
    }

    private fun encodeError(code: Int, msg: String): ByteArray {
        val baos = ByteArrayOutputStream()
        DataOutputStream(baos).apply {
            writeInt(code)
            val b = msg.toByteArray(Charsets.UTF_8)
            writeShort(b.size)
            write(b)
        }
        return baos.toByteArray()
    }

    private fun encodeRows(cols: List<Pair<String, Int>>, rows: List<List<ByteArray?>>): ByteArray {
        val baos = ByteArrayOutputStream()
        DataOutputStream(baos).apply {
            writeInt(CqlClient.RESULT_ROWS)
            writeInt(CqlClient.FLAG_GLOBAL_TABLES_SPEC)
            writeInt(cols.size)
            // global table spec: ks, table
            writeShort(0)
            writeShort(0)
            for ((name, typeId) in cols) {
                val nb = name.toByteArray(Charsets.UTF_8)
                writeShort(nb.size)
                write(nb)
                writeShort(typeId)
            }
            writeInt(rows.size)
            for (row in rows) {
                for (cell in row) {
                    if (cell == null) {
                        writeInt(-1)
                    } else {
                        writeInt(cell.size)
                        write(cell)
                    }
                }
            }
        }
        return baos.toByteArray()
    }

    private fun executor() = CqlWideColumnExecutor(
        engine = DatabaseEngine(
            id = "cassandra",
            displayName = "Cassandra",
            category = DatabaseCategory.WIDE_COLUMN,
            defaultQueryLanguage = "cql",
            defaultPort = 9042,
            supportsRemoteConnections = true,
            requiresDatabaseName = false,
            requiresUsername = false,
        ),
        capabilities = DatabaseCapabilities(
            queryLanguages = setOf("cql"),
            supportsTransactions = false,
            supportsParameters = false,
            supportsCancellation = true,
            supportsSchemaInspection = true,
            supportsDataBrowsing = true,
        ),
    )

    private fun config() = ConnectionConfig.Remote(
        engineId = "cassandra",
        host = "127.0.0.1",
        port = serverSocket.localPort,
        database = "app_ks",
        username = "cassandra",
        password = "secret",
        tlsMode = TlsMode.DISABLE,
    )

    @Test
    fun `testConnection open listObjects describeObject browseObject and executeCommand`() = runBlocking {
        val exec = executor()
        val msg = exec.testConnection(config()).getOrThrow()
        assertTrue(msg.contains("5.0.0"))

        val info = exec.open(config())
        assertEquals("cassandra", info.engineId)

        val tables = exec.listObjects()
        assertEquals(listOf("events"), tables.map { it.name })
        assertEquals("app_ks", tables[0].schema)

        val details = exec.describeObject(DatabaseObject("events", DatabaseObjectKind.TABLE, "app_ks"))!!
        assertEquals(2, details.fields.size)
        assertTrue(details.fields[0].isPrimaryKey)

        val page = exec.browseObject(DatabaseObject("events", DatabaseObjectKind.TABLE, "app_ks"), 0, 10)
        assertEquals(CellValue.Integer(42), page.rows[0].values[0])
        assertEquals(CellValue.Text("hello"), page.rows[0].values[1])

        val errSummary = exec.executeCommand("SELECT BAD;")
        assertTrue(errSummary.hasError)
        exec.close()
    }

    @Test
    fun `CQL splitter preserves slash-slash comments and BEGIN BATCH blocks`() = runBlocking {
        val exec = executor()
        exec.open(config())
        val script = """
            // leading comment; with semicolon
            BEGIN BATCH INSERT INTO app_ks.events (id) VALUES (1); APPLY BATCH;
        """.trimIndent()
        val summary = exec.executeCommand(script)
        assertEquals(1, summary.results.size)
        exec.close()
    }
}
