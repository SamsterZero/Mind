package com.mysteriouszero.mind.feature.editor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mysteriouszero.mind.editor.core.DefaultKeyBindings
import com.mysteriouszero.mind.editor.core.EditorCommand
import com.mysteriouszero.mind.editor.core.GutterMetrics
import com.mysteriouszero.mind.editor.core.HighlightUpdateStats
import com.mysteriouszero.mind.editor.core.IncrementalHighlighter
import com.mysteriouszero.mind.editor.core.KeyChord
import com.mysteriouszero.mind.editor.core.TextDocument
import com.mysteriouszero.mind.editor.core.TextPosition
import kotlinx.coroutines.flow.distinctUntilChanged

@Composable
fun SqlEditor(
    state: TextFieldState,
    modifier: Modifier = Modifier,
    palette: SqlSyntaxPalette = if (isSystemInDarkTheme()) SqlSyntaxPalette.Dark else SqlSyntaxPalette.Light,
    onCursorPositionChanged: (TextPosition) -> Unit = {},
    onHighlightStatsChanged: (HighlightUpdateStats) -> Unit = {},
) {
    val colorScheme = MaterialTheme.colorScheme
    val highlighter = remember { IncrementalHighlighter() }
    var document by remember { mutableStateOf(TextDocument.fromString(state.text.toString())) }
    var textLayoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }
    var viewportHeightPx by remember { mutableIntStateOf(0) }

    val verticalScroll = rememberScrollState()
    val horizontalScroll = rememberScrollState()

    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }
            .distinctUntilChanged()
            .collect { newText ->
                val newDoc = TextDocument.fromString(newText)
                val stats = highlighter.update(newDoc)
                document = newDoc
                onHighlightStatsChanged(stats)
            }
    }

    LaunchedEffect(state, document) {
        snapshotFlow { state.selection }
            .distinctUntilChanged()
            .collect { sel ->
                onCursorPositionChanged(document.offsetToPosition(sel.end))
            }
    }

    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val digitCount = GutterMetrics.digitCount(document.lineCount)

    val gutterWidth = remember(digitCount, density) {
        with(density) {
            textMeasurer.measure(
                text = AnnotatedString("9".repeat(digitCount)),
                style = TextStyle(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 14.sp,
                ),
            ).size.width.toDp() + 8.dp
        }
    }

    val defaultTextColor = colorScheme.onSurface
    val outputTransformation = remember(highlighter, document, palette, defaultTextColor) {
        OutputTransformation {
            val layout = textLayoutResult
            val (visStart, visEnd) = if (layout != null && viewportHeightPx > 0 && layout.lineCount > 0) {
                val topY = verticalScroll.value.toFloat().coerceAtLeast(0f)
                val bottomY = (topY + viewportHeightPx).coerceAtLeast(topY + 1f)
                val firstLine = layout.getLineForVerticalPosition(topY).coerceIn(0, layout.lineCount - 1)
                val lastLine = layout.getLineForVerticalPosition(bottomY).coerceIn(firstLine, layout.lineCount - 1)
                layout.getLineStart(firstLine) to layout.getLineEnd(lastLine)
            } else {
                0 to minOf(length, 4096)
            }

            val tokens = highlighter.tokensInRange(
                document = document,
                startOffset = visStart.coerceIn(0, document.length),
                endOffset = visEnd.coerceIn(0, document.length),
            )
            for (token in tokens) {
                if (token.end <= length && token.start < token.end) {
                    addStyle(
                        SpanStyle(color = palette.colorFor(token.type, defaultTextColor)),
                        token.start,
                        token.end,
                    )
                }
            }
        }
    }

    Row(
        modifier = modifier
            .fillMaxSize()
            .background(colorScheme.surface)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .width(gutterWidth)
                .fillMaxHeight()
                .clipToBounds(),
        ) {
            LineNumberGutter(
                document = document,
                textLayout = textLayoutResult,
                scrollOffset = verticalScroll.value,
                color = colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxSize(),
            )
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(start = 12.dp)
                .onSizeChanged { viewportHeightPx = it.height }
                .horizontalScroll(horizontalScroll)
                .onPreviewKeyEvent { keyEvent ->
                    if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    val chord = keyEvent.toKeyChordOrNull() ?: return@onPreviewKeyEvent false
                    when (DefaultKeyBindings.resolve(chord)) {
                        EditorCommand.UNDO -> {
                            state.undoState.undo()
                            true
                        }
                        EditorCommand.REDO -> {
                            state.undoState.redo()
                            true
                        }
                        EditorCommand.INDENT -> {
                            state.edit {
                                replace(selection.min, selection.max, "    ")
                            }
                            true
                        }
                        else -> false
                    }
                },
        ) {
            BasicTextField(
                state = state,
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(verticalScroll),
                textStyle = TextStyle(
                    color = defaultTextColor,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 14.sp,
                    lineHeight = 22.sp,
                ),
                cursorBrush = SolidColor(colorScheme.primary),
                lineLimits = TextFieldLineLimits.MultiLine(
                    minHeightInLines = 1,
                    maxHeightInLines = Int.MAX_VALUE,
                ),
                outputTransformation = outputTransformation,
                onTextLayout = { getResult ->
                    textLayoutResult = getResult()
                },
                decorator = { innerTextField ->
                    val layout = textLayoutResult
                    val activeOffset = state.selection.end.coerceIn(0, state.text.length)
                    Box(
                        modifier = Modifier.drawBehind {
                            if (layout != null && activeOffset <= layout.layoutInput.text.length) {
                                val visualLine = layout.getLineForOffset(activeOffset)
                                val top = layout.getLineTop(visualLine)
                                val bottom = layout.getLineBottom(visualLine)
                                drawRect(
                                    color = palette.currentLineHighlight,
                                    topLeft = Offset(0f, top),
                                    size = Size(size.width, bottom - top),
                                )
                            }
                        },
                    ) {
                        innerTextField()
                    }
                },
            )
        }
    }
}

private fun KeyEvent.toKeyChordOrNull(): KeyChord? {
    val ctrlOrMeta = isCtrlPressed || isMetaPressed
    val keyName = when (key) {
        Key.Z -> "Z"
        Key.Y -> "Y"
        Key.A -> "A"
        Key.D -> "D"
        Key.Tab -> "TAB"
        Key.Slash -> "SLASH"
        else -> return null
    }
    return KeyChord(
        key = keyName,
        ctrlOrMeta = ctrlOrMeta,
        shift = isShiftPressed,
    )
}
