package com.mysteriouszero.mind.feature.editor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer

@Composable
fun SqlEditor(
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme

    val editorState = rememberTextFieldState(
        initialText = """
            SELECT
                name,
                email
            FROM users
            WHERE active = 1
            ORDER BY name;
        """.trimIndent()
    )

    val scrollState = rememberScrollState()

    val textLayoutResult = remember {
        mutableStateOf<TextLayoutResult?>(null)
    }

    val editorText = editorState.text.toString()
    val lineCount = editorText.count { it == '\n' } + 1

    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current

    val gutterWidth = with(density) {
        textMeasurer.measure(
            text = AnnotatedString(lineCount.toString()),
            style = TextStyle(
                fontFamily = FontFamily.Monospace,
                fontSize = 14.sp
            )
        ).size.width.toDp() + 4.dp
    }

    Row(
        modifier = modifier
            .fillMaxSize()
            .background(colorScheme.surface)
            .padding(16.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .width(gutterWidth)
                .fillMaxHeight()
                .clipToBounds()
        ) {
            LineNumberGutter(
                text = editorText,
                textLayout = textLayoutResult.value,
                scrollOffset = scrollState.value,
                color = colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxSize()
            )
        }

        BasicTextField(
            state = editorState,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(start = 12.dp),
            textStyle = TextStyle(
                color = colorScheme.onSurface,
                fontFamily = FontFamily.Monospace,
                fontSize = 14.sp,
                lineHeight = 22.sp
            ),
            cursorBrush = SolidColor(colorScheme.primary),
            lineLimits = TextFieldLineLimits.MultiLine(
                minHeightInLines = 1,
                maxHeightInLines = Int.MAX_VALUE
            ),
            scrollState = scrollState,
            onTextLayout = { getResult ->
                textLayoutResult.value = getResult()
            }
        )
    }
}
