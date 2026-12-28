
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

@Composable
fun LineNumberGutter(
    text: String,
    textLayout: TextLayoutResult?,
    scrollOffset: Int,
    color: Color,
    modifier: Modifier = Modifier
) {
    val textMeasurer = rememberTextMeasurer()

    val numberStyle = TextStyle(
        color = color,
        fontFamily = FontFamily.Monospace,
        fontSize = 14.sp,
        lineHeight = 22.sp
    )

    Canvas(modifier = modifier) {
        val layout = textLayout ?: return@Canvas

        var lastDrawnLineNumber = 0

        for (line in 0 until layout.lineCount) {
            val lineStart = layout.getLineStart(line)

            val lineNumber = text
                .take(lineStart)
                .count { it == '\n' } + 1

            // Avoid repeating numbers on wrapped visual lines.
            if (lineNumber == lastDrawnLineNumber) continue

            lastDrawnLineNumber = lineNumber

            val numberLayout = textMeasurer.measure(
                text = AnnotatedString(lineNumber.toString()),
                style = numberStyle
            )

            val baseline = layout.getLineBaseline(line) - scrollOffset
            val top = baseline - numberLayout.firstBaseline

            if (top + numberLayout.size.height < 0 ||
                top > size.height
            ) continue

            drawText(
                textLayoutResult = numberLayout,
                topLeft = Offset(
                    x = size.width - numberLayout.size.width,
                    y = top
                )
            )
        }
    }
}
