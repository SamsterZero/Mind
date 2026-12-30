package com.mysteriouszero.mind.feature.editor.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import com.mysteriouszero.mind.editor.core.TextDocument

/**
 * Renders line numbers using pre-measured digit glyphs ('0'..'9') so scrolling
 * and typing perform zero [TextMeasurer.measure] allocations per frame.
 */
@Composable
fun LineNumberGutter(
    document: TextDocument,
    textLayout: TextLayoutResult?,
    scrollOffset: Int,
    color: Color,
    modifier: Modifier = Modifier,
    topPaddingPx: Float = 0f,
) {
    val textMeasurer = rememberTextMeasurer()

    val numberStyle = remember(color) {
        TextStyle(
            color = color,
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 14.sp,
            lineHeight = 22.sp,
        )
    }

    // Pre-measure digits 0..9 once per style change.
    val digitLayouts = remember(textMeasurer, numberStyle) {
        Array(10) { digit ->
            textMeasurer.measure(
                text = AnnotatedString(digit.toString()),
                style = numberStyle,
            )
        }
    }

    val digitWidth = remember(digitLayouts) {
        digitLayouts.maxOf { it.size.width }.toFloat()
    }
    val digitFirstBaseline = digitLayouts[0].firstBaseline

    Canvas(modifier = modifier) {
        val layout = textLayout ?: return@Canvas
        var lastDrawnLineNumber = 0

        for (visualLine in 0 until layout.lineCount) {
            val topY = topPaddingPx + layout.getLineTop(visualLine) - scrollOffset
            val bottomY = topPaddingPx + layout.getLineBottom(visualLine) - scrollOffset
            if (bottomY < 0f) continue
            if (topY > size.height) break

            val lineStart = layout.getLineStart(visualLine).coerceIn(0, document.length)
            val lineNumber = document.offsetToPosition(lineStart).line + 1

            // Avoid repeating numbers on wrapped visual lines.
            if (lineNumber == lastDrawnLineNumber) continue
            lastDrawnLineNumber = lineNumber

            val baseline = topPaddingPx + layout.getLineBaseline(visualLine) - scrollOffset
            val y = baseline - digitFirstBaseline

            var remaining = lineNumber
            var x = size.width - digitWidth
            do {
                val digit = remaining % 10
                remaining /= 10
                drawText(
                    textLayoutResult = digitLayouts[digit],
                    topLeft = Offset(x = x, y = y),
                )
                x -= digitWidth
            } while (remaining > 0)
        }
    }
}
