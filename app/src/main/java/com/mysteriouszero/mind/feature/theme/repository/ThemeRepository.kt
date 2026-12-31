package com.mysteriouszero.mind.feature.theme.repository

import com.mysteriouszero.mind.feature.database.domain.JsonCodec
import com.mysteriouszero.mind.feature.theme.engine.ThemeValidator
import com.mysteriouszero.mind.feature.theme.model.AppearanceMode
import com.mysteriouszero.mind.feature.theme.model.ThemePreset
import com.mysteriouszero.mind.feature.theme.model.ThemeSelectionState
import com.mysteriouszero.mind.feature.theme.presets.BundledThemePresets
import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Base64
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Persists user-created custom themes as individual JSON files under [customThemesDir]
 * and stores the active selection (`selectedPresetId`, `appearanceMode`) atomically in [prefsFile].
 * Built-in presets are immutable and protected from overwrite or deletion.
 */
class ThemeRepository(
    private val customThemesDir: File,
    private val prefsFile: File,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private companion object {
        const val MAX_FILENAME_BYTES = 255
        const val TEMP_SUFFIX = ".tmp"
    }

    private val mutex = Mutex()

    suspend fun loadSelection(): ThemeSelectionState = withContext(ioDispatcher) {
        mutex.withLock { readSelectionLocked() }
    }

    suspend fun saveSelection(selection: ThemeSelectionState): Result<Unit> = withContext(ioDispatcher) {
        mutex.withLock {
            runIoResult { writeSelectionLocked(selection) }
        }
    }

    suspend fun loadAllPresets(): List<ThemePreset> = withContext(ioDispatcher) {
        mutex.withLock {
            val builtIns = BundledThemePresets.all
            val builtInIds = builtIns.map { it.id }.toSet()
            val customs = readCustomThemesLocked().filterNot { it.id in builtInIds }
            builtIns + customs.sortedBy { it.name.lowercase() }
        }
    }

    suspend fun saveCustomTheme(preset: ThemePreset): Result<ThemePreset> = withContext(ioDispatcher) {
        mutex.withLock {
            val builtInIds = BundledThemePresets.all.map { it.id }.toSet()
            if (preset.isBuiltIn || preset.id in builtInIds) {
                return@withLock Result.failure(
                    IllegalArgumentException("Built-in themes cannot be overwritten. Create a custom copy instead."),
                )
            }
            val clean = preset.copy(isBuiltIn = false)
            ThemeValidator.validate(clean).getOrElse { return@withLock Result.failure(it) }
            runIoResult {
                writeCustomThemeFileLocked(clean)
                clean
            }
        }
    }

    suspend fun duplicatePreset(source: ThemePreset, newName: String? = null): Result<ThemePreset> =
        withContext(ioDispatcher) {
            mutex.withLock {
                val existingNames = (BundledThemePresets.all + readCustomThemesLocked()).map { it.name }.toSet()
                val baseName = newName?.trim()?.takeIf { it.isNotEmpty() } ?: "${source.name} Copy"
                val uniqueName = generateUniqueName(baseName, existingNames)
                val copy = source.copy(
                    id = "custom_${UUID.randomUUID().toString().replace("-", "").take(12)}",
                    name = uniqueName,
                    isBuiltIn = false,
                )
                ThemeValidator.validate(copy).getOrElse { return@withLock Result.failure(it) }
                runIoResult {
                    writeCustomThemeFileLocked(copy)
                    copy
                }
            }
        }

    /**
     * Deletes a custom theme. If it was currently selected, updates [ThemeSelectionState]
     * to fall back to [BundledThemePresets.defaultPreset] and returns the updated selection.
     */
    suspend fun deleteCustomTheme(id: String): Result<ThemeSelectionState> = withContext(ioDispatcher) {
        mutex.withLock {
            val builtInIds = BundledThemePresets.all.map { it.id }.toSet()
            if (id in builtInIds) {
                return@withLock Result.failure(IllegalArgumentException("Built-in themes cannot be deleted."))
            }
            runIoResult {
                val targetFile = customThemeFile(id)
                val targetBackup = if (targetFile.exists()) targetFile.readBytes() else null
                val legacyFile = legacyCustomThemeFile(id)
                val legacyMatches = legacyFile != targetFile && legacyFile.exists() && runCatching {
                    ThemeSerializer.decode(legacyFile.readText(Charsets.UTF_8), markBuiltIn = false).getOrNull()?.id == id
                }.getOrDefault(false)
                val legacyBackup = if (legacyMatches) legacyFile.readBytes() else null

                if (targetFile.exists() && !targetFile.delete()) {
                    throw IOException("Failed to delete custom theme file: ${targetFile.name}")
                }
                if (legacyMatches && !legacyFile.delete()) {
                    targetBackup?.let { runCatching { targetFile.writeBytes(it) } }
                    throw IOException("Failed to delete custom theme file: ${legacyFile.name}")
                }
                try {
                    val currentSelection = readSelectionLocked()
                    if (currentSelection.selectedPresetId == id) {
                        currentSelection.copy(selectedPresetId = ThemeSelectionState.DEFAULT_PRESET_ID).also {
                            writeSelectionLocked(it)
                        }
                    } else {
                        currentSelection
                    }
                } catch (e: Exception) {
                    targetBackup?.let { runCatching { targetFile.writeBytes(it) } }
                    legacyBackup?.let { runCatching { legacyFile.writeBytes(it) } }
                    throw e
                }
            }
        }
    }

    /**
     * Imports a theme JSON string, validating schema, colors, and required fields.
     * Prevents overwriting built-in themes and resolves duplicate IDs/names safely.
     */
    suspend fun importTheme(jsonText: String): Result<ThemePreset> = withContext(ioDispatcher) {
        mutex.withLock {
            val decoded = ThemeSerializer.decode(jsonText, markBuiltIn = false)
                .getOrElse { return@withLock Result.failure(it) }

            val allExisting = BundledThemePresets.all + readCustomThemesLocked()
            val existingIds = allExisting.map { it.id }.toSet()
            val existingNames = allExisting.map { it.name }.toSet()

            var resolvedId = if (!fitsCustomThemeFilename(customThemeFile(decoded.id)) ||
                decoded.id in existingIds || customThemeFile(decoded.id).exists()
            ) {
                "custom_${UUID.randomUUID().toString().replace("-", "").take(12)}"
            } else {
                decoded.id
            }
            while (resolvedId in existingIds || customThemeFile(resolvedId).exists()) {
                resolvedId = "custom_${UUID.randomUUID().toString().replace("-", "").take(12)}"
            }
            val resolvedName = if (decoded.name in existingNames) {
                generateUniqueName(decoded.name, existingNames)
            } else {
                decoded.name
            }

            val imported = decoded.copy(
                id = resolvedId,
                name = resolvedName,
                isBuiltIn = false,
            )
            ThemeValidator.validate(imported).getOrElse { return@withLock Result.failure(it) }
            runIoResult {
                writeCustomThemeFileLocked(imported)
                imported
            }
        }
    }

    fun exportTheme(preset: ThemePreset): String = ThemeSerializer.encode(preset, pretty = true)

    private fun generateUniqueName(baseName: String, existing: Set<String>): String {
        val trimmedBase = baseName.trim().take(ThemeValidator.MAX_NAME_LENGTH)
        if (trimmedBase !in existing) return trimmedBase
        var idx = 2
        while (true) {
            val suffix = " ($idx)"
            val maxBaseLen = (ThemeValidator.MAX_NAME_LENGTH - suffix.length).coerceAtLeast(1)
            val candidate = "${trimmedBase.take(maxBaseLen).trimEnd()}$suffix"
            if (candidate !in existing) return candidate
            idx++
        }
    }

    private fun customThemeFile(id: String): File {
        val encoded = Base64.getUrlEncoder().withoutPadding().encodeToString(id.toByteArray(Charsets.UTF_8))
        return File(customThemesDir, "$encoded.json")
    }

    // The encoded filename and its suffixes are ASCII.
    private fun fitsCustomThemeFilename(file: File): Boolean =
        file.name.length + TEMP_SUFFIX.length <= MAX_FILENAME_BYTES

    private fun legacyCustomThemeFile(id: String): File {
        val safeId = id.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return File(customThemesDir, "$safeId.json")
    }

    private fun readCustomThemesLocked(): List<ThemePreset> {
        if (!customThemesDir.exists()) return emptyList()
        val files = customThemesDir.listFiles { f -> f.isFile && f.name.endsWith(".json") } ?: return emptyList()
        val byId = LinkedHashMap<String, ThemePreset>()
        for (file in files) {
            val preset = runCatching {
                ThemeSerializer.decode(file.readText(Charsets.UTF_8), markBuiltIn = false).getOrNull()
            }.getOrNull() ?: continue
            val isCanonical = file == customThemeFile(preset.id)
            if (isCanonical || preset.id !in byId) {
                byId[preset.id] = preset
            }
        }
        return byId.values.toList()
    }

    private fun writeCustomThemeFileLocked(preset: ThemePreset) {
        val targetFile = customThemeFile(preset.id)
        require(fitsCustomThemeFilename(targetFile)) { "Theme ID is too long to save." }
        if (!customThemesDir.exists()) customThemesDir.mkdirs()
        atomicWrite(targetFile, ThemeSerializer.encode(preset, pretty = true))
        val legacyFile = legacyCustomThemeFile(preset.id)
        if (legacyFile != targetFile && legacyFile.exists()) {
            val legacyId = runCatching {
                ThemeSerializer.decode(legacyFile.readText(Charsets.UTF_8), markBuiltIn = false).getOrNull()?.id
            }.getOrNull()
            if (legacyId == preset.id) {
                runCatching { legacyFile.delete() }
            }
        }
    }

    private fun readSelectionLocked(): ThemeSelectionState {
        if (!prefsFile.exists()) return ThemeSelectionState()
        return runCatching {
            val map = JsonCodec.parse(prefsFile.readText(Charsets.UTF_8)) as? Map<*, *>
                ?: return ThemeSelectionState()
            val presetId = (map["selectedPresetId"] as? String)?.takeIf { it.isNotBlank() }
                ?: ThemeSelectionState.DEFAULT_PRESET_ID
            val modeName = map["appearanceMode"] as? String
            val mode = AppearanceMode.entries.firstOrNull { it.name == modeName } ?: AppearanceMode.SYSTEM
            ThemeSelectionState(selectedPresetId = presetId, appearanceMode = mode)
        }.getOrDefault(ThemeSelectionState())
    }

    private fun writeSelectionLocked(selection: ThemeSelectionState) {
        prefsFile.parentFile?.let { if (!it.exists()) it.mkdirs() }
        val json = JsonCodec.stringify(
            linkedMapOf(
                "selectedPresetId" to selection.selectedPresetId,
                "appearanceMode" to selection.appearanceMode.name,
            ),
            pretty = false,
        )
        atomicWrite(prefsFile, json)
    }

    private inline fun <T> runIoResult(block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    private fun atomicWrite(target: File, content: String) {
        val parent = target.parentFile
        if (parent != null && !parent.exists() && !parent.mkdirs() && !parent.isDirectory) {
            throw IOException("Failed to create directory: $parent")
        }
        val tmp = File(parent, "${target.name}$TEMP_SUFFIX")
        var moved = false
        try {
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
            moved = true
        } finally {
            if (!moved && tmp.exists()) {
                tmp.delete()
            }
        }
    }
}
