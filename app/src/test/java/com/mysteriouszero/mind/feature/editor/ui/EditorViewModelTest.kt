package com.mysteriouszero.mind.feature.editor.ui

import androidx.compose.ui.text.TextRange
import com.mysteriouszero.mind.editor.core.EditorPreferences
import com.mysteriouszero.mind.feature.editor.data.DocumentDraftRepository
import java.io.File
import java.nio.file.Files
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorViewModelTest {

    private class PausedDispatcher : CoroutineDispatcher() {
        private val queue = ArrayDeque<Runnable>()
        override fun dispatch(context: CoroutineContext, block: Runnable) {
            queue.addLast(block)
        }

        fun runAll() {
            while (queue.isNotEmpty()) {
                queue.removeFirst().run()
            }
        }
    }

    @Test
    fun `editing commands use latest textFieldState even when background highlighter is lagging`() {
        val tempDir = Files.createTempDirectory("mind_vm_stale").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val repo = DocumentDraftRepository(tempDir, ioDispatcher = Dispatchers.Unconfined)
            val pausedHighlightDispatcher = PausedDispatcher()
            val session = EditorSession(
                draftRepository = repo,
                defaultDispatcher = pausedHighlightDispatcher,
                ioDispatcher = Dispatchers.Unconfined,
                scope = scope,
            )

            session.textFieldState.edit {
                replace(0, length, "    SELECT 1;\n    FROM users;")
                selection = TextRange(0, length)
            }

            // Highlight snapshot is still stale (Empty), yet comment/indent/find must use latest text
            session.toggleLineComment()
            assertEquals("    -- SELECT 1;\n    -- FROM users;", session.textFieldState.text.toString())

            session.toggleLineComment()
            assertEquals("    SELECT 1;\n    FROM users;", session.textFieldState.text.toString())

            session.openFind(showReplace = true)
            session.updateFindQuery("users")
            session.updateReplaceQuery("accounts")
            session.replaceCurrent()
            assertEquals("    SELECT 1;\n    FROM accounts;", session.textFieldState.text.toString())
        } finally {
            scope.cancel()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `preferences persist and reload across session recreation`() {
        val tempDir = Files.createTempDirectory("mind_vm_prefs").toFile()
        val scope1 = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val scope2 = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val repo = DocumentDraftRepository(tempDir, ioDispatcher = Dispatchers.Unconfined)
            val s1 = EditorSession(
                draftRepository = repo,
                defaultDispatcher = Dispatchers.Unconfined,
                ioDispatcher = Dispatchers.Unconfined,
                scope = scope1,
            )
            val customPrefs = EditorPreferences(tabSize = 2, useSpaces = false, autoIndent = false, autoClosePairs = false)
            s1.updatePreferences(customPrefs)

            val s2 = EditorSession(
                draftRepository = repo,
                defaultDispatcher = Dispatchers.Unconfined,
                ioDispatcher = Dispatchers.Unconfined,
                scope = scope2,
            )
            assertEquals(customPrefs, s2.preferences.value)
        } finally {
            scope1.cancel()
            scope2.cancel()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `5k benchmark buffer is isolated and preserves user active document`() {
        val tempDir = Files.createTempDirectory("mind_vm_bench").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val repo = DocumentDraftRepository(tempDir, ioDispatcher = Dispatchers.Unconfined)
            val session = EditorSession(
                draftRepository = repo,
                defaultDispatcher = Dispatchers.Unconfined,
                ioDispatcher = Dispatchers.Unconfined,
                scope = scope,
            )
            session.textFieldState.edit {
                replace(0, length, "SELECT 'keep me';")
            }

            session.toggleBenchmark5kLines()
            val bench = session.benchmarkTextFieldState.value
            assertTrue(bench != null && bench.text.length > 100_000)
            assertEquals("SELECT 'keep me';", session.textFieldState.text.toString())

            session.toggleBenchmark5kLines()
            assertEquals(null, session.benchmarkTextFieldState.value)
            assertEquals("SELECT 'keep me';", session.textFieldState.text.toString())
        } finally {
            scope.cancel()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `isRestoring blocks edits until initial draft restoration completes`() {
        val tempDir = Files.createTempDirectory("mind_vm_restore_race").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val seedRepo = DocumentDraftRepository(tempDir, ioDispatcher = Dispatchers.Unconfined)
            kotlinx.coroutines.runBlocking {
                seedRepo.saveDraft(
                    com.mysteriouszero.mind.feature.editor.data.DraftDocument(
                        text = "SELECT 'restored';",
                        selectionStart = 7,
                        selectionEnd = 17,
                    ),
                )
            }

            val pausedIo = PausedDispatcher()
            val repo = DocumentDraftRepository(tempDir, ioDispatcher = pausedIo)
            val session = EditorSession(
                draftRepository = repo,
                defaultDispatcher = Dispatchers.Unconfined,
                ioDispatcher = pausedIo,
                scope = scope,
            )

            assertTrue(session.isRestoring.value)
            val beforeText = session.textFieldState.text.toString()
            // Commands invoked while restoring must be ignored so restoration isn't raced
            session.toggleLineComment()
            assertEquals(beforeText, session.textFieldState.text.toString())

            pausedIo.runAll()
            assertTrue(!session.isRestoring.value)
            assertEquals("SELECT 'restored';", session.textFieldState.text.toString())
            assertEquals(TextRange(7, 17), session.textFieldState.selection)
        } finally {
            scope.cancel()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `cursor selection changes persist and restore without text edits`() {
        val tempDir = Files.createTempDirectory("mind_vm_sel_persist").toFile()
        val scope1 = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val scope2 = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val repo = DocumentDraftRepository(tempDir, ioDispatcher = Dispatchers.Unconfined)
            val s1 = EditorSession(
                draftRepository = repo,
                defaultDispatcher = Dispatchers.Unconfined,
                ioDispatcher = Dispatchers.Unconfined,
                scope = scope1,
            )
            s1.textFieldState.edit {
                replace(0, length, "SELECT id, name FROM users;")
                selection = TextRange(7, 9)
            }
            s1.flushDraft()

            // Move selection without changing text
            s1.textFieldState.edit {
                selection = TextRange(11, 15)
            }
            s1.flushDraft()

            val s2 = EditorSession(
                draftRepository = repo,
                defaultDispatcher = Dispatchers.Unconfined,
                ioDispatcher = Dispatchers.Unconfined,
                scope = scope2,
            )
            assertEquals("SELECT id, name FROM users;", s2.textFieldState.text.toString())
            assertEquals(TextRange(11, 15), s2.textFieldState.selection)
        } finally {
            scope1.cancel()
            scope2.cancel()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `search navigation wraparound and replaceCurrent work with SQL comments and strings`() {
        val tempDir = Files.createTempDirectory("mind_vm_search").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val repo = DocumentDraftRepository(tempDir, ioDispatcher = Dispatchers.Unconfined)
            val session = EditorSession(
                draftRepository = repo,
                defaultDispatcher = Dispatchers.Unconfined,
                ioDispatcher = Dispatchers.Unconfined,
                scope = scope,
            )
            session.textFieldState.edit {
                replace(0, length, "-- select\nSELECT 'select' FROM t;")
                selection = TextRange(0)
            }
            session.openFind(showReplace = true)
            session.updateFindQuery("select")

            session.findNext()
            assertEquals(TextRange(3, 9), session.textFieldState.selection)
            session.findNext()
            assertEquals(TextRange(10, 16), session.textFieldState.selection)
            session.findNext()
            assertEquals(TextRange(18, 24), session.textFieldState.selection)
            // Wrap around to first match
            session.findNext()
            assertEquals(TextRange(3, 9), session.textFieldState.selection)
            // Previous wraps back to last match
            session.findPrevious()
            assertEquals(TextRange(18, 24), session.textFieldState.selection)

            session.updateReplaceQuery("PICK")
            session.replaceCurrent()
            assertEquals("-- select\nSELECT 'PICK' FROM t;", session.textFieldState.text.toString())
        } finally {
            scope.cancel()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `multi-tab create rename dirty tracking unsaved close protection and recovery`() {
        val tempDir = Files.createTempDirectory("mind_vm_tabs").toFile()
        val scope1 = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val scope2 = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val repo = DocumentDraftRepository(tempDir, ioDispatcher = Dispatchers.Unconfined)
            val s1 = EditorSession(
                draftRepository = repo,
                defaultDispatcher = Dispatchers.Unconfined,
                ioDispatcher = Dispatchers.Unconfined,
                scope = scope1,
            )

            val tab2Id = s1.createTab(title = "scratch.sql", initialText = "SELECT 42;")
            assertEquals(2, s1.tabs.value.size)
            assertEquals(tab2Id, s1.activeTabId.value)
            assertEquals(false, s1.tabs.value.first { it.id == tab2Id }.isDirty)

            // Editing marks tab dirty
            s1.textFieldState.edit {
                replace(0, length, "SELECT 99;")
            }
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
            assertTrue(s1.tabs.value.first { it.id == tab2Id }.isDirty)

            // Requesting close on dirty tab sets pendingCloseTabId instead of closing immediately
            s1.requestCloseTab(tab2Id)
            assertEquals(tab2Id, s1.pendingCloseTabId.value)
            assertEquals(2, s1.tabs.value.size)

            s1.dismissCloseTabPrompt()
            assertEquals(null, s1.pendingCloseTabId.value)

            s1.renameTab(tab2Id, "answer.sql")
            assertEquals("answer.sql", s1.tabs.value.first { it.id == tab2Id }.title)
            s1.flushDraft()

            // Recreate session and verify tabs & dirty state recover
            val s2 = EditorSession(
                draftRepository = repo,
                defaultDispatcher = Dispatchers.Unconfined,
                ioDispatcher = Dispatchers.Unconfined,
                scope = scope2,
            )
            assertEquals(2, s2.tabs.value.size)
            assertEquals(tab2Id, s2.activeTabId.value)
            assertEquals("answer.sql", s2.tabs.value[1].title)
            assertEquals("SELECT 99;", s2.textFieldState.text.toString())
            assertTrue(s2.tabs.value[1].isDirty)

            // Save marks clean and allows immediate close
            s2.saveTab(tab2Id)
            assertEquals(false, s2.tabs.value[1].isDirty)
            s2.requestCloseTab(tab2Id)
            assertEquals(null, s2.pendingCloseTabId.value)
            assertEquals(1, s2.tabs.value.size)
        } finally {
            scope1.cancel()
            scope2.cancel()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `default tab names are Query1 Query2 and reuse lowest deleted number`() {
        val tempDir = Files.createTempDirectory("mind_vm_tab_names").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val repo = DocumentDraftRepository(tempDir, ioDispatcher = Dispatchers.Unconfined)
            val session = EditorSession(
                draftRepository = repo,
                defaultDispatcher = Dispatchers.Unconfined,
                ioDispatcher = Dispatchers.Unconfined,
                scope = scope,
            )

            assertEquals(listOf("Query1"), session.tabs.value.map { it.title })

            val q2Id = session.createTab()
            assertEquals(listOf("Query1", "Query2"), session.tabs.value.map { it.title })

            // Delete Query2 and add new -> should be Query2, not Query3
            session.requestCloseTab(q2Id)
            val reusedQ2Id = session.createTab()
            assertEquals(listOf("Query1", "Query2"), session.tabs.value.map { it.title })

            // Adding another while Query1 and Query2 exist -> Query3
            session.createTab()
            assertEquals(listOf("Query1", "Query2", "Query3"), session.tabs.value.map { it.title })

            // Deleting Query2 in the middle and adding new -> reuses Query2
            session.requestCloseTab(reusedQ2Id)
            session.createTab()
            assertEquals(listOf("Query1", "Query3", "Query2"), session.tabs.value.map { it.title })
        } finally {
            scope.cancel()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `pasting large multi-table SQL script preserves full content and special characters`() {
        val tempDir = Files.createTempDirectory("mind-paste-test").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val repo = DocumentDraftRepository(tempDir, ioDispatcher = Dispatchers.Unconfined)
            val session = EditorSession(
                draftRepository = repo,
                defaultDispatcher = Dispatchers.Unconfined,
                ioDispatcher = Dispatchers.Unconfined,
                scope = scope,
            )

            val largeScript = buildString {
                appendLine("-- Multi-table schema & bulk inserts")
                appendLine("CREATE TABLE departments (id INTEGER PRIMARY KEY, name TEXT NOT NULL);")
                appendLine("CREATE TABLE employees (")
                appendLine("    id INTEGER PRIMARY KEY,")
                appendLine("    dept_id INTEGER REFERENCES departments(id),")
                appendLine("    note TEXT")
                appendLine(");")
                for (i in 1..1000) {
                    appendLine("INSERT INTO employees (id, dept_id, note) VALUES ($i, ${(i % 5) + 1}, 'Row #$i — O''Brien''s \"test\" \\n');")
                }
            }

            val state = session.activeState
            state.edit {
                replace(0, length, largeScript)
                selection = androidx.compose.ui.text.TextRange(length)
            }
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()

            assertEquals(largeScript.length, state.text.length)
            assertEquals(largeScript, state.text.toString())
            assertEquals(true, session.tabs.value.first().isDirty)
        } finally {
            scope.cancel()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `early beautify update does not discard saved uglify preserveComments during restore`() {
        val tempDir = Files.createTempDirectory("mind-fmt-race").toFile()
        val ioDispatcher = PausedDispatcher()
        val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
        try {
            val draftRepo = DocumentDraftRepository(tempDir, ioDispatcher = ioDispatcher)
            val fmtStore = com.mysteriouszero.mind.feature.editor.data.SqlFormattingPreferencesStore(
                File(tempDir, "fmt.json"),
                ioDispatcher = Dispatchers.Unconfined,
            )
            kotlinx.coroutines.runBlocking {
                fmtStore.save(
                    com.mysteriouszero.mind.feature.editor.data.SqlFormattingSettings(
                        beautify = com.mysteriouszero.mind.feature.editor.language.SqlBeautifyOptions(tabSize = 4),
                        uglify = com.mysteriouszero.mind.feature.editor.language.SqlUglifyOptions(preserveComments = false),
                    ),
                )
            }

            val session = EditorSession(
                draftRepository = draftRepo,
                formattingPreferencesStore = fmtStore,
                defaultDispatcher = ioDispatcher,
                ioDispatcher = ioDispatcher,
                scope = scope,
            )
            // Update only beautifyOptions before restoreDraftAndPreferences() runs
            session.updateBeautifyOptions(com.mysteriouszero.mind.feature.editor.language.SqlBeautifyOptions(tabSize = 2))
            ioDispatcher.runAll()

            assertEquals(2, session.beautifyOptions.value.tabSize)
            assertEquals(false, session.uglifyOptions.value.preserveComments)
        } finally {
            scope.cancel()
            tempDir.deleteRecursively()
        }
    }
}
