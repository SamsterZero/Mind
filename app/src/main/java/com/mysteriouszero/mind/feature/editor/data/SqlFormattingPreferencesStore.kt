package com.mysteriouszero.mind.feature.editor.data

import com.mysteriouszero.mind.feature.editor.language.SqlBeautifyOptions
import com.mysteriouszero.mind.feature.editor.language.SqlKeywordCasing
import com.mysteriouszero.mind.feature.editor.language.SqlUglifyOptions
import com.mysteriouszero.mind.feature.database.domain.JsonCodec
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class SqlFormattingSettings(
    val beautify: SqlBeautifyOptions = SqlBeautifyOptions(),
    val uglify: SqlUglifyOptions = SqlUglifyOptions(),
)

/**
 * Persists global SQL formatting and minification preferences independently of
 * document drafts so user choices survive app restarts.
 */
class SqlFormattingPreferencesStore(
    private val prefsFile: File,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val mutex = Mutex()

    suspend fun load(): SqlFormattingSettings = withContext(ioDispatcher) {
        mutex.withLock { readLocked() }
    }

    suspend fun save(settings: SqlFormattingSettings) = withContext(ioDispatcher) {
        mutex.withLock { writeLocked(settings) }
    }

    private fun readLocked(): SqlFormattingSettings {
        if (!prefsFile.exists()) return SqlFormattingSettings()
        return runCatching {
            val map = JsonCodec.parse(prefsFile.readText(Charsets.UTF_8)) as? Map<*, *>
                ?: return SqlFormattingSettings()
            val tabSize = (map["tabSize"] as? Number)?.toInt()?.let { if (it == 2) 2 else 4 } ?: 4
            val useSpaces = map["useSpaces"] as? Boolean ?: true
            val casing = (map["keywordCasing"] as? String)?.let { raw ->
                SqlKeywordCasing.entries.firstOrNull { it.name == raw }
            } ?: SqlKeywordCasing.UPPERCASE
            val breakMajorClauses = map["breakMajorClauses"] as? Boolean ?: true
            val breakBeforeComma = map["breakBeforeComma"] as? Boolean ?: false
            val preserveComments = map["preserveComments"] as? Boolean ?: false
            SqlFormattingSettings(
                beautify = SqlBeautifyOptions(
                    tabSize = tabSize,
                    useSpaces = useSpaces,
                    keywordCasing = casing,
                    breakMajorClauses = breakMajorClauses,
                    breakBeforeComma = breakBeforeComma,
                ),
                uglify = SqlUglifyOptions(preserveComments = preserveComments),
            )
        }.getOrElse { SqlFormattingSettings() }
    }

    private fun writeLocked(settings: SqlFormattingSettings) {
        prefsFile.parentFile?.mkdirs()
        val payload = JsonCodec.stringify(
            linkedMapOf(
                "tabSize" to settings.beautify.tabSize,
                "useSpaces" to settings.beautify.useSpaces,
                "keywordCasing" to settings.beautify.keywordCasing.name,
                "breakMajorClauses" to settings.beautify.breakMajorClauses,
                "breakBeforeComma" to settings.beautify.breakBeforeComma,
                "preserveComments" to settings.uglify.preserveComments,
            ),
        )
        val tmp = File(prefsFile.parentFile, "${prefsFile.name}.tmp")
        tmp.writeText(payload, Charsets.UTF_8)
        try {
            Files.move(
                tmp.toPath(),
                prefsFile.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(
                tmp.toPath(),
                prefsFile.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
            )
        }
    }
}
