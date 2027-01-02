package com.mysteriouszero.mind.database.common

import com.mysteriouszero.mind.database.api.CellValue
import com.mysteriouszero.mind.database.api.DataValue
import com.mysteriouszero.mind.database.api.DatabaseObjectField
import com.mysteriouszero.mind.database.api.QueryResult

import java.util.Base64

enum class DataExchangeFormat(
    val extension: String,
    val mimeType: String,
    val label: String,
) {
    CSV(extension = "csv", mimeType = "text/csv", label = "CSV"),
    JSON(extension = "json", mimeType = "application/json", label = "JSON"),
}

data class ParsedDataRow(
    val values: Map<String, DataValue>,
)

data class ParsedDataSet(
    val columns: List<String>,
    val rows: List<ParsedDataRow>,
)

/**
 * Explicit CSV import null-handling options.
 * By default both [emptyStringAsNull] and [nullToken] are disabled so empty strings (`""`)
 * and literal `"NULL"` text values are preserved as text rather than silently converted to SQL NULL.
 */
data class CsvImportOptions(
    val emptyStringAsNull: Boolean = false,
    val nullToken: String? = null,
)

/**
 * Pure-Kotlin CSV and JSON export/import helpers for query results and database objects.
 *
 * BLOB values carrying raw bytes (`CellValue.Blob.bytes != null`) are encoded losslessly
 * without colliding with ordinary text:
 * - **JSON:** typed object `{"$mindType":"blob","base64":"..."}` (or `{"$mindType":"blob","sizeBytes":N}` when bytes are unavailable).
 * - **CSV:** `\B:<base64>` for BLOBs; any text starting with `\B:` or `\T:` is escaped as `\T:<text>`.
 */
object DataExchange {

    private const val CSV_BLOB_PREFIX = "\\B:"
    private const val CSV_TEXT_ESCAPE_PREFIX = "\\T:"
    private const val JSON_TYPE_KEY = "\$mindType"
    private const val JSON_TYPE_BLOB = "blob"

    fun dataValueToJson(value: DataValue): String =
        JsonCodec.stringify(dataValueToJsonAny(value), pretty = false)

    fun dataValueToJsonAny(value: DataValue): Any? = when (value) {
        DataValue.Missing, DataValue.Null -> null
        is DataValue.BooleanValue -> value.value
        is DataValue.Integer -> value.value
        is DataValue.Real -> value.value
        is DataValue.Text -> value.value
        is DataValue.Blob -> mapOf(
            JSON_TYPE_KEY to JSON_TYPE_BLOB,
            "base64" to Base64.getEncoder().encodeToString(value.value),
        )
        is DataValue.ArrayValue -> value.elements.map { dataValueToJsonAny(it) }
        is DataValue.DocumentValue -> value.fields.mapValues { (_, v) -> dataValueToJsonAny(v) }
    }

    fun exportToCsv(
        columns: List<String>,
        rows: List<List<CellValue>>,
        nullToken: String = "",
    ): String {
        val sb = StringBuilder()
        appendCsvRow(sb, columns)
        for (row in rows) {
            sb.append('\n')
            val cells = List(columns.size) { index ->
                when (val cell = row.getOrNull(index)) {
                    null, CellValue.Null -> nullToken
                    is CellValue.Integer -> cell.value.toString()
                    is CellValue.Real -> cell.value.toString()
                    is CellValue.Text -> encodeCsvText(cell.value)
                    is CellValue.Blob -> encodeCsvBlob(cell)
                }
            }
            appendCsvRow(sb, cells)
        }
        return sb.toString()
    }

    fun exportToJson(
        columns: List<String>,
        rows: List<List<CellValue>>,
        pretty: Boolean = true,
    ): String {
        val objects = rows.map { row ->
            val map = LinkedHashMap<String, Any?>(columns.size)
            columns.forEachIndexed { index, colName ->
                map[colName] = when (val cell = row.getOrNull(index)) {
                    null, CellValue.Null -> null
                    is CellValue.Integer -> cell.value
                    is CellValue.Real -> cell.value
                    is CellValue.Text -> cell.value
                    is CellValue.Blob -> encodeJsonBlob(cell)
                }
            }
            map
        }
        return JsonCodec.stringify(objects, pretty = pretty)
    }

