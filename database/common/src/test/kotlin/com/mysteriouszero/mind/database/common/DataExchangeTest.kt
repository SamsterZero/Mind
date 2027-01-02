package com.mysteriouszero.mind.database.common

import com.mysteriouszero.mind.database.api.CellValue
import com.mysteriouszero.mind.database.api.DataValue
import com.mysteriouszero.mind.database.api.DatabaseObjectField
import com.mysteriouszero.mind.database.api.QueryResult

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

        val csv = DataExchange.exportToCsv(columns, rows, nullToken = "\\N")
        val fields = listOf(
            DatabaseObjectField("id", "INTEGER"),
            DatabaseObjectField("name", "TEXT"),
            DatabaseObjectField("bio", "TEXT"),
        )
        val parsed = DataExchange.parseCsv(
            csvText = csv,
            targetFields = fields,
            options = CsvImportOptions(emptyStringAsNull = false, nullToken = "\\N"),
        )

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
    fun `csv import preserves empty strings and literal NULL text by default`() {
        val csv = "id,label,note\n1,NULL,\"\"\n2,ok,hello"
        val fields = listOf(
            DatabaseObjectField("id", "INTEGER"),
            DatabaseObjectField("label", "TEXT"),
            DatabaseObjectField("note", "TEXT"),
        )
        val parsed = DataExchange.parseCsv(csv, targetFields = fields)
        assertEquals(2, parsed.rows.size)
        assertEquals(DataValue.Text("NULL"), parsed.rows[0].values["label"])
        assertEquals(DataValue.Text(""), parsed.rows[0].values["note"])

        val withExplicitNulls = DataExchange.parseCsv(
            csvText = "id,label,note\n1,\\N,\"\"",
            targetFields = fields,
            options = CsvImportOptions(emptyStringAsNull = true, nullToken = "\\N"),
        )
        assertEquals(DataValue.Null, withExplicitNulls.rows[0].values["label"])
        assertEquals(DataValue.Null, withExplicitNulls.rows[0].values["note"])
    }

    @Test
    fun `blob export and import round-trip losslessly via unambiguous encoding`() {
        val payload = byteArrayOf(0x00, 0x01, 0x7F, -0x01, 0x42)
        val columns = listOf("id", "data")
        val rows = listOf(
            listOf(CellValue.Integer(1), CellValue.Blob(payload.size, payload)),
            listOf(CellValue.Integer(2), CellValue.Blob(3, bytes = null)),
        )

        val csv = DataExchange.exportToCsv(columns, rows)
        val parsedCsv = DataExchange.parseCsv(csv)
        val csvBlob = parsedCsv.rows[0].values["data"] as DataValue.Blob
        assertTrue(payload.contentEquals(csvBlob.value))
        assertEquals(DataValue.Text("<BLOB 3 B>"), parsedCsv.rows[1].values["data"])

        val json = DataExchange.exportToJson(columns, rows)
        val parsedJson = DataExchange.parseJsonRecords(json)
        val jsonBlob = parsedJson.rows[0].values["data"] as DataValue.Blob
        assertTrue(payload.contentEquals(jsonBlob.value))
        assertTrue(parsedJson.rows[1].values["data"] is DataValue.Text)
    }

    @Test
    fun `ordinary text starting with base64 or blob sentinel prefixes is never coerced to blob`() {
        val columns = listOf("id", "note")
        val trickyStrings = listOf(
            "base64:YWJj",
            "\\B:YWJj",
            "\\T:hello",
        )
        val rows = trickyStrings.mapIndexed { idx, s ->
            listOf(CellValue.Integer(idx.toLong()), CellValue.Text(s))
        }
        val fields = listOf(
            DatabaseObjectField("id", "INTEGER"),
            DatabaseObjectField("note", "TEXT"),
        )

        val csv = DataExchange.exportToCsv(columns, rows)
        val parsedCsv = DataExchange.parseCsv(csv, targetFields = fields)
        trickyStrings.forEachIndexed { idx, expected ->
            assertEquals(DataValue.Text(expected), parsedCsv.rows[idx].values["note"])
        }

        val json = DataExchange.exportToJson(columns, rows)
        val parsedJson = DataExchange.parseJsonRecords(json, targetFields = fields)
        trickyStrings.forEachIndexed { idx, expected ->
            assertEquals(DataValue.Text(expected), parsedJson.rows[idx].values["note"])
        }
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

    @Test
    fun `csv parser rejects inconsistent row widths and malformed quoting`() {
        val cases = listOf(
            "a,b,c\n1,2", // fewer columns than header
            "a,b\n1,2,3", // extra columns beyond header
            "a,b\n1,\"unclosed", // unclosed quoted field
            "a,b\n1,foo\"bar", // quote inside unquoted field
            "a,b\n1,\"foo\"bar", // trailing text after closing quote
            "a,,c\n1,2,3", // empty header column name
        )
        for (csv in cases) {
            var threw = false
            try {
                DataExchange.parseCsv(csv)
            } catch (_: IllegalArgumentException) {
                threw = true
            }
            assertTrue("Expected IllegalArgumentException for CSV:\n$csv", threw)
        }
    }

    @Test
    fun `json codec rejects unescaped control characters and invalid escapes`() {
        val invalidInputs = listOf(
            "{\"k\":\"line1\nline2\"}",
            "{\"k\":\"tab\there\"}",
            "{\"k\":\"nul\u0000byte\"}",
            "{\"k\":\"bad\\xescape\"}",
            "{\"k\":\"short\\u123\"}",
            "{\"k\":\"nonhex\\uZZZZ\"}",
        )
        for (json in invalidInputs) {
            var threw = false
            try {
                JsonCodec.parse(json)
            } catch (_: IllegalArgumentException) {
                threw = true
            }
            assertTrue("Expected IllegalArgumentException for JSON: $json", threw)
        }
    }
}
