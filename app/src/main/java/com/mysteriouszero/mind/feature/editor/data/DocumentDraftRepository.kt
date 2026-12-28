package com.mysteriouszero.mind.feature.editor.data

import com.mysteriouszero.mind.editor.core.EditorPreferences
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class DraftDocument(
    val text: String,
    val selectionStart: Int = 0,
    val selectionEnd: Int = 0,
)

/**
 * Thread-safe, file-backed persistence for the active SQL editor document and [EditorPreferences].
 * Serializes all file operations with a [Mutex] so concurrent autosave, lifecycle flush,
 * and ViewModel cleanup writes cannot corrupt shared temporary files.
 */
class DocumentDraftRepository(
    private val draftsDir: File,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val ioMutex = Mutex()
    private val sqlFile: File get() = File(draftsDir, "active_query.sql")
    private val metaFile: File get() = File(draftsDir, "active_query.meta")
    private val prefsFile: File get() = File(draftsDir, "editor_prefs.meta")

    suspend fun loadDraft(): DraftDocument? = withContext(ioDispatcher) {
        ioMutex.withLock {
            if (!sqlFile.exists()) return@withLock null
            val text = sqlFile.readText(Charsets.UTF_8)
            var selStart = 0
            var selEnd = 0
            if (metaFile.exists()) {
                val parts = metaFile.readText(Charsets.UTF_8).trim().split(",")
                if (parts.size >= 2) {
                    selStart = parts[0].toIntOrNull()?.coerceIn(0, text.length) ?: 0
                    selEnd = parts[1].toIntOrNull()?.coerceIn(0, text.length) ?: 0
                }
            }
            DraftDocument(text = text, selectionStart = selStart, selectionEnd = selEnd)
        }
    }

    suspend fun saveDraft(draft: DraftDocument) = withContext(ioDispatcher) {
        ioMutex.withLock {
            if (!draftsDir.exists()) {
                draftsDir.mkdirs()
            }
            writeAtomically(
                target = sqlFile,
                tmp = File(draftsDir, "active_query.sql.tmp"),
                content = draft.text,
            )
            writeAtomically(
                target = metaFile,
                tmp = File(draftsDir, "active_query.meta.tmp"),
                content = "${draft.selectionStart},${draft.selectionEnd}",
            )
        }
    }

    suspend fun loadPreferences(): EditorPreferences = withContext(ioDispatcher) {
        ioMutex.withLock {
            if (!prefsFile.exists()) return@withLock EditorPreferences()
            val parts = prefsFile.readText(Charsets.UTF_8).trim().split(",")
            if (parts.size < 4) return@withLock EditorPreferences()
            EditorPreferences(
                tabSize = parts[0].toIntOrNull()?.coerceIn(1, 16) ?: 4,
                useSpaces = parts[1].toBooleanStrictOrNull() ?: true,
                autoIndent = parts[2].toBooleanStrictOrNull() ?: true,
                autoClosePairs = parts[3].toBooleanStrictOrNull() ?: true,
            )
        }
    }

    suspend fun savePreferences(preferences: EditorPreferences) = withContext(ioDispatcher) {
        ioMutex.withLock {
            if (!draftsDir.exists()) {
                draftsDir.mkdirs()
            }
            val payload = "${preferences.tabSize},${preferences.useSpaces},${preferences.autoIndent},${preferences.autoClosePairs}"
            writeAtomically(
                target = prefsFile,
                tmp = File(draftsDir, "editor_prefs.meta.tmp"),
                content = payload,
            )
        }
    }

    private fun writeAtomically(target: File, tmp: File, content: String) {
        tmp.writeText(content, Charsets.UTF_8)
        try {
            Files.move(
                tmp.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(
                tmp.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
            )
        }
    }
}
