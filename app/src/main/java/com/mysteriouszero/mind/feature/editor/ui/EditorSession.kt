package com.mysteriouszero.mind.feature.editor.ui

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.text.TextRange
import com.mysteriouszero.mind.editor.core.EditorBufferOps
import com.mysteriouszero.mind.editor.core.EditorPreferences
import com.mysteriouszero.mind.editor.core.FindReplaceEngine
import com.mysteriouszero.mind.editor.core.HighlightSnapshot
import com.mysteriouszero.mind.editor.core.IncrementalHighlighter
import com.mysteriouszero.mind.editor.core.SearchMatch
import com.mysteriouszero.mind.editor.core.TextDocument
import com.mysteriouszero.mind.editor.core.TextPosition
import com.mysteriouszero.mind.feature.editor.data.DocumentDraftRepository
import com.mysteriouszero.mind.feature.editor.data.DraftDocument
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

/**
 * Authoritative editor state holder shared by [EditorViewModel] and unit tests.
 * All editing commands operate synchronously on [activeState] via [EditorBufferOps],
 * while [IncrementalHighlighter] runs asynchronously as derived presentation state.
 */
@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class EditorSession(
    private val draftRepository: DocumentDraftRepository,
    private val defaultDispatcher: CoroutineDispatcher,
    private val ioDispatcher: CoroutineDispatcher,
    private val scope: CoroutineScope,
) {
    private val userHighlighter = IncrementalHighlighter()
    private val benchmarkHighlighter = IncrementalHighlighter()
    private val highlightRevision = AtomicLong(0L)

    val textFieldState: TextFieldState = TextFieldState(initialText = INITIAL_SQL)

    private val _isRestoring = MutableStateFlow(true)
    val isRestoring: StateFlow<Boolean> = _isRestoring.asStateFlow()

    private val _benchmarkTextFieldState = MutableStateFlow<TextFieldState?>(null)
    val benchmarkTextFieldState: StateFlow<TextFieldState?> = _benchmarkTextFieldState.asStateFlow()

    private val _highlightSnapshot = MutableStateFlow(HighlightSnapshot.Empty)
    val highlightSnapshot: StateFlow<HighlightSnapshot> = _highlightSnapshot.asStateFlow()

    private val _cursorPosition = MutableStateFlow(TextPosition(0, 0))
    val cursorPosition: StateFlow<TextPosition> = _cursorPosition.asStateFlow()

    private val _preferences = MutableStateFlow(EditorPreferences())
    val preferences: StateFlow<EditorPreferences> = _preferences.asStateFlow()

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
        restoreDraftAndPreferences()
        observeTextForHighlighting()
        observeTextAndSelectionForAutoSave()
        observeSelectionForCursor()
        observeSearchMatches()
    }

    private fun restoreDraftAndPreferences() {
        scope.launch {
            try {
                val loadedPrefs = draftRepository.loadPreferences()
                _preferences.value = loadedPrefs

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
            } finally {
                isRestored = true
                _isRestoring.value = false
            }
        }
    }

    private fun observeTextForHighlighting() {
        scope.launch {
            snapshotFlow {
                val bench = _benchmarkTextFieldState.value
                val active = bench ?: textFieldState
                Triple(bench != null, active.text, highlightRevision.incrementAndGet())
            }
                .distinctUntilChanged { old, new ->
                    old.first == new.first && old.second == new.second
                }
                .mapLatest { (isBenchmark, textSeq, rev) ->
                    withContext(defaultDispatcher) {
                        val highlighter = if (isBenchmark) benchmarkHighlighter else userHighlighter
                        val doc = TextDocument.fromString(textSeq.toString())
                        val stats = highlighter.update(doc)
                        highlighter.snapshot(doc, stats, revision = rev)
                    }
                }
                .collect { snapshot ->
                    if (snapshot.revision >= _highlightSnapshot.value.revision) {
                        _highlightSnapshot.value = snapshot
                    }
                }
        }
    }

    private fun observeTextAndSelectionForAutoSave() {
        scope.launch {
            snapshotFlow {
                textFieldState.text to textFieldState.selection
            }
                .distinctUntilChanged()
                .debounce(500L)
                .collectLatest { (textSeq, sel) ->
                    if (!isRestored) return@collectLatest
                    val text = withContext(ioDispatcher) { textSeq.toString() }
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
        scope.launch {
            snapshotFlow {
                val active = _benchmarkTextFieldState.value ?: textFieldState
                EditorBufferOps.offsetToPosition(active.text, active.selection.end)
            }
                .distinctUntilChanged()
                .collect { pos ->
                    _cursorPosition.value = pos
                }
        }
    }

    private fun observeSearchMatches() {
        scope.launch {
            combine(
                snapshotFlow { activeState.text }.distinctUntilChanged(),
                _findQuery,
                _matchCase,
                _isFindVisible,
            ) { textSeq, query, caseSensitive, visible ->
                if (!visible || query.isEmpty()) {
                    emptyList()
                } else {
                    withContext(defaultDispatcher) {
                        FindReplaceEngine.findAll(textSeq, query, caseSensitive)
                    }
                }
            }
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

    fun updatePreferences(newPreferences: EditorPreferences) {
        _preferences.value = newPreferences
        scope.launch(NonCancellable) {
            draftRepository.savePreferences(newPreferences)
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
        if (_isRestoring.value) return
        val matches = FindReplaceEngine.findAll(activeState.text, _findQuery.value, _matchCase.value)
        _searchMatches.value = matches
        if (matches.isEmpty()) {
            _activeMatchIndex.value = -1
            return
        }
        val nextIdx = FindReplaceEngine.findNextIndex(matches, activeState.selection.max)
        _activeMatchIndex.value = nextIdx
        selectMatch(matches[nextIdx])
    }

    fun findPrevious() {
        if (_isRestoring.value) return
        val matches = FindReplaceEngine.findAll(activeState.text, _findQuery.value, _matchCase.value)
        _searchMatches.value = matches
        if (matches.isEmpty()) {
            _activeMatchIndex.value = -1
            return
        }
        val prevIdx = FindReplaceEngine.findPreviousIndex(matches, activeState.selection.min)
        _activeMatchIndex.value = prevIdx
        selectMatch(matches[prevIdx])
    }

    fun replaceCurrent() {
        if (_isRestoring.value) return
        val query = _findQuery.value
        if (query.isEmpty()) return
        val replacement = _replaceQuery.value
        val matchCaseValue = _matchCase.value

        var replacedEndOffset = -1
        activeState.edit {
            val matches = FindReplaceEngine.findAll(asCharSequence(), query, matchCaseValue)
            if (matches.isEmpty()) return@edit
            val idx = FindReplaceEngine.findNextIndex(matches, selection.min)
            val match = matches[idx]
            replace(match.start, match.end, replacement)
            replacedEndOffset = match.start + replacement.length
            selection = TextRange(match.start, replacedEndOffset)
        }

        if (replacedEndOffset >= 0) {
            val updatedMatches = FindReplaceEngine.findAll(activeState.text, query, matchCaseValue)
            _searchMatches.value = updatedMatches
            _activeMatchIndex.value = if (updatedMatches.isEmpty()) {
                -1
            } else {
                FindReplaceEngine.findNextIndex(updatedMatches, replacedEndOffset)
            }
        }
    }

    fun replaceAll() {
        if (_isRestoring.value) return
        val query = _findQuery.value
        if (query.isEmpty()) return
        val replacement = _replaceQuery.value
        val (updated, count) = FindReplaceEngine.replaceAll(
            text = activeState.text,
            query = query,
            replacement = replacement,
            matchCase = _matchCase.value,
        )
        if (count > 0) {
            activeState.edit {
                replace(0, length, updated)
                selection = TextRange(length)
            }
            _searchMatches.value = emptyList()
            _activeMatchIndex.value = -1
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
        if (_isRestoring.value) return
        val prefs = _preferences.value
        activeState.edit {
            val res = EditorBufferOps.indent(asCharSequence(), selection.min, selection.max, prefs)
            val edit = res.edit ?: return@edit
            replace(edit.start, edit.end, edit.replacement)
            selection = TextRange(
                res.newSelection.anchor.coerceIn(0, length),
                res.newSelection.active.coerceIn(0, length),
            )
        }
    }

    fun outdentSelection() {
        if (_isRestoring.value) return
        val prefs = _preferences.value
        activeState.edit {
            val res = EditorBufferOps.outdent(asCharSequence(), selection.min, selection.max, prefs)
            val edit = res.edit ?: return@edit
            replace(edit.start, edit.end, edit.replacement)
            selection = TextRange(
                res.newSelection.anchor.coerceIn(0, length),
                res.newSelection.active.coerceIn(0, length),
            )
        }
    }

    fun toggleLineComment() {
        if (_isRestoring.value) return
        activeState.edit {
            val res = EditorBufferOps.toggleLineComment(asCharSequence(), selection.min, selection.max)
            val edit = res.edit ?: return@edit
            replace(edit.start, edit.end, edit.replacement)
            selection = TextRange(
                res.newSelection.anchor.coerceIn(0, length),
                res.newSelection.active.coerceIn(0, length),
            )
        }
    }

    fun duplicateCurrentLine() {
        if (_isRestoring.value) return
        activeState.edit {
            val res = EditorBufferOps.duplicateLine(asCharSequence(), selection.end)
            val edit = res.edit ?: return@edit
            replace(edit.start, edit.end, edit.replacement)
            selection = TextRange(
                res.newSelection.anchor.coerceIn(0, length),
                res.newSelection.active.coerceIn(0, length),
            )
        }
    }

    fun selectCurrentLine() {
        if (_isRestoring.value) return
        activeState.edit {
            val sel = EditorBufferOps.selectLine(asCharSequence(), selection.end)
            selection = TextRange(sel.start.coerceIn(0, length), sel.end.coerceIn(0, length))
        }
    }

    fun flushDraft() {
        if (!isRestored) return
        val textSeq = textFieldState.text
        val sel = textFieldState.selection
        scope.launch(NonCancellable) {
            val text = withContext(ioDispatcher) { textSeq.toString() }
            draftRepository.saveDraft(
                DraftDocument(
                    text = text,
                    selectionStart = sel.start,
                    selectionEnd = sel.end,
                ),
            )
        }
    }

    fun flushDraftBlocking() {
        if (!isRestored) return
        val text = textFieldState.text.toString()
        val sel = textFieldState.selection
        runBlocking(ioDispatcher) {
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
        if (_isRestoring.value) return
        if (_benchmarkTextFieldState.value != null) {
            _benchmarkTextFieldState.value = null
            return
        }
        scope.launch {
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
