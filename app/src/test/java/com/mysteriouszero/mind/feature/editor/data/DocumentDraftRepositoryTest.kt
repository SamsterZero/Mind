package com.mysteriouszero.mind.feature.editor.data

import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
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
}
