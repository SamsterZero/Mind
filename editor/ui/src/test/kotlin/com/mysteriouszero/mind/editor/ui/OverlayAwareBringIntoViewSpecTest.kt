package com.mysteriouszero.mind.editor.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalFoundationApi::class)
class OverlayAwareBringIntoViewSpecTest {

    @Test
    fun `caret inside unobstructed band requires zero scroll`() {
        val spec = OverlayAwareBringIntoViewSpec(topObstructionPx = 120f, bottomObstructionPx = 80f)
        // containerSize = 800 -> safe band [120, 720]
        assertEquals(0f, spec.calculateScrollDistance(offset = 200f, size = 40f, containerSize = 800f), 0.01f)
        assertEquals(0f, spec.calculateScrollDistance(offset = 120f, size = 40f, containerSize = 800f), 0.01f)
        assertEquals(0f, spec.calculateScrollDistance(offset = 680f, size = 40f, containerSize = 800f), 0.01f)
    }

    @Test
    fun `caret under top overlay scrolls up to safeTop`() {
        val spec = OverlayAwareBringIntoViewSpec(topObstructionPx = 120f, bottomObstructionPx = 80f)
        // Caret at y = 90..130 overlaps top overlay [0..120]; needs -30px scroll delta
        assertEquals(-30f, spec.calculateScrollDistance(offset = 90f, size = 40f, containerSize = 800f), 0.01f)
    }

    @Test
    fun `caret under bottom floating toolbar scrolls down to safeBottom`() {
        val spec = OverlayAwareBringIntoViewSpec(topObstructionPx = 120f, bottomObstructionPx = 80f)
        // Caret at y = 700..740 overlaps bottom overlay [720..800]; needs +20px scroll delta
        assertEquals(20f, spec.calculateScrollDistance(offset = 700f, size = 40f, containerSize = 800f), 0.01f)
    }

    @Test
    fun `caret taller than safe band aligns to safeTop`() {
        val spec = OverlayAwareBringIntoViewSpec(topObstructionPx = 300f, bottomObstructionPx = 300f)
        // safe band [300, 400] (100px); target 150px tall at offset 350 -> aligns to 300 (+50px)
        assertEquals(50f, spec.calculateScrollDistance(offset = 350f, size = 150f, containerSize = 700f), 0.01f)
    }
}
