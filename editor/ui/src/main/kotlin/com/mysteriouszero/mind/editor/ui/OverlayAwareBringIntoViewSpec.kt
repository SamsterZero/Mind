package com.mysteriouszero.mind.editor.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec

/**
 * [BringIntoViewSpec] that keeps the focused rect (caret/selection) inside the
 * unobstructed `[topObstructionPx, containerSize - bottomObstructionPx]` band of an
 * edge-to-edge scrolling editor without double-counting content padding.
 */
@OptIn(ExperimentalFoundationApi::class)
internal class OverlayAwareBringIntoViewSpec(
    private val topObstructionPx: Float,
    private val bottomObstructionPx: Float,
) : BringIntoViewSpec {

    override fun calculateScrollDistance(
        offset: Float,
        size: Float,
        containerSize: Float,
    ): Float {
        if (containerSize <= 0f) return 0f
        val safeTop = topObstructionPx.coerceIn(0f, containerSize)
        val safeBottom = (containerSize - bottomObstructionPx.coerceAtLeast(0f)).coerceAtLeast(safeTop)
        val safeViewportHeight = safeBottom - safeTop

        val leadingEdge = offset
        val trailingEdge = offset + size

        return when {
            // Caret/selection is taller than the unobstructed band: align top edge to safeTop.
            size >= safeViewportHeight -> leadingEdge - safeTop
            leadingEdge < safeTop -> leadingEdge - safeTop
            trailingEdge > safeBottom -> trailingEdge - safeBottom
            else -> 0f
        }
    }
}
