package com.mysteriouszero.mind.feature.editor.ui

import androidx.compose.ui.text.TextRange
import com.mysteriouszero.mind.editor.core.EditorPreferences
import com.mysteriouszero.mind.feature.editor.data.DocumentDraftRepository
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
}
