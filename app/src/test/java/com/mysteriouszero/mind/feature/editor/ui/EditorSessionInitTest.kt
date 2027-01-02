package com.mysteriouszero.mind.feature.editor.ui

import com.mysteriouszero.mind.feature.editor.data.DocumentDraftRepository
import java.nio.file.Files
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorSessionInitTest {

    @Test
    fun `EditorSession initializes highlighting flow without NPE and switches language modes`() {
        val tempDir = Files.createTempDirectory("mind_editor_session_init").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val repo = DocumentDraftRepository(tempDir, Dispatchers.Unconfined)
            val session = EditorSession(
                draftRepository = repo,
                defaultDispatcher = Dispatchers.Unconfined,
                ioDispatcher = Dispatchers.Unconfined,
                scope = scope,
            )

            assertTrue(session.isSqlLanguageMode.value)
            assertTrue(session.highlightSnapshot.value.revision > 0L)

            val revBeforeSwitch = session.highlightSnapshot.value.revision
            session.setDialectEngine(engineId = "redis", queryLanguage = "command")
            assertFalse(session.isSqlLanguageMode.value)
            assertTrue(session.highlightSnapshot.value.revision > revBeforeSwitch)

            val revAfterNonSql = session.highlightSnapshot.value.revision
            session.setDialectEngine(engineId = "sqlite", queryLanguage = "sql")
            assertTrue(session.isSqlLanguageMode.value)
            assertTrue(session.highlightSnapshot.value.revision > revAfterNonSql)
        } finally {
            scope.cancel()
            tempDir.deleteRecursively()
        }
    }
}
