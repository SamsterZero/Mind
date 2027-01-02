package com.mysteriouszero.mind.feature.database.data

import com.mysteriouszero.mind.database.api.CellValue
import com.mysteriouszero.mind.database.api.ConnectionConfig
import com.mysteriouszero.mind.database.api.DataValue
import com.mysteriouszero.mind.database.api.DatabaseDriver
import com.mysteriouszero.mind.database.api.DatabaseObject
import com.mysteriouszero.mind.database.api.DatabaseObjectKind
import com.mysteriouszero.mind.database.api.QueryResult
import com.mysteriouszero.mind.database.api.RecordKey
import com.mysteriouszero.mind.database.api.TlsMode
import com.mysteriouszero.mind.database.common.JsonCodec
import com.mysteriouszero.mind.database.drivers.cassandra.CassandraDriver
import com.mysteriouszero.mind.database.drivers.clickhouse.ClickhouseDriver
import com.mysteriouszero.mind.database.drivers.clickhouse.ClickhouseExecutor
import com.mysteriouszero.mind.database.drivers.couchdb.CouchdbDriver
import com.mysteriouszero.mind.database.drivers.couchdb.CouchdbExecutor
import com.mysteriouszero.mind.database.drivers.mongodb.MongoDriver
import com.mysteriouszero.mind.database.drivers.mongodb.MongoExecutor
import com.mysteriouszero.mind.database.drivers.redis.RedisDriver
import com.mysteriouszero.mind.database.drivers.scylladb.ScyllaDbDriver
import com.mysteriouszero.mind.database.drivers.valkey.ValkeyDriver
import com.mysteriouszero.mind.database.runtime.CqlWideColumnExecutor
import com.mysteriouszero.mind.database.runtime.RespKeyValueExecutor
import java.time.Duration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.testcontainers.containers.GenericContainer
import org.testcontainers.containers.wait.strategy.Wait

/**
 * Testcontainers-managed live integration tests for all seven Phase 6 database drivers:
 * CouchDB, ClickHouse, Redis, Valkey, Cassandra, ScyllaDB, and MongoDB.
 *
 * Gated on `MIND_DB_INTEGRATION=true`.
 * With rootless Podman, export `DOCKER_HOST=unix:///run/user/$(id -u)/podman/podman.sock`
 * and `TESTCONTAINERS_RYUK_DISABLED=true`.
 */
class MultiModelIntegrationTest {

    private fun requireIntegrationEnabled() {
        assumeTrue(
            "Set MIND_DB_INTEGRATION=true to run Testcontainers integration tests.",
            System.getenv("MIND_DB_INTEGRATION") == "true",
        )
    }

