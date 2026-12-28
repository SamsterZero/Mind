package com.mysteriouszero.mind.feature.database.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DataExchangeTest {

    @Test
    fun `csv export and parse round-trip preserves quotes commas newlines and nulls`() {
        val columns = listOf("id", "name", "bio")
        val rows = listOf(
            listOf(CellValue.Integer(1), CellValue.Text("Alice, \"A\""), CellValue.Text("line1\nline2")),
            listOf(CellValue.Integer(2), CellValue.Null, CellValue.Text("plain")),
        )

        val csv = DataExchange.exportToCsv(columns, rows)
        val fields = listOf(
            DatabaseObjectField("id", "INTEGER"),
            DatabaseObjectField("name", "TEXT"),
            DatabaseObjectField("bio", "TEXT"),
        )
        val parsed = DataExchange.parseCsv(csv, targetFields = fields)

        assertEquals(columns, parsed.columns)
        assertEquals(2, parsed.rows.size)
        assertEquals(DataValue.Integer(1), parsed.rows[0].values["id"])
        assertEquals(DataValue.Text("Alice, \"A\""), parsed.rows[0].values["name"])
        assertEquals(DataValue.Text("line1\nline2"), parsed.rows[0].values["bio"])
        assertEquals(DataValue.Integer(2), parsed.rows[1].values["id"])
        assertEquals(DataValue.Null, parsed.rows[1].values["name"])
        assertEquals(DataValue.Text("plain"), parsed.rows[1].values["bio"])
    }

    @Test
    fun `json export and parse round-trip preserves types and nulls`() {
        val columns = listOf("id", "score", "note")
        val rows = listOf(
            listOf(CellValue.Integer(42), CellValue.Real(3.5), CellValue.Text("ok")),
            listOf(CellValue.Integer(43), CellValue.Null, CellValue.Text("escaped \"quote\"")),
        )

        val json = DataExchange.exportToJson(columns, rows, pretty = true)
        val parsed = DataExchange.parseJsonRecords(json)

        assertEquals(columns, parsed.columns)
        assertEquals(2, parsed.rows.size)
        assertEquals(DataValue.Integer(42), parsed.rows[0].values["id"])
        assertEquals(DataValue.Real(3.5), parsed.rows[0].values["score"])
        assertEquals(DataValue.Text("ok"), parsed.rows[0].values["note"])
        assertEquals(DataValue.Null, parsed.rows[1].values["score"])
        assertEquals(DataValue.Text("escaped \"quote\""), parsed.rows[1].values["note"])
    }

    @Test
    fun `json codec handles unicode escapes and nested structures`() {
        val raw = """{"key":"hello \u0041","arr":[1,true,null]}"""
        val parsed = JsonCodec.parse(raw) as Map<*, *>
        assertEquals("hello A", parsed["key"])
        val arr = parsed["arr"] as List<*>
        assertEquals(3, arr.size)
        assertEquals(1L, arr[0])
        assertEquals(true, arr[1])
        assertTrue(arr[2] == null)
    }
}
