package com.mysteriouszero.mind.feature.editor.ui

import android.app.Application
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.text.TextRange
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mysteriouszero.mind.editor.core.HighlightSnapshot
import com.mysteriouszero.mind.editor.core.IncrementalHighlighter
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
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Holds [TextFieldState] in memory across configuration changes (no Bundle/Saveable serialization)
 * and persists the user's active document to [DocumentDraftRepository] on [Dispatchers.IO].
 * Benchmark buffers are kept completely isolated from the user's document, undo history, and draft storage.
 */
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

    @Volatile
    private var isRestored = false

    init {
        restoreDraft()
        observeTextForHighlighting()
        observeTextForAutoSave()
        observeSelectionForCursor()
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
            // Isolated TextFieldState starts with empty undo history and is never persisted.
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