    @Test
    fun couchdbLiveEndToEndAuthPaginationCrudAndMango() = runBlocking {
        requireIntegrationEnabled()
        GenericContainer("couchdb:3.3").apply {
            withExposedPorts(5984)
            withEnv("COUCHDB_USER", "mind")
            withEnv("COUCHDB_PASSWORD", "mindpass")
            waitingFor(Wait.forHttp("/").forStatusCode(200).withStartupTimeout(Duration.ofMinutes(2)))
        }.use { container ->
            container.start()
            val exec = CouchdbDriver.createExecutor() as CouchdbExecutor
            val baseCfg = ConnectionConfig.Remote(
                engineId = "couchdb",
                host = container.host,
                port = container.getMappedPort(5984),
                database = "",
                username = "mind",
                password = "mindpass",
                tlsMode = TlsMode.PREFER,
            )
            try {
                assertTrue("Expected CouchDB auth failure", exec.testConnection(baseCfg.copy(password = "wrong_pw")).isFailure)
                val ok = exec.testConnection(baseCfg)
                assertTrue("CouchDB testConnection failed: ${ok.exceptionOrNull()}", ok.isSuccess)

                exec.open(baseCfg)
                val createRes = exec.executeCommand("PUT /mind_int_couch")
                assertFalse("Create DB failed: ${createRes.primaryResult}", createRes.hasError)

                exec.open(baseCfg.copy(database = "mind_int_couch"))
                assertTrue(exec.listObjects().any { it.name == "mind_int_couch" })

                val dbObj = DatabaseObject("mind_int_couch", DatabaseObjectKind.COLLECTION)
                for (i in 1..25) {
                    val ins = exec.insertRecord(
                        dbObj,
                        mapOf("document" to DataValue.Text("""{"_id":"doc_$i","seq":$i,"kind":"note"}""")),
                    )
                    assertTrue("Insert doc_$i failed: ${ins.exceptionOrNull()}", ins.isSuccess)
                }

                val page0 = exec.browseObject(dbObj, page = 0, pageSize = 10)
                assertEquals(10, page0.rows.size)
                assertTrue(page0.hasMore)
                val page2 = exec.browseObject(dbObj, page = 2, pageSize = 10)
                assertEquals(5, page2.rows.size)
                assertFalse(page2.hasMore)

                assertTrue(
                    exec.updateRecord(
                        dbObj,
                        RecordKey.DocumentId("doc_1"),
                        mapOf("document" to DataValue.Text("""{"seq":999,"kind":"updated"}""")),
                    ).isSuccess,
                )
                assertTrue(exec.deleteRecord(dbObj, RecordKey.DocumentId("doc_2")).isSuccess)

                val mango = exec.executeCommand("""{"selector":{"kind":"updated"}}""")
                val rows = mango.primaryResult as QueryResult.Rows
                assertEquals(1, rows.rows.size)

                assertTrue(exec.executeCommand("GET /nonexistent_db_xyz").hasError)
            } finally {
                exec.close()
            }
        }
    }

    @Test
    fun clickhouseLiveEndToEndAuthPaginationLargeResultsAndCancellation() = runBlocking {
        requireIntegrationEnabled()
        GenericContainer("clickhouse/clickhouse-server:24.8").apply {
            withExposedPorts(8123)
            withEnv("CLICKHOUSE_DB", "mindtest")
            withEnv("CLICKHOUSE_USER", "mind")
            withEnv("CLICKHOUSE_PASSWORD", "mindpass")
            waitingFor(Wait.forHttp("/ping").forStatusCode(200).withStartupTimeout(Duration.ofMinutes(2)))
        }.use { container ->
            container.start()
            val exec = ClickhouseDriver.createExecutor() as ClickhouseExecutor
            val cfg = ConnectionConfig.Remote(
                engineId = "clickhouse",
                host = container.host,
                port = container.getMappedPort(8123),
                database = "mindtest",
                username = "mind",
                password = "mindpass",
                tlsMode = TlsMode.PREFER,
            )
            try {
                assertTrue(exec.testConnection(cfg.copy(password = "wrong_pw")).isFailure)
                val ok = exec.testConnection(cfg)
                assertTrue("ClickHouse testConnection failed: ${ok.exceptionOrNull()}", ok.isSuccess)

                exec.open(cfg)
                val ddl = exec.executeScript(
                    """
                    CREATE TABLE ch_events (id UInt32, label String) ENGINE = MergeTree() ORDER BY id;
                    INSERT INTO ch_events SELECT number, concat('row_', toString(number)) FROM numbers(120);
                    """.trimIndent(),
                )
                assertFalse("ClickHouse DDL failed: ${ddl.primaryResult}", ddl.hasError)

                assertTrue(exec.listObjects().any { it.name == "ch_events" && it.kind == DatabaseObjectKind.TABLE })

                val details = exec.describeObject(DatabaseObject("ch_events", DatabaseObjectKind.TABLE, cfg.database))!!
                assertEquals(2, details.fields.size)
                assertTrue(details.fields[0].isPrimaryKey)

                val page0 = exec.browseObject(DatabaseObject("ch_events", DatabaseObjectKind.TABLE, cfg.database), page = 0, pageSize = 50)
                assertEquals(50, page0.rows.size)
                assertTrue(page0.hasMore)
                val page2 = exec.browseObject(DatabaseObject("ch_events", DatabaseObjectKind.TABLE, cfg.database), page = 2, pageSize = 50)
                assertEquals(20, page2.rows.size)
                assertFalse(page2.hasMore)

                val large = exec.executeScript("SELECT number FROM numbers(2000)", maxRows = 500)
                val largeRows = large.primaryResult as QueryResult.Rows
                assertEquals(500, largeRows.rows.size)
                assertTrue(largeRows.truncated)

                var cancelFn: (() -> Unit)? = null
                var cancelOutcome: com.mysteriouszero.mind.database.api.QueryExecutionSummary? = null
                val job = launch(Dispatchers.IO) {
                    cancelOutcome = exec.executeScript("SELECT sleep(3)", onCancelHook = { cancelFn = it })
                }
                kotlinx.coroutines.withTimeout(2_000) {
                    while (cancelFn == null) {
                        delay(20)
                    }
                    delay(150)
                    cancelFn?.invoke()
                    job.join()
                }
                assertTrue(
                    "Expected cancelled ClickHouse query to fail/abort",
                    cancelOutcome?.hasError == true,
                )

                assertTrue(exec.executeScript("SELECT nonexistent_col FROM ch_events").hasError)
            } finally {
                exec.close()
            }
        }
    }

