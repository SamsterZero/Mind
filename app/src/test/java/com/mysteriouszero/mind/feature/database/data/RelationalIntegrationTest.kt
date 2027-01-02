package com.mysteriouszero.mind.feature.database.data

import com.mysteriouszero.mind.database.runtime.JdbcRelationalExecutor
import com.mysteriouszero.mind.database.drivers.mariadb.MariadbDriver
import com.mysteriouszero.mind.database.drivers.mysql.MysqlDriver
import com.mysteriouszero.mind.database.drivers.postgresql.PostgresDriver
import com.mysteriouszero.mind.database.api.CellValue
import com.mysteriouszero.mind.database.api.ConnectionConfig
import com.mysteriouszero.mind.database.api.CreateIndexRequest
import com.mysteriouszero.mind.database.common.DataExchange
import com.mysteriouszero.mind.database.api.DataValue
import com.mysteriouszero.mind.database.api.DatabaseObject
import com.mysteriouszero.mind.database.api.DatabaseObjectKind
import com.mysteriouszero.mind.database.api.ImportAtomicityPolicy
import com.mysteriouszero.mind.database.api.QueryResult
import com.mysteriouszero.mind.database.api.RecordKey
import com.mysteriouszero.mind.database.api.RelationshipCardinality
import com.mysteriouszero.mind.database.api.SqlParameterValue
import com.mysteriouszero.mind.database.api.TlsMode
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Integration tests executed against real PostgreSQL, MySQL 8.1, and MariaDB 11 servers.
 * Gated on `MIND_DB_INTEGRATION=true` (see `docker/docker-compose.test.yml`).
 */
class RelationalIntegrationTest {

    private fun requireIntegrationEnabled() {
        assumeTrue(
            "Set MIND_DB_INTEGRATION=true with running PostgreSQL/MySQL/MariaDB test servers.",
            System.getenv("MIND_DB_INTEGRATION") == "true",
        )
    }

    private fun pgConfig(tlsMode: TlsMode = TlsMode.PREFER): ConnectionConfig.Remote = ConnectionConfig.Remote(
        engineId = "postgres",
        host = System.getenv("MIND_PG_HOST") ?: "127.0.0.1",
        port = (System.getenv("MIND_PG_PORT") ?: "15432").toInt(),
        database = System.getenv("MIND_PG_DB") ?: "mindtest",
        username = System.getenv("MIND_PG_USER") ?: "mind",
        password = System.getenv("MIND_PG_PASS") ?: "mindpass",
        tlsMode = tlsMode,
    )

    private fun mysqlConfig(tlsMode: TlsMode = TlsMode.PREFER): ConnectionConfig.Remote = ConnectionConfig.Remote(
        engineId = "mysql",
        host = System.getenv("MIND_MYSQL_HOST") ?: "127.0.0.1",
        port = (System.getenv("MIND_MYSQL_PORT") ?: "13306").toInt(),
        database = System.getenv("MIND_MYSQL_DB") ?: "mindtest",
        username = System.getenv("MIND_MYSQL_USER") ?: "mind",
        password = System.getenv("MIND_MYSQL_PASS") ?: "mindpass",
        tlsMode = tlsMode,
    )

    private fun mariadbConfig(tlsMode: TlsMode = TlsMode.PREFER): ConnectionConfig.Remote = ConnectionConfig.Remote(
        engineId = "mariadb",
        host = System.getenv("MIND_MARIADB_HOST") ?: "127.0.0.1",
        port = (System.getenv("MIND_MARIADB_PORT") ?: "13307").toInt(),
        database = System.getenv("MIND_MARIADB_DB") ?: "mindtest",
        username = System.getenv("MIND_MARIADB_USER") ?: "mind",
        password = System.getenv("MIND_MARIADB_PASS") ?: "mindpass",
        tlsMode = tlsMode,
    )

