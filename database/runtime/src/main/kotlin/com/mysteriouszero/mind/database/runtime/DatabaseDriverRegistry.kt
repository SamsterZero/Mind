package com.mysteriouszero.mind.database.runtime

import com.mysteriouszero.mind.database.api.DatabaseDriver
import com.mysteriouszero.mind.database.api.DatabaseEngine
import java.util.concurrent.ConcurrentHashMap

/**
 * Thread-safe registry of available database drivers keyed by [DatabaseEngine.id].
 */
class DatabaseDriverRegistry {
    private val drivers = ConcurrentHashMap<String, DatabaseDriver>()

    fun register(driver: DatabaseDriver) {
        drivers[driver.engine.id] = driver
    }

    fun get(engineId: String): DatabaseDriver? = drivers[engineId]

    fun registeredEngines(): List<DatabaseEngine> {
        val preferredOrder = mapOf(
            "sqlite" to 0,
            "postgres" to 1,
            "mysql" to 2,
            "mariadb" to 3,
        )
        return drivers.values
            .map { it.engine }
            .sortedWith(compareBy({ preferredOrder[it.id] ?: Int.MAX_VALUE }, { it.displayName }))
    }
}
