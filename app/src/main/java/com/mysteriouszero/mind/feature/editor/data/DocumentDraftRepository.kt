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

data class PersistedTab(
    val id: String,
    val title: String,
    val text: String,
    val selectionStart: Int = 0,
    val selectionEnd: Int = 0,
    val isDirty: Boolean = false,
)

data class WorkspaceTabsState(
    val tabs: List<PersistedTab>,
    val activeTabId: String,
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
    private val tabsIndexFile: File get() = File(draftsDir, "tabs_index.meta")
    private val tabsDir: File get() = File(draftsDir, "tabs")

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
                confirmDestructiveQueries = parts.getOrNull(4)?.toBooleanStrictOrNull() ?: true,
            )
        }
    }

    suspend fun savePreferences(preferences: EditorPreferences) = withContext(ioDispatcher) {
        ioMutex.withLock {
            if (!draftsDir.exists()) {
                draftsDir.mkdirs()
            }
            val payload = "${preferences.tabSize},${preferences.useSpaces},${preferences.autoIndent},${preferences.autoClosePairs},${preferences.confirmDestructiveQueries}"
            writeAtomically(
                target = prefsFile,
                tmp = File(draftsDir, "editor_prefs.meta.tmp"),
                content = payload,
            )
        }
    }

    suspend fun loadWorkspaceTabs(): WorkspaceTabsState? = withContext(ioDispatcher) {
        ioMutex.withLock {
            if (tabsIndexFile.exists()) {
                val lines = tabsIndexFile.readText(Charsets.UTF_8).lines()
                if (lines.isNotEmpty()) {
                    val activeId = lines.first().trim()
                    val loadedTabs = ArrayList<PersistedTab>()
                    for (line in lines.drop(1)) {
                        if (line.isBlank()) continue
                        val parts = line.split("\t")
                        if (parts.size < 5) continue
                        val id = sanitizeTabId(parts[0])
                        val rawTitle = parts[1].replace("\\t", "\t").replace("\\n", "\n").ifBlank { "Query1" }
                        val title = normalizeLegacyTabTitle(rawTitle)
                        val tabFile = File(tabsDir, "$id.sql")
                        val text = if (tabFile.exists()) tabFile.readText(Charsets.UTF_8) else ""
                        val selStart = parts[2].toIntOrNull()?.coerceIn(0, text.length) ?: 0
                        val selEnd = parts[3].toIntOrNull()?.coerceIn(0, text.length) ?: 0
                        val isDirty = parts[4].toBooleanStrictOrNull() ?: false
                        loadedTabs.add(
                            PersistedTab(
                                id = id,
                                title = title,
                                text = text,
                                selectionStart = selStart,
                                selectionEnd = selEnd,
                                isDirty = isDirty,
                            ),
                        )
                    }
                    if (loadedTabs.isNotEmpty()) {
                        val resolvedActive = loadedTabs.firstOrNull { it.id == activeId }?.id ?: loadedTabs.first().id
                        return@withLock WorkspaceTabsState(tabs = loadedTabs, activeTabId = resolvedActive)
                    }
                }
            }

            // Migrate legacy single-draft file if present
            if (sqlFile.exists()) {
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
                return@withLock WorkspaceTabsState(
                    tabs = listOf(
                        PersistedTab(
                            id = "tab_1",
                            title = "Query1",
                            text = text,
                            selectionStart = selStart,
                            selectionEnd = selEnd,
                            isDirty = false,
                        ),
                    ),
                    activeTabId = "tab_1",
                )
            }
            null
        }
    }

    suspend fun saveWorkspaceTabs(state: WorkspaceTabsState) = withContext(ioDispatcher) {
        ioMutex.withLock {
            if (!draftsDir.exists()) draftsDir.mkdirs()
            if (!tabsDir.exists()) tabsDir.mkdirs()

            val activeIds = HashSet<String>()
            val indexLines = ArrayList<String>(state.tabs.size + 1)
            indexLines.add(sanitizeTabId(state.activeTabId))

            for (tab in state.tabs) {
                val id = sanitizeTabId(tab.id)
                activeIds.add("$id.sql")
                writeAtomically(
                    target = File(tabsDir, "$id.sql"),
                    tmp = File(tabsDir, "$id.sql.tmp"),
                    content = tab.text,
                )
                val safeTitle = tab.title.replace("\t", "\\t").replace("\n", "\\n")
                indexLines.add("$id\t$safeTitle\t${tab.selectionStart}\t${tab.selectionEnd}\t${tab.isDirty}")
            }

            writeAtomically(
                target = tabsIndexFile,
                tmp = File(draftsDir, "tabs_index.meta.tmp"),
                content = indexLines.joinToString("\n"),
            )

            tabsDir.listFiles()?.forEach { file ->
                if (file.isFile && file.name.endsWith(".sql") && file.name !in activeIds) {
                    file.delete()
                }
            }
        }
    }

    private fun sanitizeTabId(raw: String): String =
        raw.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "tab_1" }

    private fun normalizeLegacyTabTitle(title: String): String {
        val match = LEGACY_TAB_TITLE_REGEX.matchEntire(title) ?: return title
        return "Query${match.groupValues[1]}"
    }

    private companion object {
        val LEGACY_TAB_TITLE_REGEX = Regex("^query_(\\d+)\\.sql$")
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
