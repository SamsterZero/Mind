package com.mysteriouszero.mind.feature.database.domain

data class QueryHistoryEntry(
    val id: String,
    val sql: String,
    val connectionId: String,
    val connectionName: String,
    val engineId: String,
    val executedAtMillis: Long,
    val durationMs: Long,
    val succeeded: Boolean,
    val summaryText: String,
)

data class SavedQuery(
    val id: String,
    val title: String,
    val sql: String,
    val engineId: String,
    val connectionId: String? = null,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
)
