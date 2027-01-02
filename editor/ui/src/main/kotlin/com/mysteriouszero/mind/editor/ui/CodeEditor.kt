package com.mysteriouszero.mind.editor.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.delete
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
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
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mysteriouszero.mind.editor.core.BracketMatch
import com.mysteriouszero.mind.editor.core.DefaultKeyBindings
import com.mysteriouszero.mind.editor.core.EditorCommand
import com.mysteriouszero.mind.editor.core.EditorPreferences
import com.mysteriouszero.mind.editor.core.GutterMetrics
import com.mysteriouszero.mind.editor.core.KeyChord
import com.mysteriouszero.mind.editor.core.SearchMatch
import com.mysteriouszero.mind.editor.core.SmartEditHelper
import com.mysteriouszero.mind.editor.language.api.DiagnosticSeverity
import com.mysteriouszero.mind.editor.language.api.EditorDiagnostic
import com.mysteriouszero.mind.editor.language.api.HighlightSnapshot

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CodeEditor(
    state: TextFieldState,
    highlightSnapshot: State<HighlightSnapshot>,
    enabled: Boolean = true,
    preferences: EditorPreferences = EditorPreferences(),
    searchMatches: State<List<SearchMatch>> = remember { mutableStateOf(emptyList()) },
    activeMatchIndex: State<Int> = remember { mutableIntStateOf(-1) },
    diagnostics: State<List<EditorDiagnostic>> = remember { mutableStateOf(emptyList()) },
    bracketMatch: State<BracketMatch?> = remember { mutableStateOf(null) },
    transientHighlightRange: State<TextRange?> = remember { mutableStateOf(null) },
    onCommand: (EditorCommand) -> Boolean = { false },
    modifier: Modifier = Modifier,
    topContentPadding: Dp = 0.dp,
    bottomContentPadding: Dp = 0.dp,
    themeColors: EditorThemeColors = LocalEditorThemeColors.current,
    palette: SyntaxPalette = themeColors.syntax,
    gutterGlassRenderer: (
        @Composable (
            content: @Composable (sourceModifier: Modifier) -> Unit,
            gutter: @Composable (surfaceModifier: Modifier) -> Unit,
        ) -> Unit
    )? = null,
) {
    val defaultRenderer: @Composable (
        @Composable (Modifier) -> Unit,
        @Composable (Modifier) -> Unit,
    ) -> Unit = { content, gutter ->
        Box(modifier = Modifier.fillMaxSize()) {
            content(Modifier)
            gutter(Modifier.background(themeColors.editorBackground.copy(alpha = 0.9f)))
        }
    }
    val renderWithGlass = gutterGlassRenderer ?: defaultRenderer
    var textLayoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }
    var viewportWidthPx by remember { mutableIntStateOf(0) }
    var viewportHeightPx by remember { mutableIntStateOf(0) }
    var isFocused by remember { mutableStateOf(false) }

    val verticalScroll = rememberScrollState()
    val horizontalScroll = rememberScrollState()

    val snapshot = highlightSnapshot.value
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val topPaddingPx = with(density) { topContentPadding.toPx() }
    val bottomPaddingPx = with(density) { bottomContentPadding.toPx() }
    val verticalBringIntoViewSpec = remember(topPaddingPx, bottomPaddingPx) {
        OverlayAwareBringIntoViewSpec(
            topObstructionPx = topPaddingPx,
            bottomObstructionPx = bottomPaddingPx,
        )
    }

    LaunchedEffect(viewportHeightPx, topPaddingPx, bottomPaddingPx, isFocused) {
        if (!isFocused || viewportHeightPx <= 0) return@LaunchedEffect
        val layout = textLayoutResult ?: return@LaunchedEffect
        val textLen = layout.layoutInput.text.length
        val offset = state.selection.end.coerceIn(0, textLen)
        val line = layout.getLineForOffset(offset)
        val caretTopInViewport = topPaddingPx + layout.getLineTop(line) - verticalScroll.value
        val caretHeight = (layout.getLineBottom(line) - layout.getLineTop(line)).coerceAtLeast(1f)
        val delta = verticalBringIntoViewSpec.calculateScrollDistance(
            offset = caretTopInViewport,
            size = caretHeight,
            containerSize = viewportHeightPx.toFloat(),
        )
        if (kotlin.math.abs(delta) > 0.5f) {
            verticalScroll.scrollBy(delta)
        }
    }
    val digitCount = GutterMetrics.digitCount(snapshot.document.lineCount)

    val gutterWidth = remember(digitCount, density) {
        with(density) {
            textMeasurer.measure(
                text = AnnotatedString("9".repeat(digitCount)),
                style = TextStyle(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 14.sp,
                ),
            ).size.width.toDp() + 8.dp
        }
    }

    val defaultTextColor = themeColors.editorForeground
    val matchBg = themeColors.warningDiagnostic.copy(alpha = 0.28f)
    val activeMatchBg = themeColors.warningDiagnostic.copy(alpha = 0.55f)
    val bracketMatchBg = themeColors.primary.copy(alpha = 0.22f)
    val bracketMismatchBg = themeColors.errorDiagnostic.copy(alpha = 0.28f)
    val transientHighlightBg = themeColors.primary.copy(alpha = 0.18f)
    val errorColor = themeColors.errorDiagnostic
    val warningColor = themeColors.warningDiagnostic

    val inputTransformation = remember(preferences) {
        InputTransformation {
            if (changes.changeCount != 1) return@InputTransformation
            val insertedRange = changes.getRange(0)
            val origRange = changes.getOriginalRange(0)
            when (
                val action = resolveSmartEditAction(
                    originalText = originalText,
                    originalSelection = originalSelection,
                    currentText = asCharSequence(),
                    origRange = origRange,
                    insertedRange = insertedRange,
                    preferences = preferences,
                )
            ) {
                is SmartEditAction.AutoIndent -> {
                    replace(action.insertAt, action.insertAt, action.insertion)
                    selection = TextRange(action.cursorOffset)
                }
                is SmartEditAction.SkipClosing -> {
                    delete(action.deleteStart, action.deleteEnd)
                    selection = TextRange(action.cursorOffset)
                }
                is SmartEditAction.AutoClose -> {
                    replace(action.insertAt, action.insertAt, action.closing.toString())
                    selection = TextRange(action.cursorOffset)
                }
                is SmartEditAction.DeleteEmptyPair -> {
                    delete(action.deleteStart, action.deleteEnd)
                }
                SmartEditAction.None -> Unit
            }
        }
    }

    val outputTransformation = remember(palette, themeColors, topPaddingPx) {
        OutputTransformation {
            val currentSnapshot = highlightSnapshot.value
            val doc = currentSnapshot.document
            val layout = textLayoutResult
            val (visStart, visEnd) = if (layout != null && viewportHeightPx > 0 && layout.lineCount > 0) {
                val topY = (verticalScroll.value - topPaddingPx).coerceAtLeast(0f)
                val bottomY = (topY + viewportHeightPx).coerceAtLeast(topY + 1f)
                val firstLine = layout.getLineForVerticalPosition(topY).coerceIn(0, layout.lineCount - 1)
                val lastLine = layout.getLineForVerticalPosition(bottomY).coerceIn(firstLine, layout.lineCount - 1)
                layout.getLineStart(firstLine) to layout.getLineEnd(lastLine)
            } else {
                0 to minOf(length, 4096)
            }

            val tokens = currentSnapshot.tokensInRange(
                startOffset = visStart.coerceIn(0, doc.length),
                endOffset = visEnd.coerceIn(0, doc.length),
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

            val currentMatches = searchMatches.value
            val currentActiveIdx = activeMatchIndex.value
            for (i in currentMatches.indices) {
                val match = currentMatches[i]
                if (match.end <= visStart || match.start >= visEnd) continue
                if (match.end <= length && match.start < match.end) {
                    addStyle(
                        SpanStyle(background = if (i == currentActiveIdx) activeMatchBg else matchBg),
                        match.start,
                        match.end,
                    )
                }
            }

            val currentTransientRange = transientHighlightRange.value
            if (currentTransientRange != null) {
                val start = currentTransientRange.start.coerceIn(0, length)
                val end = currentTransientRange.end.coerceIn(0, length)
                if (end > start) {
                    addStyle(
                        SpanStyle(background = transientHighlightBg),
                        start,
                        end,
                    )
                }
            }

            val currentBracket = bracketMatch.value
            if (currentBracket != null) {
                val bg = if (currentBracket.isMatched) bracketMatchBg else bracketMismatchBg
                if (currentBracket.openOffset in 0 until length) {
                    addStyle(
                        SpanStyle(background = bg, fontWeight = FontWeight.Bold),
                        currentBracket.openOffset,
                        currentBracket.openOffset + 1,
                    )
                }
                if (currentBracket.isMatched &&
                    currentBracket.closeOffset != currentBracket.openOffset &&
                    currentBracket.closeOffset in 0 until length
                ) {
                    addStyle(
                        SpanStyle(background = bg, fontWeight = FontWeight.Bold),
                        currentBracket.closeOffset,
                        currentBracket.closeOffset + 1,
                    )
                }
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(themeColors.editorBackground),
    ) {
        renderWithGlass(
            { sourceModifier ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(sourceModifier)
                        .padding(start = 12.dp + gutterWidth + 16.dp)
                        .clipToBounds()
                        .onSizeChanged {
                            viewportWidthPx = it.width
                            viewportHeightPx = it.height
                        }
                        .horizontalScroll(horizontalScroll)
                        .onPreviewKeyEvent { keyEvent ->
                            if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            val chord = keyEvent.toKeyChordOrNull() ?: return@onPreviewKeyEvent false
                            val cmd = DefaultKeyBindings.resolve(chord) ?: return@onPreviewKeyEvent false
                            when (cmd) {
                                EditorCommand.UNDO -> {
                                    state.undoState.undo()
                                    true
                                }
                                EditorCommand.REDO -> {
                                    state.undoState.redo()
                                    true
                                }
                                else -> onCommand(cmd)
                            }
                        },
                ) {
                    CompositionLocalProvider(
                        LocalTextSelectionColors provides TextSelectionColors(
                            handleColor = themeColors.cursor,
                            backgroundColor = themeColors.selection,
                        ),
                        LocalBringIntoViewSpec provides verticalBringIntoViewSpec,
                    ) {
                        BasicTextField(
                            state = state,
                            enabled = enabled,
                            modifier = Modifier
                                .fillMaxSize()
                                .defaultMinSize(minWidth = with(density) { viewportWidthPx.toDp() })
                                .onFocusChanged { isFocused = it.isFocused }
                                .verticalScroll(verticalScroll)
                                .padding(
                                    top = topContentPadding,
                                    bottom = bottomContentPadding,
                                    end = 12.dp,
                                ),
                            textStyle = TextStyle(
                                color = defaultTextColor,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 14.sp,
                                lineHeight = 22.sp,
                            ),
                            cursorBrush = SolidColor(themeColors.cursor),
                            lineLimits = TextFieldLineLimits.MultiLine(
                                minHeightInLines = 1,
                                maxHeightInLines = Int.MAX_VALUE,
                            ),
                            inputTransformation = inputTransformation,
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
                                        if (layout != null) {
                                            val layoutLen = layout.layoutInput.text.length
                                            for (diag in diagnostics.value) {
                                                val start = diag.startOffset.coerceIn(0, layoutLen)
                                                val end = diag.endOffset.coerceIn(start, layoutLen)
                                                if (start >= layoutLen) continue
                                                val line = layout.getLineForOffset(start)
                                                val lineEnd = minOf(end, layout.getLineEnd(line, visibleEnd = true))
                                                val startBox = layout.getHorizontalPosition(start, usePrimaryDirection = true)
                                                val endBox = if (lineEnd > start) {
                                                    layout.getHorizontalPosition(lineEnd, usePrimaryDirection = true)
                                                } else {
                                                    startBox + 8f
                                                }
                                                val underlineY = layout.getLineBottom(line) - 2f
                                                val lineColor = when (diag.severity) {
                                                    DiagnosticSeverity.ERROR -> errorColor
                                                    DiagnosticSeverity.WARNING -> warningColor
                                                    DiagnosticSeverity.INFO -> themeColors.information
                                                }
                                                drawLine(
                                                    color = lineColor,
                                                    start = Offset(startBox, underlineY),
                                                    end = Offset(maxOf(endBox, startBox + 8f), underlineY),
                                                    strokeWidth = 2.5f,
                                                )
                                            }
                                        }
                                    },
                                ) {
                                    innerTextField()
                                }
                            },
                        )
                    }
                }
            },
            { surfaceModifier ->
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .width(12.dp + gutterWidth + 8.dp)
                        .fillMaxHeight()
                        .then(surfaceModifier)
                        .padding(
                            start = 12.dp,
                            end = 8.dp,
                        ),
                ) {
                    LineNumberGutter(
                        document = snapshot.document,
                        textLayout = textLayoutResult,
                        scrollOffset = verticalScroll.value,
                        color = themeColors.lineNumbers,
                        modifier = Modifier.fillMaxSize(),
                        topPaddingPx = topPaddingPx,
                    )
                }
            },
        )
    }
}

