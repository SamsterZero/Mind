package com.mysteriouszero.mind.database.runtime

import com.mysteriouszero.mind.database.api.DatabaseDriver
import com.mysteriouszero.mind.database.api.DatabaseEngine
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Thread-safe registry of available database drivers keyed by [DatabaseEngine.id].
 * Preserves driver registration order without hardcoding engine IDs.
 */
class DatabaseDriverRegistry {
    private data class Entry(
        val order: Int,
        val driver: DatabaseDriver,
    )

    private val drivers = ConcurrentHashMap<String, Entry>()
    private val nextOrder = AtomicInteger(0)

    fun register(driver: DatabaseDriver) {
        drivers.compute(driver.engine.id) { _, existing ->
            Entry(order = existing?.order ?: nextOrder.getAndIncrement(), driver = driver)
        }
    }

    fun get(engineId: String): DatabaseDriver? = drivers[engineId]?.driver

    fun registeredEngines(): List<DatabaseEngine> =
        drivers.values
            .sortedBy { it.order }
            .map { it.driver.engine }
}