    @Test
    fun redisLiveEndToEndAuthTypesPaginationAndCrud() = runBlocking {
        requireIntegrationEnabled()
        GenericContainer("redis:7-alpine").apply {
            withExposedPorts(6379)
            withCommand("redis-server", "--requirepass", "mindpass")
            waitingFor(Wait.forListeningPort().withStartupTimeout(Duration.ofMinutes(1)))
        }.use { container ->
            container.start()
            runKvSuite(RedisDriver, container.host, container.getMappedPort(6379), "mindpass")
        }
    }

    @Test
    fun valkeyLiveEndToEndAuthTypesPaginationAndCrud() = runBlocking {
        requireIntegrationEnabled()
        GenericContainer("valkey/valkey:8-alpine").apply {
            withExposedPorts(6379)
            withCommand("valkey-server", "--requirepass", "mindpass")
            waitingFor(Wait.forListeningPort().withStartupTimeout(Duration.ofMinutes(1)))
        }.use { container ->
            container.start()
            runKvSuite(ValkeyDriver, container.host, container.getMappedPort(6379), "mindpass")
        }
    }

    private suspend fun runKvSuite(driver: DatabaseDriver, host: String, port: Int, password: String) {
        val exec = driver.createExecutor() as RespKeyValueExecutor
        val cfg = ConnectionConfig.Remote(
            engineId = driver.engine.id,
            host = host,
            port = port,
            database = "1",
            username = "",
            password = password,
            tlsMode = TlsMode.PREFER,
        )
        try {
            assertTrue(exec.testConnection(cfg.copy(password = "wrong_pw")).isFailure)
            val ok = exec.testConnection(cfg)
            assertTrue("${driver.engine.displayName} testConnection failed: ${ok.exceptionOrNull()}", ok.isSuccess)

            exec.open(cfg)
            val setup = exec.executeCommand(
                """
                FLUSHDB
                SET kv_str "hello world"
                EXPIRE kv_str 120
                HSET kv_hash f1 v1 f2 v2 f3 v3
                RPUSH kv_list a b c d e
                SADD kv_set m1 m2
                ZADD kv_zset 1.5 z1 2.5 z2
                """.trimIndent(),
            )
            assertFalse("${driver.engine.displayName} setup failed: ${setup.primaryResult}", setup.hasError)

            val keys = exec.listObjects().map { it.name }
            assertTrue(keys.containsAll(listOf("kv_str", "kv_hash", "kv_list", "kv_set", "kv_zset")))

            val strDetails = exec.describeObject(DatabaseObject("kv_str", DatabaseObjectKind.OTHER))!!
            assertTrue(strDetails.fields.any { it.name == "ttl_seconds" })

            val strPage = exec.browseObject(DatabaseObject("kv_str", DatabaseObjectKind.OTHER), 0, 10)
            assertEquals(CellValue.Text("hello world"), strPage.rows[0].values[2])

            val listPage0 = exec.browseObject(DatabaseObject("kv_list", DatabaseObjectKind.OTHER), page = 0, pageSize = 2)
            assertEquals(2, listPage0.rows.size)
            assertTrue(listPage0.hasMore)

            val hashPage = exec.browseObject(DatabaseObject("kv_hash", DatabaseObjectKind.OTHER), page = 0, pageSize = 2)
            assertEquals(2, hashPage.rows.size)
            assertTrue(hashPage.hasMore)

            assertTrue(
                exec.insertRecord(
                    DatabaseObject("kv_new", DatabaseObjectKind.OTHER),
                    mapOf("key" to DataValue.Text("kv_new"), "value" to DataValue.Text("v1"), "ttl_seconds" to DataValue.Integer(60)),
                ).isSuccess,
            )
            assertTrue(
                exec.updateRecord(
                    DatabaseObject("kv_new", DatabaseObjectKind.OTHER),
                    RecordKey.DocumentId("kv_new"),
                    mapOf("value" to DataValue.Text("v2"), "ttl_seconds" to DataValue.Integer(-1)),
                ).isSuccess,
            )
            assertTrue(exec.deleteRecord(DatabaseObject("kv_new", DatabaseObjectKind.OTHER), RecordKey.DocumentId("kv_new")).isSuccess)

            assertTrue(exec.executeCommand("NOSUCHCMD_XYZ").hasError)
        } finally {
            exec.close()
        }
    }

