package com.mysteriouszero.mind.feature.editor.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import com.mysteriouszero.mind.editor.core.TextDocument

@Composable
fun LineNumberGutter(
    document: TextDocument,
    textLayout: TextLayoutResult?,
    scrollOffset: Int,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val textMeasurer = rememberTextMeasurer()

    val numberStyle = TextStyle(
        color = color,
        fontFamily = FontFamily.Monospace,
        fontSize = 14.sp,
        lineHeight = 22.sp,
    )

    Canvas(modifier = modifier) {
        val layout = textLayout ?: return@Canvas
        var lastDrawnLineNumber = 0

        for (visualLine in 0 until layout.lineCount) {
            val topY = layout.getLineTop(visualLine) - scrollOffset
            val bottomY = layout.getLineBottom(visualLine) - scrollOffset
            if (bottomY < 0f) continue
            if (topY > size.height) break

            val lineStart = layout.getLineStart(visualLine)
            val lineNumber = document.offsetToPosition(lineStart).line + 1

            // Avoid repeating numbers on wrapped visual lines.
            if (lineNumber == lastDrawnLineNumber) continue
            lastDrawnLineNumber = lineNumber

            val numberLayout = textMeasurer.measure(
                text = AnnotatedString(lineNumber.toString()),
                style = numberStyle,
            )

            val baseline = layout.getLineBaseline(visualLine) - scrollOffset
            val top = baseline - numberLayout.firstBaseline

            drawText(
                textLayoutResult = numberLayout,
                topLeft = Offset(
                    x = size.width - numberLayout.size.width,
                    y = top,
                ),
            )
        }
    }
}
