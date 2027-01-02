package com.mysteriouszero.mind.feature.editor.data

import com.mysteriouszero.mind.feature.editor.language.SqlBeautifyOptions
import com.mysteriouszero.mind.feature.editor.language.SqlKeywordCasing
import com.mysteriouszero.mind.feature.editor.language.SqlUglifyOptions
import com.mysteriouszero.mind.feature.editor.ui.EditorSession
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SqlFormattingPreferencesStoreTest {
    @Test
    fun `defaults leading commas off and persists formatting settings across restarts`() = runBlocking {
        val tempDir = Files.createTempDirectory("mind-fmt-prefs").toFile()
        val prefsFile = File(tempDir, "sql_formatting_prefs.json")
        try {
            val store1 = SqlFormattingPreferencesStore(prefsFile, ioDispatcher = Dispatchers.Unconfined)
            val defaults = store1.load()
            assertFalse(defaults.beautify.breakBeforeComma)
            assertEquals(4, defaults.beautify.tabSize)
            assertEquals(SqlKeywordCasing.UPPERCASE, defaults.beautify.keywordCasing)
            assertFalse(defaults.uglify.preserveComments)

            val custom = SqlFormattingSettings(
                beautify = SqlBeautifyOptions(
                    tabSize = 2,
                    keywordCasing = SqlKeywordCasing.LOWERCASE,
                    breakMajorClauses = true,
                    breakBeforeComma = true,
                ),
                uglify = SqlUglifyOptions(preserveComments = true),
            )
            store1.save(custom)

            val store2 = SqlFormattingPreferencesStore(prefsFile, ioDispatcher = Dispatchers.Unconfined)
            assertEquals(custom, store2.load())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `editor session loads saved formatting settings and applies them in beautify and minify`() = runBlocking {
        val tempDir = Files.createTempDirectory("mind-session-fmt").toFile()
        val prefsFile = File(tempDir, "sql_formatting_prefs.json")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val store = SqlFormattingPreferencesStore(prefsFile, ioDispatcher = Dispatchers.Unconfined)
            store.save(
                SqlFormattingSettings(
                    beautify = SqlBeautifyOptions(
                        tabSize = 2,
                        keywordCasing = SqlKeywordCasing.LOWERCASE,
                        breakMajorClauses = true,
                        breakBeforeComma = true,
                    ),
                    uglify = SqlUglifyOptions(preserveComments = true),
                ),
            )

            val session = EditorSession(
                draftRepository = DocumentDraftRepository(File(tempDir, "drafts"), ioDispatcher = Dispatchers.Unconfined),
                defaultDispatcher = Dispatchers.Unconfined,
                ioDispatcher = Dispatchers.Unconfined,
                scope = scope,
                formattingPreferencesStore = store,
            )

            session.activeState.edit {
                replace(0, length, "-- cmt\nSELECT id, name FROM users;")
            }
            session.beautifySelectionOrDocument()
            assertEquals("-- cmt\nselect\n  id\n  , name\nfrom users;", session.activeState.text.toString())

            session.uglifySelectionOrDocument()
            assertTrue(session.activeState.text.toString().startsWith("/* cmt */ select id,name from users;"))
        } finally {
            scope.cancel()
            tempDir.deleteRecursively()
        }
    }
}