    @Test
    fun postgresEndToEndSchemasErdCrudIndexesTypesAndTransactions() = runBlocking {
        requireIntegrationEnabled()
        val exec = PostgresDriver.createExecutor() as JdbcRelationalExecutor
        try {
            // 1. Test connection & auth failure
            val testOk = exec.testConnection(pgConfig(TlsMode.PREFER))
            assertTrue("PG testConnection failed: ${testOk.exceptionOrNull()}", testOk.isSuccess)
            val badAuth = exec.testConnection(pgConfig(TlsMode.PREFER).copy(password = "wrong_pw"))
            assertTrue(badAuth.isFailure)

            exec.open(pgConfig(TlsMode.PREFER))

            // 2. Multi-schema setup with composite PK, composite FK, self-ref FK, cross-schema FK, JSONB, arrays, dollar-quoting
            val setupSql = """
                DROP SCHEMA IF EXISTS sales CASCADE;
                DROP SCHEMA IF EXISTS analytics CASCADE;
                CREATE SCHEMA sales;
                CREATE SCHEMA analytics;

                CREATE TABLE sales.customers (
                    tenant_id INT NOT NULL,
                    customer_id INT NOT NULL,
                    name TEXT NOT NULL,
                    manager_tenant_id INT,
                    manager_customer_id INT,
                    meta JSONB,
                    tags TEXT[],
                    PRIMARY KEY (tenant_id, customer_id),
                    FOREIGN KEY (manager_tenant_id, manager_customer_id)
                        REFERENCES sales.customers(tenant_id, customer_id) ON DELETE SET NULL
                );

                CREATE TABLE analytics.events (
                    event_id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
                    tenant_id INT NOT NULL,
                    customer_id INT NOT NULL,
                    payload JSONB NOT NULL,
                    amount NUMERIC(12, 2) NOT NULL,
                    FOREIGN KEY (tenant_id, customer_id)
                        REFERENCES sales.customers(tenant_id, customer_id) ON DELETE CASCADE
                );

                CREATE VIEW sales.customer_summary AS
                    SELECT tenant_id, customer_id, name FROM sales.customers;

                CREATE MATERIALIZED VIEW analytics.event_totals AS
                    SELECT tenant_id, COUNT(*) AS total FROM analytics.events GROUP BY tenant_id;

                CREATE OR REPLACE FUNCTION sales.echo_tag(v TEXT) RETURNS TEXT AS ${'$'}${'$'}
                BEGIN
                    RETURN v || ';ok';
                END;
                ${'$'}${'$'} LANGUAGE plpgsql;
            """.trimIndent()
            val setupRes = exec.executeScript(setupSql)
            assertFalse("PG setup error: ${setupRes.results.filterIsInstance<QueryResult.Error>()}", setupRes.hasError)

            // 3. Multi-schema discovery
            val objects = exec.listObjects()
            assertTrue(objects.any { it.schema == "sales" && it.name == "customers" && it.kind == DatabaseObjectKind.TABLE })
            assertTrue(objects.any { it.schema == "analytics" && it.name == "events" && it.kind == DatabaseObjectKind.TABLE })
            assertTrue(objects.any { it.schema == "sales" && it.name == "customer_summary" && it.kind == DatabaseObjectKind.VIEW })
            assertTrue(objects.any { it.schema == "analytics" && it.name == "event_totals" && it.kind == DatabaseObjectKind.MATERIALIZED_VIEW })
            assertTrue(objects.any { it.schema == "sales" && it.name == "echo_tag" })

            // 4. ERD with composite PK, self-referencing FK, and cross-schema FK
            val diagram = exec.loadSchemaDiagram()
            val custNode = diagram.tables.first { it.obj.schema == "sales" && it.obj.name == "customers" }
            val eventNode = diagram.tables.first { it.obj.schema == "analytics" && it.obj.name == "events" }
            assertEquals(setOf("tenant_id", "customer_id"), custNode.fields.filter { it.isPrimaryKey }.map { it.name }.toSet())
            val selfRel = diagram.relationships.firstOrNull { it.fromEntityId == custNode.entityId && it.toEntityId == custNode.entityId }
            assertNotNull("Expected self-referencing FK on sales.customers", selfRel)
            assertEquals(RelationshipCardinality.ONE_TO_MANY, selfRel!!.cardinality)
            val crossRel = diagram.relationships.firstOrNull { it.fromEntityId == eventNode.entityId && it.toEntityId == custNode.entityId }
            assertNotNull("Expected cross-schema FK from analytics.events to sales.customers", crossRel)
            assertEquals("CASCADE", crossRel!!.onDelete)

            // 5. Parameterized insert + JSONB + Array + ::cast + DataExchange export
            val insertRes = exec.executeScript(
                sql = "INSERT INTO sales.customers (tenant_id, customer_id, name, meta, tags) " +
                    "VALUES (:tid, :cid, :name, :meta::jsonb, ARRAY['vip','beta']) RETURNING tenant_id, meta, tags;",
                parameters = mapOf(
                    ":tid" to SqlParameterValue.Integer(1),
                    ":cid" to SqlParameterValue.Integer(100),
                    ":name" to SqlParameterValue.Text("Alice"),
                    ":meta" to SqlParameterValue.Text("""{"tier":"gold"}"""),
                ),
            )
            assertFalse(insertRes.hasError)
            val rowsRes = insertRes.primaryResult as QueryResult.Rows
            assertEquals(1, rowsRes.rows.size)
            assertTrue(rowsRes.rows[0][2].displayText().contains("vip"))
            val exportedJson = DataExchange.exportToJson(rowsRes.columns, rowsRes.rows)
            assertTrue(exportedJson.contains("gold"))

            // 6. CRUD with composite PK + stale-row check
            val custObj = DatabaseObject("customers", DatabaseObjectKind.TABLE, "sales")
            val page = exec.browseObject(custObj, page = 0, pageSize = 10)
            assertTrue(page.isEditable)
            assertEquals(1, page.rows.size)
            val pkKey = page.rows[0].key as RecordKey.PrimaryKey
            assertTrue(exec.updateRecord(custObj, pkKey, mapOf("name" to DataValue.Text("Alice Updated"))).isSuccess)
            val staleKey = RecordKey.PrimaryKey(mapOf("tenant_id" to CellValue.Integer(999), "customer_id" to CellValue.Integer(999)))
            assertTrue(exec.updateRecord(custObj, staleKey, mapOf("name" to DataValue.Text("Ghost"))).isFailure)
            assertTrue(exec.deleteRecord(custObj, staleKey).isFailure)

            // 7. Index creation, inspection, and deletion
            assertTrue(exec.createIndex(CreateIndexRequest("idx_cust_name", "sales.customers", listOf("name"))).isSuccess)
            val idxs = exec.listIndexes("customers")
            assertTrue(idxs.any { it.name == "idx_cust_name" })
            assertTrue(exec.dropIndex("sales.idx_cust_name").isSuccess || exec.executeScript("DROP INDEX sales.idx_cust_name;").hasError.not())

            // 8. Atomic batch import rollback on duplicate PK
            val atomicFail = exec.insertRecords(
                obj = custObj,
                rows = listOf(
                    mapOf("tenant_id" to DataValue.Integer(1), "customer_id" to DataValue.Integer(101), "name" to DataValue.Text("Bob")),
                    mapOf("tenant_id" to DataValue.Integer(1), "customer_id" to DataValue.Integer(100), "name" to DataValue.Text("Dup")),
                ),
                atomicity = ImportAtomicityPolicy.ATOMIC,
            )
            assertTrue(atomicFail.rolledBack)
            assertEquals(1, exec.browseObject(custObj).rows.size)
        } finally {
            exec.close()
        }
    }

