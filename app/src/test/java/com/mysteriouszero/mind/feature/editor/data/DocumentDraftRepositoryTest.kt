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

    @Test
    fun `persists and recovers multiple workspace tabs and active tab id`() = runBlocking {
        val tempDir = Files.createTempDirectory("mind_drafts_tabs").toFile()
        try {
            val repo = DocumentDraftRepository(tempDir)
            val state = WorkspaceTabsState(
                tabs = listOf(
                    PersistedTab(
                        id = "tab_1",
                        title = "users.sql",
                        text = "SELECT * FROM users;",
                        selectionStart = 7,
                        selectionEnd = 8,
                        isDirty = false,
                    ),
                    PersistedTab(
                        id = "tab_2",
                        title = "orders.sql",
                        text = "SELECT count(*) FROM orders;",
                        selectionStart = 0,
                        selectionEnd = 6,
                        isDirty = true,
                    ),
                ),
                activeTabId = "tab_2",
            )
            repo.saveWorkspaceTabs(state)

            val loaded = DocumentDraftRepository(tempDir).loadWorkspaceTabs()
            assertNotNull(loaded)
            assertEquals("tab_2", loaded!!.activeTabId)
            assertEquals(2, loaded.tabs.size)
            assertEquals("users.sql", loaded.tabs[0].title)
            assertFalse(loaded.tabs[0].isDirty)
            assertEquals("orders.sql", loaded.tabs[1].title)
            assertEquals("SELECT count(*) FROM orders;", loaded.tabs[1].text)
            assertEquals(0, loaded.tabs[1].selectionStart)
            assertEquals(6, loaded.tabs[1].selectionEnd)
            assertEquals(true, loaded.tabs[1].isDirty)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `migrates persisted legacy query_N sql titles to QueryN`() = runBlocking {
        val tempDir = Files.createTempDirectory("mind_drafts_legacy_titles").toFile()
        try {
            val repo = DocumentDraftRepository(tempDir)
            repo.saveWorkspaceTabs(
                WorkspaceTabsState(
                    tabs = listOf(
                        PersistedTab(id = "tab_1", title = "query_1.sql", text = "SELECT 1;"),
                        PersistedTab(id = "tab_2", title = "query_2.sql", text = "SELECT 2;"),
                        PersistedTab(id = "tab_3", title = "custom_notes.sql", text = "SELECT 3;"),
                    ),
                    activeTabId = "tab_1",
                ),
            )

            val loaded = repo.loadWorkspaceTabs()
            assertNotNull(loaded)
            assertEquals(listOf("Query1", "Query2", "custom_notes.sql"), loaded!!.tabs.map { it.title })
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
