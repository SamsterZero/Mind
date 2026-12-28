package com.mysteriouszero.mind.feature.database.data

import com.mysteriouszero.mind.feature.database.domain.CellValue
import com.mysteriouszero.mind.feature.database.domain.DataValue
import com.mysteriouszero.mind.feature.database.domain.DatabaseObjectField
import com.mysteriouszero.mind.feature.database.domain.SqlParameterValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class SqliteRowIdentityTest {

    @Test
    fun `selectUnshadowedRowIdAlias skips user columns shadowing rowid aliases`() {
        val normal = listOf(DatabaseObjectField("id", "INTEGER"), DatabaseObjectField("name", "TEXT"))
        assertEquals("rowid", SqliteRowIdentity.selectUnshadowedRowIdAlias(normal))

        val shadowRowId = listOf(DatabaseObjectField("ROWID", "TEXT"), DatabaseObjectField("name", "TEXT"))
        assertEquals("_rowid_", SqliteRowIdentity.selectUnshadowedRowIdAlias(shadowRowId))

        val shadowTwo = listOf(
            DatabaseObjectField("rowid", "TEXT"),
            DatabaseObjectField("_rowid_", "TEXT"),
        )
        assertEquals("oid", SqliteRowIdentity.selectUnshadowedRowIdAlias(shadowTwo))

        val shadowAll = listOf(
            DatabaseObjectField("rowid", "TEXT"),
            DatabaseObjectField("_rowid_", "TEXT"),
            DatabaseObjectField("oid", "TEXT"),
        )
        assertNull(SqliteRowIdentity.selectUnshadowedRowIdAlias(shadowAll))
    }

    @Test
    fun `buildPrimaryKeyWhereClause formats composite PK and binds values safely`() {
        val (where, args) = SqliteRowIdentity.buildPrimaryKeyWhereClause(
            linkedMapOf(
                "tenant_id" to CellValue.Integer(42L),
                "code" to CellValue.Text("A\"B"),
            ),
        )
        assertEquals("\"tenant_id\" = ? AND \"code\" = ?", where)
        assertEquals(
            listOf(SqlParameterValue.Integer(42L), SqlParameterValue.Text("A\"B")),
            args,
        )
    }

    @Test
    fun `toSqlParameterValue converts scalar DataValues and rejects unsupported nested types`() {
        assertEquals(SqlParameterValue.Null, SqliteRowIdentity.toSqlParameterValue(DataValue.Null))
        assertEquals(SqlParameterValue.Integer(1L), SqliteRowIdentity.toSqlParameterValue(DataValue.BooleanValue(true)))
        assertEquals(SqlParameterValue.Integer(7L), SqliteRowIdentity.toSqlParameterValue(DataValue.Integer(7L)))
        assertEquals(SqlParameterValue.Real(1.5), SqliteRowIdentity.toSqlParameterValue(DataValue.Real(1.5)))
        assertEquals(SqlParameterValue.Text("hi"), SqliteRowIdentity.toSqlParameterValue(DataValue.Text("hi")))

        assertThrows(IllegalArgumentException::class.java) {
            SqliteRowIdentity.toSqlParameterValue(DataValue.Missing)
        }
        assertThrows(IllegalArgumentException::class.java) {
            SqliteRowIdentity.toSqlParameterValue(DataValue.ArrayValue(listOf(DataValue.Integer(1L))))
        }
        assertThrows(IllegalArgumentException::class.java) {
            SqliteRowIdentity.toSqlParameterValue(DataValue.DocumentValue(mapOf("a" to DataValue.Text("b"))))
        }
    }
}