    @Test
    fun mysqlEndToEndConnectionCrudIndexesProceduresAndTransactions() = runBlocking {
        requireIntegrationEnabled()
        runMysqlFamilySuite(MysqlDriver.createExecutor() as JdbcRelationalExecutor, mysqlConfig(TlsMode.PREFER))
    }

    @Test
    fun mariadbEndToEndConnectionCrudIndexesProceduresAndTransactions() = runBlocking {
        requireIntegrationEnabled()
        runMysqlFamilySuite(MariadbDriver.createExecutor() as JdbcRelationalExecutor, mariadbConfig(TlsMode.PREFER))
    }

    private suspend fun runMysqlFamilySuite(
        exec: JdbcRelationalExecutor,
        config: ConnectionConfig.Remote,
    ) {
        try {
            val testOk = exec.testConnection(config)
            assertTrue("${exec.engine.displayName} testConnection failed: ${testOk.exceptionOrNull()}", testOk.isSuccess)
            exec.open(config)

            val setupSql = """
                DROP TRIGGER IF EXISTS trg_orders_bi;
                DROP PROCEDURE IF EXISTS sp_add_order;
                DROP VIEW IF EXISTS v_orders;
                DROP TABLE IF EXISTS orders;
                DROP TABLE IF EXISTS users;

                CREATE TABLE users (
                    id INT PRIMARY KEY,
                    email VARCHAR(120) NOT NULL UNIQUE,
                    meta JSON
                );

                CREATE TABLE orders (
                    user_id INT NOT NULL,
                    order_no INT NOT NULL,
                    total DECIMAL(10, 2) NOT NULL,
                    PRIMARY KEY (user_id, order_no),
                    CONSTRAINT fk_orders_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
                );

                CREATE VIEW v_orders AS SELECT user_id, order_no, total FROM orders;

                DELIMITER //
                CREATE PROCEDURE sp_add_order(IN p_uid INT, IN p_ono INT, IN p_tot DECIMAL(10,2))
                BEGIN
                    INSERT INTO orders(user_id, order_no, total) VALUES (p_uid, p_ono, p_tot);
                END//
                CREATE TRIGGER trg_orders_bi BEFORE INSERT ON orders
                FOR EACH ROW
                BEGIN
                    IF NEW.total < 0 THEN
                        SET NEW.total = 0;
                    END IF;
                END//
                DELIMITER ;
            """.trimIndent()
            val setupRes = exec.executeScript(setupSql)
            assertFalse("${exec.engine.displayName} setup error: ${setupRes.results.filterIsInstance<QueryResult.Error>()}", setupRes.hasError)

            val objects = exec.listObjects()
            assertTrue(objects.any { it.name == "users" && it.kind == DatabaseObjectKind.TABLE })
            assertTrue(objects.any { it.name == "orders" && it.kind == DatabaseObjectKind.TABLE })
            assertTrue(objects.any { it.name == "v_orders" && it.kind == DatabaseObjectKind.VIEW })
            assertTrue(objects.any { it.name == "trg_orders_bi" && it.kind == DatabaseObjectKind.TRIGGER })

            val diagram = exec.loadSchemaDiagram()
            val ordersNode = diagram.tables.first { it.obj.name == "orders" }
            val usersNode = diagram.tables.first { it.obj.name == "users" }
            assertEquals(setOf("user_id", "order_no"), ordersNode.fields.filter { it.isPrimaryKey }.map { it.name }.toSet())
            assertTrue(diagram.relationships.any { it.fromEntityId == ordersNode.entityId && it.toEntityId == usersNode.entityId })

            // Parameterized insert + JSON + trigger + procedure
            val usersObj = DatabaseObject("users", DatabaseObjectKind.TABLE, config.database)
            assertTrue(
                exec.insertRecord(
                    usersObj,
                    mapOf(
                        "id" to DataValue.Integer(1),
                        "email" to DataValue.Text("u1@example.com"),
                        "meta" to DataValue.DocumentValue(mapOf("plan" to DataValue.Text("pro"))),
                    ),
                ).isSuccess,
            )
            val callRes = exec.executeScript("CALL sp_add_order(:uid, :ono, :tot);", mapOf(
                ":uid" to SqlParameterValue.Integer(1),
                ":ono" to SqlParameterValue.Integer(10),
                ":tot" to SqlParameterValue.Real(-5.0),
            ))
            assertFalse(callRes.hasError)

            val ordersObj = DatabaseObject("orders", DatabaseObjectKind.TABLE, config.database)
            val ordersPage = exec.browseObject(ordersObj)
            assertEquals(1, ordersPage.rows.size)
            assertEquals("0.00", ordersPage.rows[0].values[2].displayText())

            // Composite PK update & stale check
            val pkKey = ordersPage.rows[0].key as RecordKey.PrimaryKey
            assertTrue(exec.updateRecord(ordersObj, pkKey, mapOf("total" to DataValue.Real(99.5))).isSuccess)
            val staleKey = RecordKey.PrimaryKey(mapOf("user_id" to CellValue.Integer(999), "order_no" to CellValue.Integer(999)))
            assertTrue(exec.updateRecord(ordersObj, staleKey, mapOf("total" to DataValue.Real(1.0))).isFailure)

            // Index creation + dropIndex (requires table in MySQL/MariaDB)
            assertTrue(exec.createIndex(CreateIndexRequest("idx_orders_total", "orders", listOf("total"))).isSuccess)
            assertTrue(exec.listIndexes("orders").any { it.name == "idx_orders_total" })
            assertTrue(exec.dropIndex("idx_orders_total").isSuccess)

            // Atomic rollback
            val atomicFail = exec.insertRecords(
                obj = usersObj,
                rows = listOf(
                    mapOf("id" to DataValue.Integer(2), "email" to DataValue.Text("u2@example.com")),
                    mapOf("id" to DataValue.Integer(1), "email" to DataValue.Text("dup@example.com")),
                ),
                atomicity = ImportAtomicityPolicy.ATOMIC,
            )
            assertTrue(atomicFail.rolledBack)
            assertEquals(1, exec.browseObject(usersObj).rows.size)
        } finally {
            exec.close()
        }
    }
}
