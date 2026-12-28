package com.mysteriouszero.mind.feature.editor.data

import com.mysteriouszero.mind.editor.core.EditorPreferences
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class DocumentDraftRepositoryTest {

    @Test
    fun `returns null when no draft exists`() = runBlocking {
        val tempDir = Files.createTempDirectory("mind_drafts_empty").toFile()
        try {
            val repo = DocumentDraftRepository(tempDir)
            assertNull(repo.loadDraft())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `persists and recovers 1_7MB SQL document and selection`() = runBlocking {
        val tempDir = Files.createTempDirectory("mind_drafts_large").toFile()
        try {
            val repo = DocumentDraftRepository(tempDir)
            val largeSql = buildString(1_800_000) {
                for (i in 1..30_000) {
                    append("SELECT id, name FROM users WHERE id = ")
                    append(i)
                    append(" AND active = 1;\n")
                }
            }
            val expected = DraftDocument(
                text = largeSql,
                selectionStart = 12345,
                selectionEnd = 12360,
            )

            repo.saveDraft(expected)

            // Simulate new process creating a fresh repository instance pointing at the same directory
            val recovered = DocumentDraftRepository(tempDir).loadDraft()
            assertNotNull(recovered)
            assertEquals(expected.text, recovered!!.text)
            assertEquals(expected.selectionStart, recovered.selectionStart)
            assertEquals(expected.selectionEnd, recovered.selectionEnd)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `concurrent draft and preference writes do not corrupt files or leave tmp artifacts`() = runBlocking {
        val tempDir = Files.createTempDirectory("mind_drafts_concurrent").toFile()
        try {
            val repo = DocumentDraftRepository(tempDir, ioDispatcher = Dispatchers.IO)
            val jobs = (1..20).map { i ->
                async {
                    repo.saveDraft(
                        DraftDocument(
                            text = "SELECT $i FROM items;",
                            selectionStart = i,
                            selectionEnd = i,
                        ),
                    )
                    repo.savePreferences(EditorPreferences(tabSize = (i % 8) + 1))
                }
            }
            jobs.awaitAll()

            val loaded = repo.loadDraft()
            assertNotNull(loaded)
            assertFalse(loaded!!.text.isBlank())
            val tmpFiles = tempDir.listFiles()?.filter { it.name.endsWith(".tmp") }.orEmpty()
            assertEquals(emptyList<Any>(), tmpFiles)
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
