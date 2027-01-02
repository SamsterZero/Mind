package com.mysteriouszero.mind.database.common

import com.mysteriouszero.mind.database.api.CreateIndexRequest

data class CreateIndexValidation(
    val indexNameError: String? = null,
    val columnsError: String? = null,
) {
    val isValid: Boolean
        get() = indexNameError == null && columnsError == null
}

/**
 * Pure state holder for the Create Index dialog supporting automatic index naming,
 * manual override tracking, column selection ordering, validation, and SQL preview.
 */
data class CreateIndexFormState(
    val tableName: String,
    val selectedColumns: List<String> = emptyList(),
    val engineId: String = "",
    val indexName: String = CreateIndexSqlBuilder.generateDefaultIndexName(tableName, emptyList(), engineId),
    val isManualName: Boolean = false,
    val isUnique: Boolean = false,
    val filterClause: String = "",
) {
    val validation: CreateIndexValidation
        get() = CreateIndexSqlBuilder.validate(indexName, selectedColumns)

    val canCreate: Boolean
        get() = validation.isValid

    fun toRequest(): CreateIndexRequest = CreateIndexRequest(
        indexName = indexName.trim(),
        tableName = tableName,
        columns = selectedColumns,
        isUnique = isUnique,
        whereClause = filterClause.trim().ifEmpty { null },
    )

    fun previewSql(engineId: String): String =
        CreateIndexSqlBuilder.buildPreviewSql(toRequest(), engineId)

    fun toggleColumn(columnName: String): CreateIndexFormState {
        val updatedColumns = if (columnName in selectedColumns) {
            selectedColumns - columnName
        } else {
            selectedColumns + columnName
        }
        return withUpdatedColumns(updatedColumns)
    }

    fun moveColumnUp(columnName: String): CreateIndexFormState {
        val idx = selectedColumns.indexOf(columnName)
        if (idx <= 0) return this
        val mutable = selectedColumns.toMutableList()
        mutable[idx] = mutable[idx - 1].also { mutable[idx - 1] = mutable[idx] }
        return withUpdatedColumns(mutable)
    }

    fun moveColumnDown(columnName: String): CreateIndexFormState {
        val idx = selectedColumns.indexOf(columnName)
        if (idx < 0 || idx >= selectedColumns.lastIndex) return this
        val mutable = selectedColumns.toMutableList()
        mutable[idx] = mutable[idx + 1].also { mutable[idx + 1] = mutable[idx] }
        return withUpdatedColumns(mutable)
    }

    fun updateIndexName(newValue: String): CreateIndexFormState {
        val autoName = CreateIndexSqlBuilder.generateDefaultIndexName(tableName, selectedColumns, engineId)
        return copy(
            indexName = newValue,
            isManualName = newValue != autoName,
        )
    }

    fun resetToAutoName(): CreateIndexFormState {
        return copy(
            indexName = CreateIndexSqlBuilder.generateDefaultIndexName(tableName, selectedColumns, engineId),
            isManualName = false,
        )
    }

    private fun withUpdatedColumns(updatedColumns: List<String>): CreateIndexFormState {
        val updatedName = if (isManualName) {
            indexName
        } else {
            CreateIndexSqlBuilder.generateDefaultIndexName(tableName, updatedColumns, engineId)
        }
        return copy(
            selectedColumns = updatedColumns,
            indexName = updatedName,
        )
    }
}

object CreateIndexSqlBuilder {
    fun generateDefaultIndexName(
        tableName: String,
        selectedColumns: List<String>,
        engineId: String = "",
    ): String {
        val cleanTable = if (engineId.equals("sqlite", ignoreCase = true)) {
            tableName.trim()
        } else {
            tableName.substringAfterLast('.').trim()
        }
        val cleanCols = selectedColumns.map { it.trim() }.filter { it.isNotEmpty() }
        return if (cleanCols.isEmpty()) {
            "idx_$cleanTable"
        } else {
            "idx_${cleanTable}_${cleanCols.joinToString("_")}"
        }
    }

