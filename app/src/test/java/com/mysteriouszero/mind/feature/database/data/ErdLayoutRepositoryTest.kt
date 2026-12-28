package com.mysteriouszero.mind.feature.database.data

import com.mysteriouszero.mind.feature.database.domain.ErdPoint
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ErdLayoutRepositoryTest {

    @Test
    fun `saves loads and clears entity positions per connection`() = runBlocking {
        val dir = Files.createTempDirectory("mind-erd-layout-test").toFile()
        try {
            val repo = ErdLayoutRepository(dir)
            val positions = mapOf(
                "TABLE:users" to ErdPoint(120f, 240f),
                "TABLE:orders" to ErdPoint(420f, 240f),
            )
            repo.savePositions("db_1", positions)
            val loaded = repo.loadPositions("db_1")
            assertEquals(positions, loaded)

            assertTrue(repo.loadPositions("other_db").isEmpty())

            repo.clearPositions("db_1")
            assertTrue(repo.loadPositions("db_1").isEmpty())
        } finally {
            dir.deleteRecursively()
        }
    }
}
