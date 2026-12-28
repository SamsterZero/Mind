package com.mysteriouszero.mind.feature.database.data

import com.mysteriouszero.mind.feature.database.domain.CellValue
import com.mysteriouszero.mind.feature.database.domain.DataValue
import com.mysteriouszero.mind.feature.database.domain.DatabaseObjectField
import com.mysteriouszero.mind.feature.database.domain.SqlParameterValue

/**
 * Resolves safe SQLite row identity for browsing, updating, and deleting rows without
 * colliding with user-defined columns that shadow `rowid`, `_rowid_`, or `oid`.
 */
internal object SqliteRowIdentity {

    private val ROWID_ALIASES = listOf("rowid", "_rowid_", "oid")

    fun selectUnshadowedRowIdAlias(fields: List<DatabaseObjectField>): String? =
        ROWID_ALIASES.firstOrNull { alias ->
            fields.none { it.name.equals(alias, ignoreCase = true) }
        }

    fun quoteIdentifier(name: String): String =
        "\"${name.replace("\"", "\"\"")}\""

    fun buildPrimaryKeyWhereClause(
        pkColumns: Map<String, CellValue>,
    ): Pair<String, List<SqlParameterValue>> {
        require(pkColumns.isNotEmpty()) { "Primary key columns must not be empty." }
        val clauses = ArrayList<String>(pkColumns.size)
        val args = ArrayList<SqlParameterValue>(pkColumns.size)
        for ((colName, value) in pkColumns) {
            val quoted = quoteIdentifier(colName)
            when (value) {
                CellValue.Null -> clauses.add("$quoted IS NULL")
                is CellValue.Integer -> {
                    clauses.add("$quoted = ?")
                    args.add(SqlParameterValue.Integer(value.value))
                }
                is CellValue.Real -> {
                    clauses.add("$quoted = ?")
                    args.add(SqlParameterValue.Real(value.value))
                }
                is CellValue.Text -> {
                    clauses.add("$quoted = ?")
                    args.add(SqlParameterValue.Text(value.value))
                }
                is CellValue.Blob -> throw IllegalArgumentException(
                    "BLOB primary key column '$colName' is not supported for row mutation.",
                )
            }
        }
        return clauses.joinToString(" AND ") to args
    }

    fun toSqlParameterValue(value: DataValue): SqlParameterValue = when (value) {
        DataValue.Null -> SqlParameterValue.Null
        is DataValue.BooleanValue -> SqlParameterValue.Integer(if (value.value) 1L else 0L)
        is DataValue.Integer -> SqlParameterValue.Integer(value.value)
        is DataValue.Real -> SqlParameterValue.Real(value.value)
        is DataValue.Text -> SqlParameterValue.Text(value.value)
        is DataValue.Blob -> SqlParameterValue.Blob(value.value)
        DataValue.Missing -> throw IllegalArgumentException("Missing values must be omitted before binding.")
        is DataValue.ArrayValue, is DataValue.DocumentValue ->
            throw IllegalArgumentException("Nested array/document values are not supported by SQLite.")
    }
}
