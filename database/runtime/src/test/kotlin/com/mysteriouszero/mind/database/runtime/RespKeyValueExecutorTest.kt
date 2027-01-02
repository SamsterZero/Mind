package com.mysteriouszero.mind.database.runtime

import com.mysteriouszero.mind.database.api.CellValue
import com.mysteriouszero.mind.database.api.ConnectionConfig
import com.mysteriouszero.mind.database.api.DataValue
import com.mysteriouszero.mind.database.api.DatabaseCapabilities
import com.mysteriouszero.mind.database.api.DatabaseCategory
import com.mysteriouszero.mind.database.api.DatabaseEngine
import com.mysteriouszero.mind.database.api.DatabaseObject
import com.mysteriouszero.mind.database.api.DatabaseObjectKind
import com.mysteriouszero.mind.database.api.QueryResult
import com.mysteriouszero.mind.database.api.RecordKey
import com.mysteriouszero.mind.database.api.TlsMode
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class RespKeyValueExecutorTest {

    private lateinit var serverSocket: ServerSocket
    private val running = AtomicBoolean(true)
    private val kv = ConcurrentHashMap<String, String>().apply {
        put("greeting", "hello world")
    }
    private val ttls = ConcurrentHashMap<String, Long>().apply {
        put("greeting", 120L)
    }

    @Before
    fun setUp() {
        serverSocket = ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"))
        thread(isDaemon = true) {
            while (running.get()) {
                val client = runCatching { serverSocket.accept() }.getOrNull() ?: break
                thread(isDaemon = true) {
                    client.use { sock ->
                        val inp = BufferedInputStream(sock.getInputStream())
                        val out = BufferedOutputStream(sock.getOutputStream())
                        while (running.get()) {
                            val cmd = runCatching { readRespCommand(inp) }.getOrNull() ?: break
                            val reply = handleCommand(cmd)
                            out.write(reply.toByteArray(Charsets.UTF_8))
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

    private fun readRespCommand(inp: BufferedInputStream): List<String>? {
        val star = inp.read()
        if (star == -1) return null
        require(star.toChar() == '*')
        val count = readLine(inp).toInt()
        return List(count) {
            val dollar = inp.read().toChar()
            require(dollar == '$')
            val len = readLine(inp).toInt()
            val buf = ByteArray(len)
            var off = 0
            while (off < len) off += inp.read(buf, off, len - off)
            inp.read() // \r
            inp.read() // \n
            buf.toString(Charsets.UTF_8)
        }
    }

    private fun readLine(inp: BufferedInputStream): String {
        val sb = StringBuilder()
        while (true) {
            val b = inp.read()
            if (b == '\r'.code) {
                inp.read()
                break
            }
            sb.append(b.toChar())
        }
        return sb.toString()
    }

    private fun handleCommand(cmd: List<String>): String {
        val op = cmd[0].uppercase()
        return when (op) {
            "AUTH", "SELECT" -> "+OK\r\n"
            "PING" -> "+PONG\r\n"
            "INFO" -> bulk("redis_version:7.2.0\r\n")
            "SCAN" -> "*2\r\n${bulk("0")}*${kv.size}\r\n" + kv.keys.sorted().joinToString("") { bulk(it) }
            "TYPE" -> "+string\r\n"
            "TTL" -> ":${ttls[cmd[1]] ?: -1L}\r\n"
            "GET" -> kv[cmd[1]]?.let(::bulk) ?: "$-1\r\n"
            "SET" -> {
                kv[cmd[1]] = cmd[2]
                "+OK\r\n"
            }
            "EXPIRE" -> {
                ttls[cmd[1]] = cmd[2].toLong()
                ":1\r\n"
            }
            "DEL" -> {
                val removed = if (kv.remove(cmd[1]) != null) 1 else 0
                ":$removed\r\n"
            }
            "BADCMD" -> "-ERR unknown command 'BADCMD'\r\n"
            else -> "+OK\r\n"
        }
    }

    private fun bulk(s: String): String = "\$${s.toByteArray(Charsets.UTF_8).size}\r\n$s\r\n"

    private fun executor(): RespKeyValueExecutor = RespKeyValueExecutor(
        engine = DatabaseEngine(
            id = "redis",
            displayName = "Redis",
            category = DatabaseCategory.KEY_VALUE,
            defaultQueryLanguage = "command",
            defaultPort = 6379,
            supportsRemoteConnections = true,
            requiresDatabaseName = false,
            requiresUsername = false,
        ),
        capabilities = DatabaseCapabilities(
            queryLanguages = setOf("command"),
            supportsTransactions = false,
            supportsParameters = false,
            supportsCancellation = true,
            supportsSchemaInspection = true,
            supportsDataBrowsing = true,
            supportsDataMutation = true,
        ),
    )

    private fun config() = ConnectionConfig.Remote(
        engineId = "redis",
        host = "127.0.0.1",
        port = serverSocket.localPort,
        database = "1",
        username = "",
        password = "secret",
        tlsMode = TlsMode.DISABLE,
    )

    @Test
    fun `testConnection open scan browse crud and command execution`() = runBlocking {
        val exec = executor()
        val msg = exec.testConnection(config()).getOrThrow()
        assertTrue(msg.contains("7.2.0"))

        val info = exec.open(config())
        assertEquals("redis", info.engineId)

        val keys = exec.listObjects()
        assertEquals(listOf("greeting"), keys.map { it.name })

        val obj = DatabaseObject("greeting", DatabaseObjectKind.OTHER)
        val details = exec.describeObject(obj)!!
        assertTrue(details.fields.any { it.name == "ttl_seconds" && it.type.contains("120") })

        val page = exec.browseObject(obj, 0, 20)
        assertEquals(CellValue.Text("hello world"), page.rows[0].values[2])

        assertTrue(exec.insertRecord(DatabaseObject("k2", DatabaseObjectKind.OTHER), mapOf("key" to DataValue.Text("k2"), "value" to DataValue.Text("v2"), "ttl_seconds" to DataValue.Integer(60))).isSuccess)
        assertTrue(exec.updateRecord(DatabaseObject("k2", DatabaseObjectKind.OTHER), RecordKey.DocumentId("k2"), mapOf("value" to DataValue.Text("v3"))).isSuccess)
        assertEquals("v3", kv["k2"])
        assertTrue(exec.deleteRecord(DatabaseObject("k2", DatabaseObjectKind.OTHER), RecordKey.DocumentId("k2")).isSuccess)

        val cmdRes = exec.executeCommand("SET quoted \"hello \\\"world\\\"\"\nGET quoted")
        assertEquals(2, cmdRes.results.size)
        val getRows = cmdRes.results[1] as QueryResult.Rows
        assertEquals(CellValue.Text("hello \"world\""), getRows.rows[0][0])

        val errRes = exec.executeCommand("BADCMD")
        assertTrue(errRes.hasError)

        val badQuoteRes = exec.executeCommand("SET k \"unterminated")
        assertTrue(badQuoteRes.hasError)
        exec.close()
    }

    @Test
    fun `RespClient consumes nested aggregate error without desynchronizing and preserves binary bytes`() {
        val server = java.net.ServerSocket(0)
        val serverThread = Thread {
            server.accept().use { sock ->
                val out = sock.getOutputStream()
                val inp = sock.getInputStream()
                val buf = ByteArray(1024)
                inp.read(buf)
                out.write("*2\r\n-ERR inner failure\r\n:7\r\n".toByteArray(Charsets.UTF_8))
                out.flush()
                inp.read(buf)
                out.write("+OK\r\n".toByteArray(Charsets.UTF_8))
                out.flush()
                inp.read(buf)
                out.write(byteArrayOf('$'.code.toByte(), '2'.code.toByte(), '\r'.code.toByte(), '\n'.code.toByte(), 0xFF.toByte(), 0xFE.toByte(), '\r'.code.toByte(), '\n'.code.toByte()))
                out.flush()
            }
        }
        serverThread.start()
        try {
            java.net.Socket("127.0.0.1", server.localPort).use { sock ->
                val client = RespClient(sock)
                val nested = client.execute("MULTI_ERR") as RespValue.ArrayValue
                assertEquals(RespValue.Error("ERR inner failure"), nested.items!![0])
                assertEquals(RespValue.Integer(7L), nested.items!![1])
                assertEquals(RespValue.SimpleString("OK"), client.execute("PING"))
                val bin = client.execute("GET", "bin") as RespValue.BulkString
                assertTrue(bin.bytes!!.contentEquals(byteArrayOf(0xFF.toByte(), 0xFE.toByte())))
                assertTrue(!RespClient.isValidUtf8(bin.bytes!!))
                Unit
            }
        } finally {
            server.close()
            serverThread.join(2000)
        }
    }
}