    fun isValidIndexName(indexName: String): Boolean {
        val trimmed = indexName.trim()
        if (trimmed.isEmpty()) return false
        if (trimmed.any { it.isISOControl() || it == ';' }) return false
        return true
    }

    fun validate(
        indexName: String,
        selectedColumns: List<String>,
    ): CreateIndexValidation {
        val nameError = when {
            indexName.isBlank() -> "Index name is required"
            !isValidIndexName(indexName) -> "Index name contains invalid characters"
            else -> null
        }
        val columnsError = if (selectedColumns.isEmpty()) {
            "Select at least one column"
        } else {
            null
        }
        return CreateIndexValidation(
            indexNameError = nameError,
            columnsError = columnsError,
        )
    }

    fun buildSql(
        request: CreateIndexRequest,
        quoteIdentifier: (String) -> String,
        quoteTableName: (String) -> String = quoteIdentifier,
        supportsIfNotExists: Boolean = true,
        supportsPartialWhere: Boolean = true,
    ): String {
        val idxName = request.indexName.trim()
        val tblName = request.tableName.trim()
        val cols = request.columns.filter { it.isNotEmpty() }
        require(idxName.isNotEmpty()) { "Index name must not be blank." }
        require(tblName.isNotEmpty()) { "Target table must not be blank." }
        require(cols.isNotEmpty()) { "Select at least one column to index." }

        return buildString {
            append("CREATE ")
            if (request.isUnique) append("UNIQUE ")
            append("INDEX ")
            if (request.ifNotExists && supportsIfNotExists) append("IF NOT EXISTS ")
            append(quoteIdentifier(idxName))
            append(" ON ")
            append(quoteTableName(tblName))
            append(" (")
            append(cols.joinToString(", ") { quoteIdentifier(it) })
            append(")")
            val where = request.whereClause?.trim()
            if (supportsPartialWhere && !where.isNullOrEmpty()) {
                append(" WHERE ")
                append(where)
            }
        }
    }

    fun buildPreviewSql(
        request: CreateIndexRequest,
        engineId: String,
    ): String {
        val normalizedEngine = engineId.lowercase()
        val isMysqlFamily = normalizedEngine == "mysql" || normalizedEngine == "mariadb"
        val quoteChar = if (isMysqlFamily) '`' else '"'
        val quoteIdent: (String) -> String = { ident ->
            val escaped = ident.replace(quoteChar.toString(), "$quoteChar$quoteChar")
            "$quoteChar$escaped$quoteChar"
        }
        val quoteTable: (String) -> String = { table ->
            if (normalizedEngine == "sqlite") {
                quoteIdent(table)
            } else {
                table.split('.').joinToString(".") { part -> quoteIdent(part) }
            }
        }
        val supportsIfNotExists = !isMysqlFamily
        val supportsPartialWhere = !isMysqlFamily

        val idxName = request.indexName.trim()
        val tblName = request.tableName.trim().ifEmpty { "<table_name>" }
        val cols = request.columns.filter { it.isNotEmpty() }

        if (idxName.isEmpty() || cols.isEmpty()) {
            val colPlaceholder = if (cols.isEmpty()) {
                "<columns>"
            } else {
                cols.joinToString(", ") { quoteIdent(it) }
            }
            return buildString {
                append("CREATE ")
                if (request.isUnique) append("UNIQUE ")
                append("INDEX ")
                if (request.ifNotExists && supportsIfNotExists) append("IF NOT EXISTS ")
                append(if (idxName.isEmpty()) "<index_name>" else quoteIdent(idxName))
                append(" ON ")
                append(quoteTable(tblName))
                append(" (")
                append(colPlaceholder)
                append(")")
                val where = request.whereClause?.trim()
                if (supportsPartialWhere && !where.isNullOrEmpty()) {
                    append(" WHERE ")
                    append(where)
                }
            }
        }

        return buildSql(
            request = request,
            quoteIdentifier = quoteIdent,
            quoteTableName = quoteTable,
            supportsIfNotExists = supportsIfNotExists,
            supportsPartialWhere = supportsPartialWhere,
        )
    }
}
