package com.mysteriouszero.mind.feature.database.data

import com.mysteriouszero.mind.feature.database.domain.ErdPoint
import com.mysteriouszero.mind.feature.database.domain.JsonCodec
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
 * Thread-safe, file-backed persistence for ERD entity positions, keyed by connection ID
 * and stored separately from database schema metadata.
 */
class ErdLayoutRepository(
    private val layoutsDir: File,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val ioMutex = Mutex()

    suspend fun loadPositions(connectionId: String): Map<String, ErdPoint> = withContext(ioDispatcher) {
        ioMutex.withLock {
            val file = fileForConnection(connectionId)
            if (!file.exists()) return@withLock emptyMap()
            runCatching {
                val parsed = JsonCodec.parse(file.readText(Charsets.UTF_8)) as? Map<*, *> ?: return@withLock emptyMap()
                val result = LinkedHashMap<String, ErdPoint>(parsed.size)
                for ((k, v) in parsed) {
                    val entityId = k as? String ?: continue
                    val coords = v as? Map<*, *> ?: continue
                    val x = (coords["x"] as? Number)?.toFloat() ?: continue
                    val y = (coords["y"] as? Number)?.toFloat() ?: continue
                    result[entityId] = ErdPoint(x, y)
                }
                result
            }.getOrDefault(emptyMap())
        }
    }

    suspend fun savePositions(
        connectionId: String,
        positions: Map<String, ErdPoint>,
    ) = withContext(ioDispatcher) {
        ioMutex.withLock {
            if (!layoutsDir.exists()) {
                layoutsDir.mkdirs()
            }
            val payload = LinkedHashMap<String, Any?>(positions.size)
            for ((entityId, pt) in positions) {
                payload[entityId] = linkedMapOf(
                    "x" to pt.x.toDouble(),
                    "y" to pt.y.toDouble(),
                )
            }
            val target = fileForConnection(connectionId)
            val tmp = File(layoutsDir, "${target.name}.tmp")
            tmp.writeText(JsonCodec.stringify(payload, pretty = false), Charsets.UTF_8)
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

    suspend fun clearPositions(connectionId: String) = withContext(ioDispatcher) {
        ioMutex.withLock {
            val file = fileForConnection(connectionId)
            if (file.exists()) {
                file.delete()
            }
        }
    }

    private fun fileForConnection(connectionId: String): File {
        val safeKey = connectionId.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return File(layoutsDir, "$safeKey.json")
    }
}
