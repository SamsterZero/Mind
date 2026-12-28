package com.mysteriouszero.mind.feature.editor.ui

import android.app.Application
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.text.TextRange
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mysteriouszero.mind.editor.core.EditorPreferences
import com.mysteriouszero.mind.editor.core.FindReplaceEngine
import com.mysteriouszero.mind.editor.core.HighlightSnapshot
import com.mysteriouszero.mind.editor.core.IncrementalHighlighter
import com.mysteriouszero.mind.editor.core.SearchMatch
import com.mysteriouszero.mind.editor.core.SmartEditHelper
import com.mysteriouszero.mind.editor.core.TextDocument
import com.mysteriouszero.mind.editor.core.TextPosition
import com.mysteriouszero.mind.feature.editor.data.DocumentDraftRepository
import com.mysteriouszero.mind.feature.editor.data.DraftDocument
import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(FlowPreview::class)
class EditorViewModel(
    application: Application,
) : AndroidViewModel(application) {

    private val draftRepository = DocumentDraftRepository(
        draftsDir = File(application.filesDir, "drafts"),
    )
    private val defaultDispatcher: CoroutineDispatcher = Dispatchers.Default
    private val userHighlighter = IncrementalHighlighter()
    private val benchmarkHighlighter = IncrementalHighlighter()

    val textFieldState: TextFieldState = TextFieldState(initialText = INITIAL_SQL)

    private val _benchmarkTextFieldState = MutableStateFlow<TextFieldState?>(null)
    val benchmarkTextFieldState: StateFlow<TextFieldState?> = _benchmarkTextFieldState.asStateFlow()

    private val _highlightSnapshot = MutableStateFlow(HighlightSnapshot.Empty)
    val highlightSnapshot: StateFlow<HighlightSnapshot> = _highlightSnapshot.asStateFlow()

    private val _cursorPosition = MutableStateFlow(TextPosition(0, 0))
    val cursorPosition: StateFlow<TextPosition> = _cursorPosition.asStateFlow()

    private val _preferences = MutableStateFlow(EditorPreferences())
    val preferences: StateFlow<EditorPreferences> = _preferences.asStateFlow()

    // Find & Replace state
    private val _isFindVisible = MutableStateFlow(false)
    val isFindVisible: StateFlow<Boolean> = _isFindVisible.asStateFlow()

    private val _isReplaceVisible = MutableStateFlow(false)
    val isReplaceVisible: StateFlow<Boolean> = _isReplaceVisible.asStateFlow()

    private val _findQuery = MutableStateFlow("")
    val findQuery: StateFlow<String> = _findQuery.asStateFlow()

    private val _replaceQuery = MutableStateFlow("")
    val replaceQuery: StateFlow<String> = _replaceQuery.asStateFlow()

    private val _matchCase = MutableStateFlow(false)
    val matchCase: StateFlow<Boolean> = _matchCase.asStateFlow()

    private val _searchMatches = MutableStateFlow<List<SearchMatch>>(emptyList())
    val searchMatches: StateFlow<List<SearchMatch>> = _searchMatches.asStateFlow()

    private val _activeMatchIndex = MutableStateFlow(-1)
    val activeMatchIndex: StateFlow<Int> = _activeMatchIndex.asStateFlow()

    @Volatile
    private var isRestored = false

    val activeState: TextFieldState
        get() = _benchmarkTextFieldState.value ?: textFieldState

    init {
        restoreDraft()
        observeTextForHighlighting()
        observeTextForAutoSave()
        observeSelectionForCursor()
        observeSearchMatches()
    }

    private fun restoreDraft() {
        viewModelScope.launch {
            val saved = draftRepository.loadDraft()
            if (saved != null) {
                textFieldState.edit {
                    replace(0, length, saved.text)
                    selection = TextRange(
                        saved.selectionStart.coerceIn(0, length),
                        saved.selectionEnd.coerceIn(0, length),
                    )
                }
            }
            isRestored = true
        }
    }

    private fun observeTextForHighlighting() {
        viewModelScope.launch {
            snapshotFlow {
                val bench = _benchmarkTextFieldState.value
                val active = bench ?: textFieldState
                (bench != null) to active.text.toString()
            }
                .distinctUntilChanged()
                .map { (isBenchmark, text) ->
                    val highlighter = if (isBenchmark) benchmarkHighlighter else userHighlighter
                    val doc = TextDocument.fromString(text)
                    val stats = highlighter.update(doc)
                    highlighter.snapshot(doc, stats)
                }
                .flowOn(defaultDispatcher)
                .collect { snapshot ->
                    _highlightSnapshot.value = snapshot
                }
        }
    }

    private fun observeTextForAutoSave() {
        viewModelScope.launch {
            snapshotFlow { textFieldState.text.toString() }
                .distinctUntilChanged()
                .debounce(500L)
                .collectLatest { text ->
                    if (!isRestored) return@collectLatest
                    val sel = textFieldState.selection
                    draftRepository.saveDraft(
                        DraftDocument(
                            text = text,
                            selectionStart = sel.start,
                            selectionEnd = sel.end,
                        ),
                    )
                }
        }
    }

    private fun observeSelectionForCursor() {
        viewModelScope.launch {
            snapshotFlow {
                val active = _benchmarkTextFieldState.value ?: textFieldState
                active.selection.end
            }
                .distinctUntilChanged()
                .collect { offset ->
                    val doc = _highlightSnapshot.value.document
                    _cursorPosition.value = doc.offsetToPosition(offset)
                }
        }
    }

    private fun observeSearchMatches() {
        viewModelScope.launch {
            combine(
                _highlightSnapshot.map { it.document.text }.distinctUntilChanged(),
                _findQuery,
                _matchCase,
                _isFindVisible,
            ) { text, query, caseSensitive, visible ->
                if (!visible || query.isEmpty()) {
                    emptyList()
                } else {
                    FindReplaceEngine.findAll(text, query, caseSensitive)
                }
            }
                .flowOn(defaultDispatcher)
                .collect { matches ->
                    _searchMatches.value = matches
                    _activeMatchIndex.value = if (matches.isEmpty()) {
                        -1
                    } else {
                        FindReplaceEngine.findNextIndex(matches, activeState.selection.min)
                    }
                }
        }
    }

    fun openFind(showReplace: Boolean = false) {
        _isFindVisible.value = true
        if (showReplace) _isReplaceVisible.value = true
    }

    fun closeFind() {
        _isFindVisible.value = false
        _isReplaceVisible.value = false
    }

    fun toggleReplaceVisible() {
        _isReplaceVisible.value = !_isReplaceVisible.value
    }

    fun updateFindQuery(query: String) {
        _findQuery.value = query
    }

    fun updateReplaceQuery(query: String) {
        _replaceQuery.value = query
    }

    fun toggleMatchCase() {
        _matchCase.value = !_matchCase.value
    }

    fun findNext() {
        val matches = _searchMatches.value
        if (matches.isEmpty()) return
        val nextIdx = FindReplaceEngine.findNextIndex(matches, activeState.selection.max)
        _activeMatchIndex.value = nextIdx
        selectMatch(matches[nextIdx])
    }

    fun findPrevious() {
        val matches = _searchMatches.value
        if (matches.isEmpty()) return
        val prevIdx = FindReplaceEngine.findPreviousIndex(matches, activeState.selection.min)
        _activeMatchIndex.value = prevIdx
        selectMatch(matches[prevIdx])
    }

    fun replaceCurrent() {
        val matches = _searchMatches.value
        val idx = _activeMatchIndex.value
        if (matches.isEmpty() || idx !in matches.indices) return
        val match = matches[idx]
        val replacement = _replaceQuery.value
        activeState.edit {
            if (match.end <= length) {
                replace(match.start, match.end, replacement)
                selection = TextRange(match.start, match.start + replacement.length)
            }
        }
    }

    fun replaceAll() {
        val query = _findQuery.value
        if (query.isEmpty()) return
        val replacement = _replaceQuery.value
        val (updated, count) = FindReplaceEngine.replaceAll(
            text = activeState.text.toString(),
            query = query,
            replacement = replacement,
            matchCase = _matchCase.value,
        )
        if (count > 0) {
            activeState.edit {
                replace(0, length, updated)
            }
        }
    }

    private fun selectMatch(match: SearchMatch) {
        activeState.edit {
            if (match.end <= length) {
                selection = TextRange(match.start, match.end)
            }
        }
    }

    fun indentSelection() {
        val state = activeState
        val indent = _preferences.value.indentUnit()
        val doc = _highlightSnapshot.value.document
        state.edit {
            if (selection.collapsed) {
                replace(selection.min, selection.max, indent)
                return@edit
            }
            val lineRange = selectedLineRange(doc, selection.min, selection.max)
            val blockStart = doc.lineStartOffset(lineRange.first)
            val blockEnd = doc.lineEndOffset(lineRange.last, includeNewline = false).coerceAtMost(length)
            val lines = lineRange.map { indent + doc.lineText(it) }
            val replacement = lines.joinToString("\n")
            replace(blockStart, blockEnd, replacement)
            selection = TextRange(blockStart, blockStart + replacement.length)
        }
    }

    fun outdentSelection() {
        val state = activeState
        val tabSize = _preferences.value.tabSize
        val doc = _highlightSnapshot.value.document
        state.edit {
            val lineRange = selectedLineRange(doc, selection.min, selection.max)
            val blockStart = doc.lineStartOffset(lineRange.first)
            val blockEnd = doc.lineEndOffset(lineRange.last, includeNewline = false).coerceAtMost(length)
            var changed = false
            val updatedLines = lineRange.map { lineIdx ->
                val line = doc.lineText(lineIdx)
                val spacesToRemove = if (line.startsWith("\t")) {
                    1
                } else {
                    line.take(tabSize).takeWhile { it == ' ' }.length
                }
                if (spacesToRemove > 0) {
                    changed = true
                    line.substring(spacesToRemove)
                } else {
                    line
                }
            }
            if (changed) {
                val replacement = updatedLines.joinToString("\n")
                replace(blockStart, blockEnd, replacement)
                selection = TextRange(blockStart, blockStart + replacement.length)
            }
        }
    }

    fun toggleLineComment() {
        val state = activeState
        val doc = _highlightSnapshot.value.document
        state.edit {
            val lineRange = selectedLineRange(doc, selection.min, selection.max)
            val blockStart = doc.lineStartOffset(lineRange.first)
            val blockEnd = doc.lineEndOffset(lineRange.last, includeNewline = false).coerceAtMost(length)
            val lines = lineRange.map { doc.lineText(it) }
            val allCommented = lines.all { it.trimStart().startsWith("--") }
            val updated = if (allCommented) {
                lines.map { line ->
                    val idx = line.indexOf("--")
                    if (idx >= 0) {
                        val after = if (idx + 2 < line.length && line[idx + 2] == ' ') idx + 3 else idx + 2
                        line.removeRange(idx, after)
                    } else {
                        line
                    }
                }
            } else {
                lines.map { "-- $it" }
            }
            val replacement = updated.joinToString("\n")
            replace(blockStart, blockEnd, replacement)
            selection = TextRange(blockStart, blockStart + replacement.length)
        }
    }

    fun duplicateCurrentLine() {
        val state = activeState
        val doc = _highlightSnapshot.value.document
        state.edit {
            val line = doc.offsetToPosition(selection.end).line
            val lineText = doc.lineText(line)
            val lineEnd = doc.lineEndOffset(line, includeNewline = false).coerceAtMost(length)
            val insertion = "\n$lineText"
            replace(lineEnd, lineEnd, insertion)
            selection = TextRange(lineEnd + insertion.length)
        }
    }

    fun selectCurrentLine() {
        val state = activeState
        val doc = _highlightSnapshot.value.document
        state.edit {
            val range = SmartEditHelper.selectLineRange(doc, selection.end)
            selection = TextRange(range.start.coerceIn(0, length), range.end.coerceIn(0, length))
        }
    }

    private fun selectedLineRange(doc: TextDocument, start: Int, end: Int): IntRange {
        val startLine = doc.offsetToPosition(start).line
        if (start == end) return startLine..startLine
        val endPos = doc.offsetToPosition(end)
        val endLine = if (endPos.column == 0 && endPos.line > startLine) {
            endPos.line - 1
        } else {
            endPos.line
        }
        return startLine..endLine
    }

    fun flushDraft() {
        if (!isRestored) return
        val text = textFieldState.text.toString()
        val sel = textFieldState.selection
        viewModelScope.launch(NonCancellable) {
            draftRepository.saveDraft(
                DraftDocument(
                    text = text,
                    selectionStart = sel.start,
                    selectionEnd = sel.end,
                ),
            )
        }
    }

    fun toggleBenchmark5kLines() {
        if (_benchmarkTextFieldState.value != null) {
            _benchmarkTextFieldState.value = null
            return
        }
        viewModelScope.launch {
            val sample = withContext(defaultDispatcher) {
                generateLargeSampleSql(5000)
            }
            _benchmarkTextFieldState.value = TextFieldState(initialText = sample)
        }
    }

    private fun generateLargeSampleSql(lines: Int): String = buildString(lines * 56) {
        appendLine("-- Generated $lines-line SQLite benchmark query (isolated buffer)")
        for (i in 1..lines) {
            append("SELECT id, name, ROUND(score * 1.5, 2) FROM users WHERE id = ")
            append(i)
            append(" AND status = 'active';\n")
        }
    }

    override fun onCleared() {
        if (isRestored) {
            val text = textFieldState.text.toString()
            val sel = textFieldState.selection
            kotlinx.coroutines.runBlocking(Dispatchers.IO) {
                draftRepository.saveDraft(
                    DraftDocument(
                        text = text,
                        selectionStart = sel.start,
                        selectionEnd = sel.end,
                    ),
                )
            }
        }
        super.onCleared()
    }

    companion object {
        private val INITIAL_SQL = """
-- Mind SQL Editor
SELECT
    id,
    name,
    email
FROM users
WHERE active = 1
ORDER BY name;
""".trimIndent()
    }
}
