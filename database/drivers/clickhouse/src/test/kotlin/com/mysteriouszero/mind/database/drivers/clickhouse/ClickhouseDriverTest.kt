package com.mysteriouszero.mind.database.drivers.clickhouse

import com.mysteriouszero.mind.database.api.CellValue
import com.mysteriouszero.mind.database.api.ConnectionConfig
import com.mysteriouszero.mind.database.api.DatabaseObject
import com.mysteriouszero.mind.database.api.DatabaseObjectKind
import com.mysteriouszero.mind.database.api.QueryResult
import com.mysteriouszero.mind.database.api.TlsMode
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ClickhouseDriverTest {

    private lateinit var server: HttpServer
    private var port: Int = 0

    @Before
    fun setUp() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        port = server.address.port

        server.createContext("/") { ex ->
            val sql = ex.requestBody.bufferedReader(Charsets.UTF_8).readText().trim()
            val body: String
            var code = 200
            when {
                sql.startsWith("SELECT version()", ignoreCase = true) -> {
                    body = """{"meta":[{"name":"version()","type":"String"}],"data":[["24.8.1.1"]]}"""
                }
                sql.contains("FROM system.tables", ignoreCase = true) -> {
                    body = """{"meta":[{"name":"database","type":"String"},{"name":"name","type":"String"},{"name":"engine","type":"String"}],"data":[["analytics","events","MergeTree"],["analytics","mv_daily","MaterializedView"]]}"""
                }
                sql.contains("FROM system.columns", ignoreCase = true) -> {
                    body = """{"meta":[{"name":"name","type":"String"},{"name":"type","type":"String"},{"name":"default_kind","type":"String"},{"name":"is_in_primary_key","type":"UInt8"}],"data":[["id","UInt64","",1],["payload","Nullable(String)","",0]]}"""
                }
                sql.startsWith("SELECT * FROM", ignoreCase = true) -> {
                    body = """{"meta":[{"name":"id","type":"UInt64"},{"name":"payload","type":"Nullable(String)"}],"data":[[1,"ok"],[2,null]]}"""
                }
                sql.startsWith("SELECT bad", ignoreCase = true) -> {
                    code = 400
                    body = "Code: 47. DB::Exception: Unknown expression identifier 'bad'."
                }
                else -> {
                    body = ""
                }
            }
            val bytes = body.toByteArray(Charsets.UTF_8)
            ex.sendResponseHeaders(code, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        server.start()
    }

    @After
    fun tearDown() {
        server.stop(0)
    }

    private fun config() = ConnectionConfig.Remote(
        engineId = "clickhouse",
        host = "127.0.0.1",
        port = port,
        database = "analytics",
        username = "default",
        password = "",
        tlsMode = TlsMode.DISABLE,
    )

    @Test
    fun `testConnection open executeScript listObjects describeObject and browseObject`() = runBlocking {
        val exec = ClickhouseDriver.createExecutor() as ClickhouseExecutor
        val msg = exec.testConnection(config()).getOrThrow()
        assertTrue(msg.contains("24.8.1.1"))

        val info = exec.open(config())
        assertEquals("clickhouse", info.engineId)

        val objects = exec.listObjects()
        assertEquals(2, objects.size)
        assertEquals(DatabaseObjectKind.TABLE, objects[0].kind)
        assertEquals(DatabaseObjectKind.MATERIALIZED_VIEW, objects[1].kind)

        val details = exec.describeObject(DatabaseObject("events", DatabaseObjectKind.TABLE, "analytics"))!!
        assertEquals(2, details.fields.size)
        assertTrue(details.fields[0].isPrimaryKey)
        assertTrue(details.fields[1].nullable)

        val page = exec.browseObject(DatabaseObject("events", DatabaseObjectKind.TABLE, "analytics"), 0, 10)
        assertEquals(2, page.rows.size)
        assertEquals(CellValue.Integer(1), page.rows[0].values[0])
        assertEquals(CellValue.Null, page.rows[1].values[1])

        val errSummary = exec.executeScript("SELECT bad;")
        assertTrue(errSummary.hasError)
        exec.close()
    }
}
