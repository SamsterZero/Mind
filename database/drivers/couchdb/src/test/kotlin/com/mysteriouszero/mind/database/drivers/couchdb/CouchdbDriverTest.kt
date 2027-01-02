package com.mysteriouszero.mind.database.drivers.couchdb

import com.mysteriouszero.mind.database.api.CellValue
import com.mysteriouszero.mind.database.api.ConnectionConfig
import com.mysteriouszero.mind.database.api.DataValue
import com.mysteriouszero.mind.database.api.DatabaseObject
import com.mysteriouszero.mind.database.api.DatabaseObjectKind
import com.mysteriouszero.mind.database.api.QueryResult
import com.mysteriouszero.mind.database.api.RecordKey
import com.mysteriouszero.mind.database.api.TlsMode
import com.mysteriouszero.mind.database.common.JsonCodec
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class CouchdbDriverTest {

    private lateinit var server: HttpServer
    private var port: Int = 0
    private val docs = linkedMapOf(
        "doc1" to linkedMapOf<String, Any?>("_id" to "doc1", "_rev" to "1-abc", "name" to "Alice"),
    )

    @Before
    fun setUp() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        port = server.address.port

        server.createContext("/") { ex ->
            val path = ex.requestURI.path
            val method = ex.requestMethod
            val body = ex.requestBody.bufferedReader(Charsets.UTF_8).readText()
            when {
                path == "/" && method == "GET" -> respond(ex, 200, """{"couchdb":"Welcome","version":"3.3.3"}""")
                path == "/_all_dbs" && method == "GET" -> respond(ex, 200, """["_users","notes"]""")
                path == "/notes" && method == "GET" -> respond(ex, 200, """{"db_name":"notes","doc_count":${docs.size}}""")
                path == "/notes/_all_docs" && method == "GET" -> {
                    val rows = docs.values.map { d ->
                        mapOf("id" to d["_id"], "key" to d["_id"], "value" to mapOf("rev" to d["_rev"]), "doc" to d)
                    }
                    respond(ex, 200, JsonCodec.stringify(mapOf("total_rows" to rows.size, "rows" to rows)))
                }
                path == "/notes/_find" && method == "POST" -> {
                    respond(ex, 200, JsonCodec.stringify(mapOf("docs" to docs.values.toList())))
                }
                path.startsWith("/notes/") -> {
                    val id = path.removePrefix("/notes/")
                    when (method) {
                        "GET" -> {
                            val doc = docs[id]
                            if (doc != null) respond(ex, 200, JsonCodec.stringify(doc))
                            else respond(ex, 404, """{"error":"not_found","reason":"missing"}""")
                        }
                        "PUT" -> {
                            val map = (JsonCodec.parse(body) as Map<*, *>).entries.associate { it.key.toString() to it.value }.toMutableMap()
                            map["_id"] = id
                            map["_rev"] = "2-def"
                            docs[id] = LinkedHashMap(map)
                            respond(ex, 201, """{"ok":true,"id":"$id","rev":"2-def"}""")
                        }
                        "DELETE" -> {
                            docs.remove(id)
                            respond(ex, 200, """{"ok":true,"id":"$id","rev":"3-ghi"}""")
                        }
                        else -> respond(ex, 405, """{"error":"method_not_allowed"}""")
                    }
                }
                else -> respond(ex, 404, """{"error":"not_found"}""")
            }
        }
        server.start()
    }

    @After
    fun tearDown() {
        server.stop(0)
    }

    private fun respond(ex: com.sun.net.httpserver.HttpExchange, code: Int, json: String) {
        val bytes = json.toByteArray(Charsets.UTF_8)
        ex.responseHeaders.add("Content-Type", "application/json")
        ex.sendResponseHeaders(code, bytes.size.toLong())
        ex.responseBody.use { it.write(bytes) }
    }

    private fun config(db: String = "notes") = ConnectionConfig.Remote(
        engineId = "couchdb",
        host = "127.0.0.1",
        port = port,
        database = db,
        username = "",
        password = "",
        tlsMode = TlsMode.DISABLE,
    )

    @Test
    fun `testConnection open list browse crud and Mango find`() = runBlocking {
        val exec = CouchdbDriver.createExecutor() as CouchdbExecutor
        val testMsg = exec.testConnection(config()).getOrThrow()
        assertTrue(testMsg.contains("3.3.3"))

        val info = exec.open(config("")).apply { assertEquals("couchdb", engineId) }
        assertTrue(info.isRemote)
        assertEquals(listOf("notes"), exec.listObjects().map { it.name })

        exec.open(config("notes"))
        val dbObj = DatabaseObject("notes", DatabaseObjectKind.COLLECTION)
        val page = exec.browseObject(dbObj, 0, 20)
        assertEquals(1, page.rows.size)
        assertEquals(CellValue.Text("doc1"), page.rows[0].values[0])

        assertTrue(
            exec.insertRecord(
                dbObj,
                mapOf("document" to DataValue.Text("""{"_id":"doc2","name":"Bob"}""")),
            ).isSuccess,
        )
        assertTrue(
            exec.updateRecord(
                dbObj,
                RecordKey.DocumentId("doc2"),
                mapOf("document" to DataValue.Text("""{"name":"Bobby"}""")),
            ).isSuccess,
        )
        assertTrue(exec.deleteRecord(dbObj, RecordKey.DocumentId("doc2")).isSuccess)

        val findSummary = exec.executeCommand("""{"selector":{"name":"Alice"}}""")
        val rows = findSummary.primaryResult as QueryResult.Rows
        assertEquals(1, rows.rows.size)
        exec.close()
    }
}