    fun parseCsv(
        csvText: String,
        targetFields: List<DatabaseObjectField> = emptyList(),
        options: CsvImportOptions = CsvImportOptions(),
    ): ParsedDataSet {
        val normalized = csvText.removePrefix("\uFEFF")
        if (normalized.isBlank()) {
            return ParsedDataSet(columns = emptyList(), rows = emptyList())
        }
        val rawRows = parseCsvRecords(normalized)
        if (rawRows.isEmpty()) {
            return ParsedDataSet(columns = emptyList(), rows = emptyList())
        }
        val header = rawRows.first().map { it.trim() }
        if (header.any { it.isEmpty() }) {
            throw IllegalArgumentException("CSV header contains an empty column name")
        }
        val fieldsByName = targetFields.associateBy { it.name.lowercase() }
        val dataRows = ArrayList<ParsedDataRow>()
        rawRows.drop(1).forEachIndexed { idx, row ->
            val isTrailingBlankLine = row.size == 1 && row[0].isEmpty()
            if (isTrailingBlankLine) return@forEachIndexed
            if (row.size != header.size) {
                throw IllegalArgumentException(
                    "CSV row ${idx + 2} has ${row.size} column(s), expected ${header.size}",
                )
            }
            val map = LinkedHashMap<String, DataValue>(header.size)
            header.forEachIndexed { colIdx, col ->
                val raw = row[colIdx]
                val field = fieldsByName[col.lowercase()]
                map[col] = convertCsvCell(raw, field, options)
            }
            dataRows.add(ParsedDataRow(map))
        }
        return ParsedDataSet(columns = header, rows = dataRows)
    }

    fun parseJsonRecords(
        jsonText: String,
        targetFields: List<DatabaseObjectField> = emptyList(),
    ): ParsedDataSet {
        val trimmed = jsonText.trim()
        if (trimmed.isEmpty()) {
            return ParsedDataSet(columns = emptyList(), rows = emptyList())
        }
        val parsed = JsonCodec.parse(trimmed)
        val rawList: List<*> = when (parsed) {
            is List<*> -> parsed
            is Map<*, *> -> listOf(parsed)
            else -> throw IllegalArgumentException("JSON import expects an array of objects or a single object")
        }
        val columns = LinkedHashSet<String>()
        val fieldsByName = targetFields.associateBy { it.name.lowercase() }
        val rows = ArrayList<ParsedDataRow>(rawList.size)
        for ((idx, item) in rawList.withIndex()) {
            val obj = item as? Map<*, *>
                ?: throw IllegalArgumentException("JSON element at index $idx is not an object")
            val rowValues = LinkedHashMap<String, DataValue>(obj.size)
            for ((k, v) in obj) {
                val key = k?.toString()?.trim().orEmpty()
                if (key.isEmpty()) continue
                columns.add(key)
                val field = fieldsByName[key.lowercase()]
                rowValues[key] = convertJsonValue(v, field)
            }
            rows.add(ParsedDataRow(rowValues))
        }
        return ParsedDataSet(columns = columns.toList(), rows = rows)
    }

    private fun convertCsvCell(
        raw: String?,
        field: DatabaseObjectField?,
        options: CsvImportOptions,
    ): DataValue {
        if (raw == null) return DataValue.Null
        if (options.nullToken != null && raw == options.nullToken) return DataValue.Null
        if (options.emptyStringAsNull && raw.isEmpty()) return DataValue.Null
        if (raw.startsWith(CSV_TEXT_ESCAPE_PREFIX)) {
            return DataValue.Text(raw.substring(CSV_TEXT_ESCAPE_PREFIX.length))
        }
        if (raw.startsWith(CSV_BLOB_PREFIX)) {
            val encoded = raw.substring(CSV_BLOB_PREFIX.length)
            val bytes = runCatching { Base64.getDecoder().decode(encoded) }.getOrNull()
                ?: throw IllegalArgumentException("Invalid base64 BLOB payload in CSV cell")
            return DataValue.Blob(bytes)
        }

        val declaredType = field?.type?.uppercase().orEmpty()
        return when {
            declaredType.contains("INT") -> {
                raw.toLongOrNull()?.let { DataValue.Integer(it) } ?: DataValue.Text(raw)
            }
            declaredType.contains("REAL") ||
                declaredType.contains("FLOA") ||
                declaredType.contains("DOUB") ||
                declaredType.contains("NUM") ||
                declaredType.contains("DEC") -> {
                raw.toLongOrNull()?.let { DataValue.Integer(it) }
                    ?: raw.toDoubleOrNull()?.let { DataValue.Real(it) }
                    ?: DataValue.Text(raw)
            }
            declaredType.contains("BOOL") -> {
                when (raw.lowercase()) {
                    "true", "1" -> DataValue.Integer(1L)
                    "false", "0" -> DataValue.Integer(0L)
                    else -> DataValue.Text(raw)
                }
            }
            declaredType.isEmpty() -> {
                raw.toLongOrNull()?.let { DataValue.Integer(it) }
                    ?: raw.toDoubleOrNull()?.let { DataValue.Real(it) }
                    ?: DataValue.Text(raw)
            }
            else -> DataValue.Text(raw)
        }
    }

