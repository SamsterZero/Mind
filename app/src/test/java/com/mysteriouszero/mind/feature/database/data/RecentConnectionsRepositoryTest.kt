package com.mysteriouszero.mind.feature.database.data

import com.mysteriouszero.mind.feature.database.domain.RecentConnection
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecentConnectionsRepositoryTest {

    @Test
    fun `record deduplicates by uri and orders newest first`() = runBlocking {
        val dir = Files.createTempDirectory("mind-recent-conn-test").toFile()
        try {
            val repo = RecentConnectionsRepository(dir, maxEntries = 5)
            repo.record(RecentConnection("1", "sales.db", "content://docs/1", "sqlite", 100L))
            repo.record(RecentConnection("2", "orders.db", "content://docs/2", "sqlite", 200L))
            repo.record(RecentConnection("3", "sales.db", "content://docs/1", "sqlite", 300L))

            val loaded = repo.load()
            assertEquals(listOf("3", "2"), loaded.map { it.id })

            repo.remove("3")
            assertEquals(listOf("2"), repo.load().map { it.id })

            repo.remove("2")
            assertTrue(repo.load().isEmpty())
        } finally {
            dir.deleteRecursively()
        }
    }
}
