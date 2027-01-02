package com.mysteriouszero.mind.editor.core

/**
 * Configurable editor indentation and smart-typing preferences.
 */
data class EditorPreferences(
    val tabSize: Int = 4,
    val useSpaces: Boolean = true,
    val autoIndent: Boolean = true,
    val autoClosePairs: Boolean = true,
    val confirmDestructiveQueries: Boolean = true,
) {
    fun indentUnit(): String = if (useSpaces) " ".repeat(tabSize.coerceAtLeast(1)) else "\t"
}
