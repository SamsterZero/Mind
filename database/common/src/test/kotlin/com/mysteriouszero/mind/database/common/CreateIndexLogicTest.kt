package com.mysteriouszero.mind.database.common

import com.mysteriouszero.mind.database.api.CreateIndexRequest

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CreateIndexLogicTest {
    @Test
    fun `auto generates index name from table and selected columns in order`() {
        var state = CreateIndexFormState(tableName = "users")
        assertEquals("idx_users", state.indexName)
        assertFalse(state.isManualName)

        state = state.toggleColumn("name")
        assertEquals("idx_users_name", state.indexName)

        state = state.toggleColumn("email")
        assertEquals("idx_users_name_email", state.indexName)

        state = state.moveColumnUp("email")
        assertEquals(listOf("email", "name"), state.selectedColumns)
        assertEquals("idx_users_email_name", state.indexName)

        state = state.toggleColumn("email")
        assertEquals(listOf("name"), state.selectedColumns)
        assertEquals("idx_users_name", state.indexName)
    }

    @Test
    fun `auto generates index name stripping schema prefix from qualified table`() {
        val state = CreateIndexFormState(tableName = "sales.customers")
            .toggleColumn("country")
            .toggleColumn("created_at")

        assertEquals("idx_customers_country_created_at", state.indexName)
    }

    @Test
    fun `manual index name override stops automatic updates until reset`() {
        var state = CreateIndexFormState(tableName = "users")
            .toggleColumn("name")
            .updateIndexName("custom_users_lookup")

        assertTrue(state.isManualName)
        assertEquals("custom_users_lookup", state.indexName)

        state = state.toggleColumn("email")
        assertEquals(listOf("name", "email"), state.selectedColumns)
        assertEquals("custom_users_lookup", state.indexName)

        state = state.resetToAutoName()
        assertFalse(state.isManualName)
        assertEquals("idx_users_name_email", state.indexName)
    }

    @Test
    fun `clearing manual index name disables create until filled or reset`() {
        val state = CreateIndexFormState(tableName = "users")
            .toggleColumn("name")
            .updateIndexName("")

        assertTrue(state.isManualName)
        assertFalse(state.canCreate)
        assertNotNull(state.validation.indexNameError)

        val reset = state.resetToAutoName()
        assertFalse(reset.isManualName)
        assertTrue(reset.canCreate)
        assertNull(reset.validation.indexNameError)
        assertEquals("idx_users_name", reset.indexName)
    }

    @Test
    fun `validation rejects empty columns and invalid index names`() {
        val noCols = CreateIndexFormState(tableName = "users")
        assertFalse(noCols.canCreate)
        assertNotNull(noCols.validation.columnsError)
        assertNull(noCols.validation.indexNameError)

        val semicolonName = noCols.toggleColumn("id").updateIndexName("idx;drop")
        assertFalse(semicolonName.canCreate)
        assertNotNull(semicolonName.validation.indexNameError)

        val valid = semicolonName.updateIndexName("idx_users_id")
        assertTrue(valid.canCreate)
        assertNull(valid.validation.indexNameError)
        assertNull(valid.validation.columnsError)
    }

    @Test
    fun `unique and partial index SQL preview matches buildSql execution output`() {
        val state = CreateIndexFormState(tableName = "users")
            .toggleColumn("email")
            .toggleColumn("tenant_id")
            .copy(isUnique = true, filterClause = "active = 1")

        val expectedSqliteSql = CreateIndexSqlBuilder.buildSql(
            request = state.toRequest(),
            quoteIdentifier = { "\"${it.replace("\"", "\"\"")}\"" },
        )
        assertEquals(
            "CREATE UNIQUE INDEX IF NOT EXISTS \"idx_users_email_tenant_id\" ON \"users\" (\"email\", \"tenant_id\") WHERE active = 1",
            expectedSqliteSql,
        )
        assertEquals(expectedSqliteSql, state.previewSql("sqlite"))
    }

    @Test
    fun `preview handles incomplete inputs and engine dialects`() {
        val emptyState = CreateIndexFormState(tableName = "orders")
        assertEquals(
            "CREATE INDEX IF NOT EXISTS \"idx_orders\" ON \"orders\" (<columns>)",
            emptyState.previewSql("sqlite"),
        )

        val mysqlState = CreateIndexFormState(tableName = "orders")
            .toggleColumn("customer_id")
            .copy(isUnique = true, filterClause = "active = 1")
        assertEquals(
            "CREATE UNIQUE INDEX `idx_orders_customer_id` ON `orders` (`customer_id`)",
            mysqlState.previewSql("mysql"),
        )

        val pgState = CreateIndexFormState(tableName = "sales.orders")
            .toggleColumn("customer_id")
            .copy(filterClause = "status = 'open'")
        assertEquals(
            "CREATE INDEX IF NOT EXISTS \"idx_orders_customer_id\" ON \"sales\".\"orders\" (\"customer_id\") WHERE status = 'open'",
            pgState.previewSql("postgresql"),
        )
    }

    @Test
    fun `sqlite preserves dots in table names for default index names while relational engines strip schema`() {
        val west = CreateIndexFormState(tableName = "west.users", engineId = "sqlite").toggleColumn("email")
        val east = CreateIndexFormState(tableName = "east.users", engineId = "sqlite").toggleColumn("email")
        assertEquals("idx_west.users_email", west.indexName)
        assertEquals("idx_east.users_email", east.indexName)

        val pgWest = CreateIndexFormState(tableName = "west.users", engineId = "postgres").toggleColumn("email")
        assertEquals("idx_users_email", pgWest.indexName)
    }
}
