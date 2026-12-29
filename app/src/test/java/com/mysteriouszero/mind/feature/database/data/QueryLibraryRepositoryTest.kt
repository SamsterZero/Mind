package com.mysteriouszero.mind.feature.database.data

import com.mysteriouszero.mind.feature.database.domain.QueryHistoryEntry
import com.mysteriouszero.mind.feature.database.domain.SavedQuery
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QueryLibraryRepositoryTest {

    @Test
    fun `history deduplicates consecutive identical sql and enforces cap`() = runBlocking {
        val dir = Files.createTempDirectory("mind-qlib-test").toFile()
        try {
            val repo = QueryLibraryRepository(dir, maxHistoryEntries = 3)
            repo.recordHistory(entry("1", "SELECT 1;", 100L))
            repo.recordHistory(entry("2", "SELECT 1;", 200L))
            assertEquals(1, repo.loadHistory().size)
            assertEquals("2", repo.loadHistory().first().id)

            repo.recordHistory(entry("3", "SELECT 2;", 300L))
            repo.recordHistory(entry("4", "SELECT 3;", 400L))
            repo.recordHistory(entry("5", "SELECT 4;", 500L))

            val loaded = repo.loadHistory()
            assertEquals(3, loaded.size)
            assertEquals(listOf("5", "4", "3"), loaded.map { it.id })

            repo.deleteHistoryEntry("4")
            assertEquals(listOf("5", "3"), repo.loadHistory().map { it.id })

            repo.clearHistory()
            assertTrue(repo.loadHistory().isEmpty())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `saved queries persist upsert and delete`() = runBlocking {
        val dir = Files.createTempDirectory("mind-saved-test").toFile()
        try {
            val repo = QueryLibraryRepository(dir)
            val q1 = SavedQuery("q1", "Users", "SELECT * FROM users;", "sqlite", "db1", 100L, 100L)
            val q2 = SavedQuery("q2", "Orders", "SELECT * FROM orders;", "sqlite", null, 200L, 200L)
            repo.saveQuery(q1)
            repo.saveQuery(q2)

            val loaded = repo.loadSavedQueries()
            assertEquals(listOf("q2", "q1"), loaded.map { it.id })

            repo.saveQuery(q1.copy(title = "All Users", updatedAtMillis = 300L))
            val updated = repo.loadSavedQueries()
            assertEquals("q1", updated.first().id)
            assertEquals("All Users", updated.first().title)

            repo.deleteSavedQuery("q2")
            assertEquals(listOf("q1"), repo.loadSavedQueries().map { it.id })
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun entry(id: String, sql: String, ts: Long) = QueryHistoryEntry(
        id = id,
        sql = sql,
        connectionId = "db1",
        connectionName = "test.db",
        engineId = "sqlite",
        executedAtMillis = ts,
        durationMs = 5L,
        succeeded = true,
        summaryText = "1 row(s)",
    )
}