    @Test
    fun mongodbLiveEndToEndCursorPaginationObjectIdCrudAndCommands() = runBlocking {
        requireIntegrationEnabled()
        GenericContainer("mongo:7").apply {
            withExposedPorts(27017)
            waitingFor(Wait.forListeningPort().withStartupTimeout(Duration.ofMinutes(2)))
        }.use { container ->
            container.start()
            val exec = MongoDriver.createExecutor() as MongoExecutor
            val cfg = ConnectionConfig.Remote(
                engineId = "mongodb",
                host = container.host,
                port = container.getMappedPort(27017),
                database = "mind_int_mongo",
                username = "",
                password = "",
                tlsMode = TlsMode.PREFER,
            )
            try {
                val ok = exec.testConnection(cfg)
                assertTrue("MongoDB testConnection failed: ${ok.exceptionOrNull()}", ok.isSuccess)
                exec.open(cfg)

                val coll = DatabaseObject("items", DatabaseObjectKind.COLLECTION, "mind_int_mongo")
                val docs = (1..130).map { i -> mapOf("seq" to i, "group" to if (i % 2 == 0) "even" else "odd") }
                val batchIns = exec.executeCommand(
                    JsonCodec.stringify(mapOf("insert" to "items", "documents" to docs)),
                )
                assertFalse("Mongo batch insert failed: ${batchIns.primaryResult}", batchIns.hasError)

                assertTrue(exec.listObjects().any { it.name == "items" })
                assertTrue(exec.describeObject(coll)!!.fields.any { it.name == "seq" })

                val findAll = exec.executeCommand("""{"find":"items","filter":{}}""", maxRows = 125)
                val findRows = findAll.primaryResult as QueryResult.Rows
                assertEquals(125, findRows.rows.size)
                assertTrue(findRows.truncated)

                val page0 = exec.browseObject(coll, page = 0, pageSize = 50)
                assertEquals(50, page0.rows.size)
                assertTrue(page0.hasMore)

                val firstId = (page0.rows[0].key as RecordKey.DocumentId).id
                assertTrue(
                    exec.updateRecord(
                        coll,
                        RecordKey.DocumentId(firstId),
                        mapOf("document" to DataValue.Text("""{"group":"updated"}""")),
                    ).isSuccess,
                )
                assertTrue(exec.deleteRecord(coll, RecordKey.DocumentId(firstId)).isSuccess)

                val agg = exec.executeCommand("""{"aggregate":"items","pipeline":[{"${'$'}match":{"group":"updated"}}],"cursor":{}}""")
                assertFalse(agg.hasError)

                assertTrue(exec.executeCommand("""{"noSuchMongoCmd":1}""").hasError)
            } finally {
                exec.close()
            }
        }
    }

