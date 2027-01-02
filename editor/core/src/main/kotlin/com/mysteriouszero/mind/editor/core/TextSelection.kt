package com.mysteriouszero.mind.editor.core

/**
 * 0-based line and column coordinate within a [TextDocument].
 */
data class TextPosition(
    val line: Int,
    val column: Int,
)

/**
 * Character-offset selection range in a [TextDocument].
 * [anchor] is where selection started; [active] is the moving caret end.
 */
data class TextSelection(
    val anchor: Int,
    val active: Int = anchor,
) {
    val start: Int get() = minOf(anchor, active)
    val end: Int get() = maxOf(anchor, active)
    val isCollapsed: Boolean get() = anchor == active
    val length: Int get() = end - start

    fun clamped(maxLength: Int): TextSelection {
        val bound = maxLength.coerceAtLeast(0)
        return TextSelection(
            anchor = anchor.coerceIn(0, bound),
            active = active.coerceIn(0, bound),
        )
    }

    companion object {
        val Zero = TextSelection(0, 0)
    }
}
