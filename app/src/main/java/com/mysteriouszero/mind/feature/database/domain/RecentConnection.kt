package com.mysteriouszero.mind.feature.database.domain

data class RecentConnection(
    val id: String,
    val displayName: String,
    val uriString: String,
    val engineId: String = "sqlite",
    val lastOpenedMillis: Long,
)
