package com.mysteriouszero.mind.feature.database.domain

data class RecentConnection(
    val id: String,
    val displayName: String,
    val uriString: String,
    val engineId: String = "sqlite",
    val lastOpenedMillis: Long,
    val isRemote: Boolean = false,
    val host: String? = null,
    val port: Int? = null,
    val databaseName: String? = null,
    val username: String? = null,
    val tlsMode: String? = null,
)