    private fun convertJsonValue(
        value: Any?,
        field: DatabaseObjectField?,
    ): DataValue {
        return when (value) {
            null -> DataValue.Null
            is Boolean -> DataValue.BooleanValue(value)
            is Long -> DataValue.Integer(value)
            is Int -> DataValue.Integer(value.toLong())
            is Double -> DataValue.Real(value)
            is Float -> DataValue.Real(value.toDouble())
            is Number -> DataValue.Real(value.toDouble())
            is String -> {
                val declaredType = field?.type?.uppercase().orEmpty()
                if (declaredType.contains("INT")) {
                    value.toLongOrNull()?.let { DataValue.Integer(it) } ?: DataValue.Text(value)
                } else {
                    DataValue.Text(value)
                }
            }
            is List<*> -> DataValue.Text(JsonCodec.stringify(value, pretty = false))
            is Map<*, *> -> {
                if (value[JSON_TYPE_KEY] == JSON_TYPE_BLOB) {
                    val b64 = value["base64"] as? String
                    if (b64 != null) {
                        val bytes = runCatching { Base64.getDecoder().decode(b64) }.getOrNull()
                            ?: throw IllegalArgumentException("Invalid base64 payload in BLOB object")
                        DataValue.Blob(bytes)
                    } else {
                        val size = (value["sizeBytes"] as? Number)?.toLong() ?: 0L
                        DataValue.Text("<BLOB $size B>")
                    }
                } else {
                    DataValue.Text(JsonCodec.stringify(value, pretty = false))
                }
            }
            else -> DataValue.Text(value.toString())
        }
    }

    private fun encodeCsvText(text: String): String {
        return if (text.startsWith(CSV_BLOB_PREFIX) || text.startsWith(CSV_TEXT_ESCAPE_PREFIX)) {
            CSV_TEXT_ESCAPE_PREFIX + text
        } else {
            text
        }
    }

    private fun encodeCsvBlob(cell: CellValue.Blob): String {
        val bytes = cell.bytes ?: return "<BLOB ${cell.sizeBytes} B>"
        return CSV_BLOB_PREFIX + Base64.getEncoder().encodeToString(bytes)
    }

    private fun encodeJsonBlob(cell: CellValue.Blob): Map<String, Any?> {
        val bytes = cell.bytes
        return if (bytes != null) {
            linkedMapOf(
                JSON_TYPE_KEY to JSON_TYPE_BLOB,
                "base64" to Base64.getEncoder().encodeToString(bytes),
            )
        } else {
            linkedMapOf(
                JSON_TYPE_KEY to JSON_TYPE_BLOB,
                "sizeBytes" to cell.sizeBytes,
            )
        }
    }

    private fun appendCsvRow(sb: StringBuilder, values: List<String>) {
        values.forEachIndexed { index, value ->
            if (index > 0) sb.append(',')
            val needsQuoting = value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
            if (!needsQuoting) {
                sb.append(value)
            } else {
                sb.append('"')
                for (ch in value) {
                    if (ch == '"') sb.append("\"\"") else sb.append(ch)
                }
                sb.append('"')
            }
        }
    }

    private fun parseCsvRecords(input: String): List<List<String>> {
        val records = ArrayList<List<String>>()
        var currentRow = ArrayList<String>()
        val field = StringBuilder()
        var inQuotes = false
        var justClosedQuote = false
        var i = 0

        while (i < input.length) {
            val ch = input[i]
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < input.length && input[i + 1] == '"') {
                        field.append('"')
                        i += 2
                        continue
                    } else {
                        inQuotes = false
                        justClosedQuote = true
                    }
                } else {
                    field.append(ch)
                }
            } else {
                if (justClosedQuote && ch != ',' && ch != '\r' && ch != '\n') {
                    throw IllegalArgumentException(
                        "Unexpected character '$ch' after closing quote in CSV row ${records.size + 1}",
                    )
                }
                when (ch) {
                    '"' -> {
                        if (field.isEmpty() && !justClosedQuote) {
                            inQuotes = true
                        } else {
                            throw IllegalArgumentException(
                                "Unexpected quote in unquoted CSV field at row ${records.size + 1}",
                            )
                        }
                    }
                    ',' -> {
                        currentRow.add(field.toString())
                        field.setLength(0)
                        justClosedQuote = false
                    }
                    '\r' -> {
                        currentRow.add(field.toString())
                        field.setLength(0)
                        justClosedQuote = false
                        records.add(currentRow)
                        currentRow = ArrayList()
                        if (i + 1 < input.length && input[i + 1] == '\n') {
                            i++
                        }
                    }
                    '\n' -> {
                        currentRow.add(field.toString())
                        field.setLength(0)
                        justClosedQuote = false
                        records.add(currentRow)
                        currentRow = ArrayList()
                    }
                    else -> field.append(ch)
                }
            }
            i++
        }

        if (inQuotes) {
            throw IllegalArgumentException("Unterminated quoted CSV field at row ${records.size + 1}")
        }

        if (field.isNotEmpty() || currentRow.isNotEmpty() || justClosedQuote) {
            currentRow.add(field.toString())
            records.add(currentRow)
        }
        return records
    }
}
