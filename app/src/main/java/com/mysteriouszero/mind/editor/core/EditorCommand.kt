package com.mysteriouszero.mind.editor.core

/**
 * High-level editor commands decoupled from Compose and Android KeyEvents.
 */
enum class EditorCommand {
    UNDO,
    REDO,
    SELECT_ALL,
    SELECT_WORD,
    SELECT_LINE,
    INDENT,
    OUTDENT,
    TOGGLE_LINE_COMMENT,
    DUPLICATE_LINE,
    FIND,
    REPLACE,
}

data class KeyChord(
    val key: String,
    val ctrlOrMeta: Boolean = false,
    val shift: Boolean = false,
    val alt: Boolean = false,
)

object DefaultKeyBindings {
    private val bindings: Map<KeyChord, EditorCommand> = mapOf(
        KeyChord("Z", ctrlOrMeta = true) to EditorCommand.UNDO,
        KeyChord("Z", ctrlOrMeta = true, shift = true) to EditorCommand.REDO,
        KeyChord("Y", ctrlOrMeta = true) to EditorCommand.REDO,
        KeyChord("A", ctrlOrMeta = true) to EditorCommand.SELECT_ALL,
        KeyChord("TAB") to EditorCommand.INDENT,
        KeyChord("TAB", shift = true) to EditorCommand.OUTDENT,
        KeyChord("SLASH", ctrlOrMeta = true) to EditorCommand.TOGGLE_LINE_COMMENT,
        KeyChord("D", ctrlOrMeta = true) to EditorCommand.DUPLICATE_LINE,
        KeyChord("F", ctrlOrMeta = true) to EditorCommand.FIND,
        KeyChord("H", ctrlOrMeta = true) to EditorCommand.REPLACE,
        KeyChord("L", ctrlOrMeta = true) to EditorCommand.SELECT_LINE,
    )

    fun resolve(chord: KeyChord): EditorCommand? = bindings[chord]
}

/**
 * Viewport metrics and gutter sizing independent of UI toolkit.
 */
data class EditorViewportState(
    val firstVisibleLine: Int = 0,
    val lastVisibleLine: Int = 0,
    val scrollYPx: Float = 0f,
    val viewportHeightPx: Float = 0f,
)

object GutterMetrics {
    fun digitCount(lineCount: Int): Int {
        var count = 1
        var value = lineCount.coerceAtLeast(1)
        while (value >= 10) {
            value /= 10
            count++
        }
        return maxOf(2, count)
    }
}
