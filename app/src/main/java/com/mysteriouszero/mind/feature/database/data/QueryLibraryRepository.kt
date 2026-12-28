package com.mysteriouszero.mind.feature.database.data

import com.mysteriouszero.mind.feature.database.domain.JsonCodec
import com.mysteriouszero.mind.feature.database.domain.QueryHistoryEntry
import com.mysteriouszero.mind.feature.database.domain.SavedQuery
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
 * Thread-safe, file-backed persistence for query execution history and saved queries.
 */
class QueryLibraryRepository(
    private val libraryDir: File,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val maxHistoryEntries: Int = 200,
) {
    private val ioMutex = Mutex()
    private val historyFile: File get() = File(libraryDir, "query_history.json")
    private val savedFile: File get() = File(libraryDir, "saved_queries.json")

    suspend fun loadHistory(): List<QueryHistoryEntry> = withContext(ioDispatcher) {
        ioMutex.withLock {
            readHistoryLocked()
        }
    }

    suspend fun recordHistory(entry: QueryHistoryEntry): List<QueryHistoryEntry> = withContext(ioDispatcher) {
        ioMutex.withLock {
            val current = readHistoryLocked().toMutableList()
            val latest = current.firstOrNull()
            if (latest != null &&
                latest.sql.trim() == entry.sql.trim() &&
                latest.connectionId == entry.connectionId
            ) {
                current[0] = entry
            } else {
                current.add(0, entry)
            }
            val trimmed = if (current.size > maxHistoryEntries) {
                current.take(maxHistoryEntries)
            } else {
                current
            }
            writeHistoryLocked(trimmed)
            trimmed
        }
    }

    suspend fun deleteHistoryEntry(id: String): List<QueryHistoryEntry> = withContext(ioDispatcher) {
        ioMutex.withLock {
            val updated = readHistoryLocked().filterNot { it.id == id }
            writeHistoryLocked(updated)
            updated
        }
    }

    suspend fun clearHistory(): List<QueryHistoryEntry> = withContext(ioDispatcher) {
        ioMutex.withLock {
            writeHistoryLocked(emptyList())
            emptyList()
        }
    }

    suspend fun loadSavedQueries(): List<SavedQuery> = withContext(ioDispatcher) {
        ioMutex.withLock {
            readSavedLocked()
        }
    }

    suspend fun saveQuery(query: SavedQuery): List<SavedQuery> = withContext(ioDispatcher) {
        ioMutex.withLock {
            val current = readSavedLocked().toMutableList()
            val existingIndex = current.indexOfFirst { it.id == query.id }
            if (existingIndex >= 0) {
                current[existingIndex] = query
            } else {
                current.add(0, query)
            }
            val sorted = current.sortedByDescending { it.updatedAtMillis }
            writeSavedLocked(sorted)
            sorted
        }
    }

    suspend fun deleteSavedQuery(id: String): List<SavedQuery> = withContext(ioDispatcher) {
        ioMutex.withLock {
            val updated = readSavedLocked().filterNot { it.id == id }
            writeSavedLocked(updated)
            updated
        }
    }

    private fun readHistoryLocked(): List<QueryHistoryEntry> {
        if (!historyFile.exists()) return emptyList()
        return runCatching {
            val parsed = JsonCodec.parse(historyFile.readText(Charsets.UTF_8)) as? List<*> ?: return emptyList()
            parsed.mapNotNull { item ->
                val map = item as? Map<*, *> ?: return@mapNotNull null
                QueryHistoryEntry(
                    id = map["id"] as? String ?: return@mapNotNull null,
                    sql = map["sql"] as? String ?: return@mapNotNull null,
                    connectionId = map["connectionId"] as? String ?: "",
                    connectionName = map["connectionName"] as? String ?: "",
                    engineId = map["engineId"] as? String ?: "sqlite",
                    executedAtMillis = (map["executedAtMillis"] as? Number)?.toLong() ?: 0L,
                    durationMs = (map["durationMs"] as? Number)?.toLong() ?: 0L,
                    succeeded = map["succeeded"] as? Boolean ?: true,
                    summaryText = map["summaryText"] as? String ?: "",
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun writeHistoryLocked(entries: List<QueryHistoryEntry>) {
        ensureDir()
        val payload = entries.map { entry ->
            linkedMapOf<String, Any?>(
                "id" to entry.id,
                "sql" to entry.sql,
                "connectionId" to entry.connectionId,
                "connectionName" to entry.connectionName,
                "engineId" to entry.engineId,
                "executedAtMillis" to entry.executedAtMillis,
                "durationMs" to entry.durationMs,
                "succeeded" to entry.succeeded,
                "summaryText" to entry.summaryText,
            )
        }
        writeAtomically(
            target = historyFile,
            tmp = File(libraryDir, "query_history.json.tmp"),
            content = JsonCodec.stringify(payload, pretty = false),
        )
    }

    private fun readSavedLocked(): List<SavedQuery> {
        if (!savedFile.exists()) return emptyList()
        return runCatching {
            val parsed = JsonCodec.parse(savedFile.readText(Charsets.UTF_8)) as? List<*> ?: return emptyList()
            parsed.mapNotNull { item ->
                val map = item as? Map<*, *> ?: return@mapNotNull null
                SavedQuery(
                    id = map["id"] as? String ?: return@mapNotNull null,
                    title = map["title"] as? String ?: return@mapNotNull null,
                    sql = map["sql"] as? String ?: return@mapNotNull null,
                    engineId = map["engineId"] as? String ?: "sqlite",
                    connectionId = map["connectionId"] as? String,
                    createdAtMillis = (map["createdAtMillis"] as? Number)?.toLong() ?: 0L,
                    updatedAtMillis = (map["updatedAtMillis"] as? Number)?.toLong() ?: 0L,
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun writeSavedLocked(queries: List<SavedQuery>) {
        ensureDir()
        val payload = queries.map { query ->
            linkedMapOf<String, Any?>(
                "id" to query.id,
                "title" to query.title,
                "sql" to query.sql,
                "engineId" to query.engineId,
                "connectionId" to query.connectionId,
                "createdAtMillis" to query.createdAtMillis,
                "updatedAtMillis" to query.updatedAtMillis,
            )
        }
        writeAtomically(
            target = savedFile,
            tmp = File(libraryDir, "saved_queries.json.tmp"),
            content = JsonCodec.stringify(payload, pretty = false),
        )
    }

    private fun ensureDir() {
        if (!libraryDir.exists()) {
            libraryDir.mkdirs()
        }
    }

    private fun writeAtomically(target: File, tmp: File, content: String) {
        tmp.writeText(content, Charsets.UTF_8)
        try {
            Files.move(
                tmp.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(
                tmp.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
            )
        }
    }
}