private fun KeyEvent.toKeyChordOrNull(): KeyChord? {
    val ctrlOrMeta = isCtrlPressed || isMetaPressed
    val keyName = when (key) {
        Key.Z -> "Z"
        Key.Y -> "Y"
        Key.A -> "A"
        Key.D -> "D"
        Key.F -> "F"
        Key.H -> "H"
        Key.L -> "L"
        Key.Tab -> "TAB"
        Key.Slash -> "SLASH"
        else -> return null
    }
    return KeyChord(
        key = keyName,
        ctrlOrMeta = ctrlOrMeta,
        shift = isShiftPressed,
        alt = isAltPressed,
    )
}

internal sealed interface SmartEditAction {
    data class AutoIndent(
        val insertAt: Int,
        val insertion: String,
        val cursorOffset: Int,
    ) : SmartEditAction

    data class SkipClosing(
        val deleteStart: Int,
        val deleteEnd: Int,
        val cursorOffset: Int,
    ) : SmartEditAction

    data class AutoClose(
        val insertAt: Int,
        val closing: Char,
        val cursorOffset: Int,
    ) : SmartEditAction

    data class DeleteEmptyPair(
        val deleteStart: Int,
        val deleteEnd: Int,
    ) : SmartEditAction

    data object None : SmartEditAction
}