    @Test
    fun cassandraLiveEndToEndSchemaAndPagingState() = runBlocking {
        requireIntegrationEnabled()
        GenericContainer("cassandra:5.0").apply {
            withExposedPorts(9042)
            withEnv("MAX_HEAP_SIZE", "512M")
            withEnv("HEAP_NEWSIZE", "128M")
            waitingFor(Wait.forListeningPort().withStartupTimeout(Duration.ofMinutes(3)))
        }.use { container ->
            container.start()
            runCqlSuite(CassandraDriver, container.host, container.getMappedPort(9042))
        }
    }

    @Test
    fun scylladbLiveEndToEndSchemaAndPagingState() = runBlocking {
        requireIntegrationEnabled()
        GenericContainer("scylladb/scylla:6.2").apply {
            withExposedPorts(9042)
            waitingFor(Wait.forListeningPort().withStartupTimeout(Duration.ofMinutes(3)))
        }.use { container ->
            container.start()
            runCqlSuite(ScyllaDbDriver, container.host, container.getMappedPort(9042))
        }
    }

    private suspend fun runCqlSuite(driver: DatabaseDriver, host: String, port: Int) {
        val exec = driver.createExecutor() as CqlWideColumnExecutor
        val cfg = ConnectionConfig.Remote(
            engineId = driver.engine.id,
            host = host,
            port = port,
            database = "",
            username = "",
            password = "",
            tlsMode = TlsMode.PREFER,
        )
        try {
            // Wait briefly for CQL native transport to finish initializing after port bind
            var ok: Result<String> = Result.failure(IllegalStateException("Not attempted"))
            for (attempt in 1..30) {
                ok = exec.testConnection(cfg)
                if (ok.isSuccess) break
                delay(2000)
            }
            assertTrue("${driver.engine.displayName} testConnection failed: ${ok.exceptionOrNull()}", ok.isSuccess)
            exec.open(cfg)

            val setup = exec.executeCommand(
                """
                CREATE KEYSPACE IF NOT EXISTS mind_int_cql WITH replication = {'class': 'SimpleStrategy', 'replication_factor': 1};
                CREATE TABLE IF NOT EXISTS mind_int_cql.events (bucket text, id int, payload text, PRIMARY KEY (bucket, id));
                TRUNCATE mind_int_cql.events;
                """.trimIndent(),
            )
            assertFalse("${driver.engine.displayName} setup failed: ${setup.primaryResult}", setup.hasError)

            for (i in 1..25) {
                val ins = exec.executeCommand("INSERT INTO mind_int_cql.events (bucket, id, payload) VALUES ('b1', $i, 'msg_$i');")
                assertFalse(ins.hasError)
            }

            val tables = exec.listObjects()
            assertTrue(tables.any { it.schema == "mind_int_cql" && it.name == "events" })

            val tblObj = DatabaseObject("events", DatabaseObjectKind.TABLE, "mind_int_cql")
            val details = exec.describeObject(tblObj)!!
            assertEquals(3, details.fields.size)
            assertTrue(details.fields.any { it.name == "bucket" && it.isPrimaryKey })
            assertTrue(details.fields.any { it.name == "id" && it.isPrimaryKey })

            val page0 = exec.browseObject(tblObj, page = 0, pageSize = 10)
            assertEquals(10, page0.rows.size)
            assertTrue(page0.hasMore)
            val page2 = exec.browseObject(tblObj, page = 2, pageSize = 10)
            assertEquals(5, page2.rows.size)
            assertFalse(page2.hasMore)

            val allRes = exec.executeCommand("SELECT * FROM mind_int_cql.events;", maxRows = 12)
            val allRows = allRes.primaryResult as QueryResult.Rows
            assertEquals(12, allRows.rows.size)
            assertTrue(allRows.truncated)

            assertTrue(exec.executeCommand("SELECT * FROM mind_int_cql.missing_table;").hasError)
        } finally {
            exec.close()
        }
    }
}
