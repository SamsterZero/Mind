package com.mysteriouszero.mind.database.drivers.mongodb

import com.mysteriouszero.mind.database.api.CellValue
import com.mysteriouszero.mind.database.api.ConnectionConfig
import com.mysteriouszero.mind.database.api.DataValue
import com.mysteriouszero.mind.database.api.DatabaseObject
import com.mysteriouszero.mind.database.api.DatabaseObjectKind
import com.mysteriouszero.mind.database.api.QueryResult
import com.mysteriouszero.mind.database.api.RecordKey
import com.mysteriouszero.mind.database.api.TlsMode
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class MongoDriverTest {

    private lateinit var serverSocket: ServerSocket
    private val running = AtomicBoolean(true)
    private val docs = mutableListOf<LinkedHashMap<String, Any?>>(
        linkedMapOf("_id" to "u1", "name" to "Alice", "age" to 30),
    )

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
                            val headerBytes = ByteArray(16)
                            if (runCatching { inp.readFully(headerBytes) }.isFailure) break
                            val hdr = ByteBuffer.wrap(headerBytes).order(ByteOrder.LITTLE_ENDIAN)
                            val msgLen = hdr.int
                            val reqId = hdr.int
                            hdr.int // responseTo
                            val opCode = hdr.int
                            require(opCode == MongoClient.OP_MSG)
                            val payload = ByteArray(msgLen - 16)
                            inp.readFully(payload)
                            val bb = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN)
                            bb.int // flags
                            bb.get() // kind 0
                            val cmd = BsonCodec.readDocument(bb)
                            val respDoc = handleCommand(cmd)
                            val respBytes = BsonCodec.encodeDocument(respDoc)
                            val outLen = 16 + 4 + 1 + respBytes.size
                            val packet = ByteBuffer.allocate(outLen).order(ByteOrder.LITTLE_ENDIAN).apply {
                                putInt(outLen)
                                putInt(reqId + 100)
                                putInt(reqId)
                                putInt(MongoClient.OP_MSG)
                                putInt(0)
                                put(0x00)
                                put(respBytes)
                            }.array()
                            out.write(packet)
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

    private fun handleCommand(cmd: Map<String, Any?>): Map<String, Any?> = when {
        cmd.containsKey("hello") || cmd.containsKey("ping") -> linkedMapOf("ok" to 1.0)
        cmd.containsKey("buildInfo") -> linkedMapOf("version" to "7.0.14", "ok" to 1.0)
        cmd.containsKey("listCollections") -> linkedMapOf(
            "cursor" to linkedMapOf(
                "firstBatch" to listOf(linkedMapOf("name" to "users", "type" to "collection")),
            ),
            "ok" to 1.0,
        )
        cmd.containsKey("find") -> linkedMapOf(
            "cursor" to linkedMapOf("firstBatch" to docs.toList()),
            "ok" to 1.0,
        )
        cmd.containsKey("insert") -> {
            val inserted = (cmd["documents"] as List<*>).filterIsInstance<Map<*, *>>()
            inserted.forEach { d ->
                val map = LinkedHashMap<String, Any?>()
                d.forEach { (k, v) -> map[k.toString()] = v }
                docs.add(map)
            }
            linkedMapOf("n" to inserted.size, "ok" to 1.0)
        }
        cmd.containsKey("update") -> linkedMapOf("n" to 1, "ok" to 1.0)
        cmd.containsKey("delete") -> {
            docs.removeIf { it["_id"] == "u2" }
            linkedMapOf("n" to 1, "ok" to 1.0)
        }
        cmd.containsKey("bad") -> linkedMapOf("ok" to 0.0, "errmsg" to "no such command: bad")
        else -> linkedMapOf("ok" to 1.0)
    }

    private fun config() = ConnectionConfig.Remote(
        engineId = "mongodb",
        host = "127.0.0.1",
        port = serverSocket.localPort,
        database = "appdb",
        username = "",
        password = "",
        tlsMode = TlsMode.DISABLE,
    )

    @Test
    fun `bson roundTrip preserves nested documents arrays and primitives`() {
        val orig = linkedMapOf<String, Any?>(
            "name" to "Alice",
            "count" to 42,
            "big" to 9999999999L,
            "score" to 3.5,
            "active" to true,
            "tags" to listOf("a", "b"),
            "meta" to linkedMapOf("k" to "v"),
            "empty" to null,
        )
        val decoded = BsonCodec.decodeDocument(BsonCodec.encodeDocument(orig))
        assertEquals("Alice", decoded["name"])
        assertEquals(42, decoded["count"])
        assertEquals(9999999999L, decoded["big"])
        assertEquals(true, decoded["active"])
        assertEquals(listOf("a", "b"), decoded["tags"])
        assertEquals(linkedMapOf<String, Any?>("k" to "v"), decoded["meta"])
    }

    @Test
    fun `testConnection open listCollections browse crud and executeCommand`() = runBlocking {
        val exec = MongoDriver.createExecutor() as MongoExecutor
        val msg = exec.testConnection(config()).getOrThrow()
        assertTrue(msg.contains("7.0.14"))

        val info = exec.open(config())
        assertEquals("mongodb", info.engineId)

        val objects = exec.listObjects()
        assertEquals(listOf("users"), objects.map { it.name })

        val coll = DatabaseObject("users", DatabaseObjectKind.COLLECTION, "appdb")
        val page = exec.browseObject(coll, 0, 20)
        assertEquals(1, page.rows.size)
        assertEquals(CellValue.Text("u1"), page.rows[0].values[0])

        assertTrue(exec.insertRecord(coll, mapOf("document" to DataValue.Text("""{"_id":"u2","name":"Bob"}"""))).isSuccess)
        assertTrue(exec.updateRecord(coll, RecordKey.DocumentId("u2"), mapOf("document" to DataValue.Text("""{"name":"Bobby"}"""))).isSuccess)
        assertTrue(exec.deleteRecord(coll, RecordKey.DocumentId("u2")).isSuccess)

        val findSummary = exec.executeCommand("""{"find":"users","filter":{}}""")
        val rows = findSummary.primaryResult as QueryResult.Rows
        assertEquals(1, rows.rows.size)

        val errSummary = exec.executeCommand("""{"bad":1}""")
        assertTrue(errSummary.hasError)
        exec.close()
    }

    @Test
    fun `BsonCodec preserves regex ObjectId DateTime Timestamp and Decimal128 through Extended JSON`() {
        val orig = linkedMapOf<String, Any?>(
            "_id" to BsonObjectId("507f1f77bcf86cd799439011"),
            "rx" to BsonRegex("^abc", "i"),
            "dt" to BsonDateTime(1700000000000L),
            "ts" to BsonTimestamp((1700000000L shl 32) or 42L),
            "dec" to BsonDecimal128(0x1234L, 0x3040000000000000L),
        )
        val decoded = BsonCodec.decodeDocument(BsonCodec.encodeDocument(orig))
        assertEquals(BsonObjectId("507f1f77bcf86cd799439011"), decoded["_id"])
        assertEquals(BsonRegex("^abc", "i"), decoded["rx"])
        assertEquals(BsonDateTime(1700000000000L), decoded["dt"])
        assertEquals(BsonTimestamp((1700000000L shl 32) or 42L), decoded["ts"])
        assertEquals(BsonDecimal128(0x1234L, 0x3040000000000000L), decoded["dec"])

        val extJson = com.mysteriouszero.mind.database.common.JsonCodec.stringify(BsonCodec.toExtendedJsonValue(decoded))
        val parsedBack = BsonCodec.fromExtendedJsonValue(com.mysteriouszero.mind.database.common.JsonCodec.parse(extJson)) as Map<*, *>
        assertEquals(orig["_id"], parsedBack["_id"])
        assertEquals(orig["rx"], parsedBack["rx"])
        assertEquals(orig["dt"], parsedBack["dt"])
        assertEquals(orig["ts"], parsedBack["ts"])
        assertEquals(orig["dec"], parsedBack["dec"])
    }
}
