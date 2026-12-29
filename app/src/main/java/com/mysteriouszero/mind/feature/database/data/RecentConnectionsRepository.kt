package com.mysteriouszero.mind.feature.database.data

import com.mysteriouszero.mind.feature.database.domain.JsonCodec
import com.mysteriouszero.mind.feature.database.domain.RecentConnection
import com.mysteriouszero.mind.feature.database.domain.cleanDatabaseDisplayName
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Persists user-opened external database connections (SAF URIs + display names),
 * never exposing internal app-private files.
 */
class RecentConnectionsRepository(
    private val storageDir: File,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val maxEntries: Int = 20,
) {
    private val ioMutex = Mutex()
    private val file: File get() = File(storageDir, "recent_connections.json")

    suspend fun load(): List<RecentConnection> = withContext(ioDispatcher) {
        ioMutex.withLock {
            readLocked()
        }
    }

    suspend fun record(connection: RecentConnection): List<RecentConnection> = withContext(ioDispatcher) {
        ioMutex.withLock {
            val current = readLocked().filterNot { it.uriString == connection.uriString }.toMutableList()
            current.add(0, connection)
            val trimmed = if (current.size > maxEntries) current.take(maxEntries) else current
            writeLocked(trimmed)
            trimmed
        }
    }

    suspend fun remove(id: String): List<RecentConnection> = withContext(ioDispatcher) {
        ioMutex.withLock {
            val updated = readLocked().filterNot { it.id == id }
            writeLocked(updated)
            updated
        }
    }

    private fun readLocked(): List<RecentConnection> {
        if (!file.exists()) return emptyList()
        return runCatching {
            val parsed = JsonCodec.parse(file.readText(Charsets.UTF_8)) as? List<*> ?: return emptyList()
            parsed.mapNotNull { item ->
                val map = item as? Map<*, *> ?: return@mapNotNull null
                RecentConnection(
                    id = map["id"] as? String ?: return@mapNotNull null,
                    displayName = cleanDatabaseDisplayName(map["displayName"] as? String ?: return@mapNotNull null),
                    uriString = map["uriString"] as? String ?: return@mapNotNull null,
                    engineId = map["engineId"] as? String ?: "sqlite",
                    lastOpenedMillis = (map["lastOpenedMillis"] as? Number)?.toLong() ?: 0L,
                    isRemote = map["isRemote"] as? Boolean ?: false,
                    host = map["host"] as? String,
                    port = (map["port"] as? Number)?.toInt(),
                    databaseName = map["databaseName"] as? String,
                    username = map["username"] as? String,
                    tlsMode = map["tlsMode"] as? String,
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun writeLocked(entries: List<RecentConnection>) {
        if (!storageDir.exists()) storageDir.mkdirs()
        val payload = entries.map { entry ->
            linkedMapOf<String, Any?>(
                "id" to entry.id,
                "displayName" to entry.displayName,
                "uriString" to entry.uriString,
                "engineId" to entry.engineId,
                "lastOpenedMillis" to entry.lastOpenedMillis,
                "isRemote" to entry.isRemote,
                "host" to entry.host,
                "port" to entry.port,
                "databaseName" to entry.databaseName,
                "username" to entry.username,
                "tlsMode" to entry.tlsMode,
            )
        }
        val tmp = File(storageDir, "${file.name}.tmp")
        tmp.writeText(JsonCodec.stringify(payload, pretty = false), Charsets.UTF_8)
        try {
            Files.move(
                tmp.toPath(),
                file.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(
                tmp.toPath(),
                file.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
            )
        }
    }
}
