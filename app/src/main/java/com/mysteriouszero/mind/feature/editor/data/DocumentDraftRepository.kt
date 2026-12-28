package com.mysteriouszero.mind.feature.editor.data

import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class DraftDocument(
    val text: String,
    val selectionStart: Int = 0,
    val selectionEnd: Int = 0,
)

/**
 * File-backed persistence for the active SQL editor document.
 * Keeps large SQL text and editor buffers out of Android's Activity saved-state Bundle
 * to prevent [android.os.TransactionTooLargeException] while preserving recovery across
 * process death and force-stop/relaunch.
 */
class DocumentDraftRepository(
    private val draftsDir: File,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val sqlFile: File get() = File(draftsDir, "active_query.sql")
    private val metaFile: File get() = File(draftsDir, "active_query.meta")

    suspend fun loadDraft(): DraftDocument? = withContext(ioDispatcher) {
        if (!sqlFile.exists()) return@withContext null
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

    suspend fun saveDraft(draft: DraftDocument) = withContext(ioDispatcher) {
        if (!draftsDir.exists()) {
            draftsDir.mkdirs()
        }
        val tmpSql = File(draftsDir, "active_query.sql.tmp")
        tmpSql.writeText(draft.text, Charsets.UTF_8)
        if (!tmpSql.renameTo(sqlFile)) {
            sqlFile.writeText(draft.text, Charsets.UTF_8)
            tmpSql.delete()
        }

        val tmpMeta = File(draftsDir, "active_query.meta.tmp")
        tmpMeta.writeText("${draft.selectionStart},${draft.selectionEnd}", Charsets.UTF_8)
        if (!tmpMeta.renameTo(metaFile)) {
            metaFile.writeText("${draft.selectionStart},${draft.selectionEnd}", Charsets.UTF_8)
            tmpMeta.delete()
        }
    }
}