internal fun resolveSmartEditAction(
    originalText: CharSequence,
    originalSelection: TextRange,
    currentText: CharSequence,
    origRange: TextRange,
    insertedRange: TextRange,
    preferences: EditorPreferences,
): SmartEditAction {
    if (!originalSelection.collapsed) return SmartEditAction.None

    val insertedLen = insertedRange.length
    val origLen = origRange.length

    val isSingleCharAppend = insertedLen == origLen + 1 &&
        insertedRange.end > insertedRange.start &&
        (
            origLen == 0 ||
                currentText.subSequence(insertedRange.start, insertedRange.end - 1).toString() ==
                originalText.subSequence(origRange.start, origRange.end).toString()
            )

    if (isSingleCharAppend) {
        val appendedIdx = insertedRange.end - 1
        val ch = currentText[appendedIdx]
        val after = insertedRange.end

        if (preferences.autoIndent && ch == '\n') {
            val baseIndent = SmartEditHelper.leadingIndentAt(currentText, appendedIdx)
            val indent = SmartEditHelper.newlineIndentAt(currentText, appendedIdx, preferences)
            var prevNonWsIdx = appendedIdx - 1
            while (prevNonWsIdx >= 0 && (currentText[prevNonWsIdx] == ' ' || currentText[prevNonWsIdx] == '\t')) {
                prevNonWsIdx--
            }
            val prevNonWs = if (prevNonWsIdx >= 0 && currentText[prevNonWsIdx] != '\n') {
                currentText[prevNonWsIdx]
            } else {
                null
            }
            val betweenBrackets = prevNonWs != null &&
                after < currentText.length &&
                SmartEditHelper.isAutoPair(prevNonWs, currentText[after]) &&
                (prevNonWs == '{' || prevNonWs == '(')

            return if (betweenBrackets) {
                SmartEditAction.AutoIndent(
                    insertAt = after,
                    insertion = "$indent\n$baseIndent",
                    cursorOffset = after + indent.length,
                )
            } else if (indent.isNotEmpty()) {
                SmartEditAction.AutoIndent(
                    insertAt = after,
                    insertion = indent,
                    cursorOffset = after + indent.length,
                )
            } else {
                SmartEditAction.None
            }
        }

        if (preferences.autoClosePairs) {
            if (SmartEditHelper.isClosingDelimiter(ch) && after < currentText.length && currentText[after] == ch) {
                return SmartEditAction.SkipClosing(
                    deleteStart = appendedIdx,
                    deleteEnd = after,
                    cursorOffset = appendedIdx + 1,
                )
            }
            val closing = SmartEditHelper.matchingCloseFor(ch)
            if (closing != null && SmartEditHelper.shouldAutoClose(currentText, appendedIdx, ch)) {
                return SmartEditAction.AutoClose(
                    insertAt = after,
                    closing = closing,
                    cursorOffset = after,
                )
            }
        }
        return SmartEditAction.None
    }

    val isSingleCharDelete = origLen == insertedLen + 1 &&
        origRange.end > origRange.start &&
        (
            insertedLen == 0 ||
                currentText.subSequence(insertedRange.start, insertedRange.end).toString() ==
                originalText.subSequence(origRange.start, origRange.end - 1).toString()
            )
    if (preferences.autoClosePairs && isSingleCharDelete) {
        val deletedChar = originalText[origRange.end - 1]
        val cursor = insertedRange.end
        if (cursor < currentText.length && SmartEditHelper.isAutoPair(deletedChar, currentText[cursor])) {
            return SmartEditAction.DeleteEmptyPair(deleteStart = cursor, deleteEnd = cursor + 1)
        }
    }
    return SmartEditAction.None
}
