package com.mysteriouszero.mind.feature.editor.ui

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.text.TextRange
import com.mysteriouszero.mind.editor.core.BracketMatch
import com.mysteriouszero.mind.editor.core.EditorBufferOps
import com.mysteriouszero.mind.editor.core.EditorPreferences
import com.mysteriouszero.mind.editor.core.FindReplaceEngine
import com.mysteriouszero.mind.editor.core.SearchMatch
import com.mysteriouszero.mind.editor.language.api.CompletionItem
import com.mysteriouszero.mind.editor.language.api.EditorDiagnostic
import com.mysteriouszero.mind.editor.language.api.HighlightSnapshot
import com.mysteriouszero.mind.editor.language.api.SchemaCompletionSource
import com.mysteriouszero.mind.editor.language.runtime.IncrementalHighlighter
import com.mysteriouszero.mind.feature.editor.language.SqlBeautifyOptions
import com.mysteriouszero.mind.feature.editor.language.SqlDialectProfile
import com.mysteriouszero.mind.feature.editor.language.SqlLanguageIntelligence
import com.mysteriouszero.mind.feature.editor.language.SqlLexer
import com.mysteriouszero.mind.feature.editor.language.SqlUglifyOptions
import com.mysteriouszero.mind.editor.core.TextDocument
import com.mysteriouszero.mind.editor.core.TextPosition
import com.mysteriouszero.mind.feature.editor.data.DocumentDraftRepository
import com.mysteriouszero.mind.feature.editor.data.PersistedTab
import com.mysteriouszero.mind.feature.editor.data.SqlFormattingPreferencesStore
import com.mysteriouszero.mind.feature.editor.data.SqlFormattingSettings
import com.mysteriouszero.mind.feature.editor.data.WorkspaceTabsState
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CancellationException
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
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

data class EditorTab(
    val id: String,
    val title: String,
    val isDirty: Boolean = false,
)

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
    private var languageIntelligence: SqlLanguageIntelligence = SqlLanguageIntelligence(),
    private val formattingPreferencesStore: SqlFormattingPreferencesStore? = null,
) {
    private val userHighlighter = IncrementalHighlighter(SqlLexer)
    private val benchmarkHighlighter = IncrementalHighlighter(SqlLexer)
    private val highlightRevision = AtomicLong(0L)
    private val nextTabCounter = AtomicInteger(1)

    private val tabStates = LinkedHashMap<String, TextFieldState>()
    private val savedSnapshots = HashMap<String, String>()

    private val initialTabState = TextFieldState(initialText = INITIAL_SQL)

    private val _tabs = MutableStateFlow(listOf(EditorTab(id = "tab_1", title = "Query1", isDirty = false)))
    val tabs: StateFlow<List<EditorTab>> = _tabs.asStateFlow()

    private val _activeTabId = MutableStateFlow("tab_1")
    val activeTabId: StateFlow<String> = _activeTabId.asStateFlow()

    private val _activeTextFieldState = MutableStateFlow(initialTabState)
    val activeTextFieldState: StateFlow<TextFieldState> = _activeTextFieldState.asStateFlow()

    private val _pendingCloseTabId = MutableStateFlow<String?>(null)
    val pendingCloseTabId: StateFlow<String?> = _pendingCloseTabId.asStateFlow()

    val textFieldState: TextFieldState
        get() = _activeTextFieldState.value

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

    private val _schemaCompletionSource = MutableStateFlow(SchemaCompletionSource())
    private val _completionsDismissedAtOffset = MutableStateFlow<Int?>(null)

    private val _completionItems = MutableStateFlow<List<CompletionItem>>(emptyList())
    val completionItems: StateFlow<List<CompletionItem>> = _completionItems.asStateFlow()

    private val _diagnostics = MutableStateFlow<List<EditorDiagnostic>>(emptyList())
    val diagnostics: StateFlow<List<EditorDiagnostic>> = _diagnostics.asStateFlow()

    private val _bracketMatch = MutableStateFlow<BracketMatch?>(null)
    val bracketMatch: StateFlow<BracketMatch?> = _bracketMatch.asStateFlow()

    private val _beautifyOptions = MutableStateFlow(SqlBeautifyOptions())
    val beautifyOptions: StateFlow<SqlBeautifyOptions> = _beautifyOptions.asStateFlow()

    private val _uglifyOptions = MutableStateFlow(SqlUglifyOptions())
    val uglifyOptions: StateFlow<SqlUglifyOptions> = _uglifyOptions.asStateFlow()

    private val _dialectProfile = MutableStateFlow(SqlDialectProfile.SQLITE)
    private val _isSqlLanguageMode = MutableStateFlow(true)
    val isSqlLanguageMode: StateFlow<Boolean> = _isSqlLanguageMode.asStateFlow()

    private val formattingSaveMutex = Mutex()
    private var beautifyModifiedByUser = false
    private var uglifyModifiedByUser = false

    @Volatile
    private var isRestored = false

    val activeState: TextFieldState
        get() = _benchmarkTextFieldState.value ?: textFieldState

    init {
        tabStates["tab_1"] = initialTabState
        savedSnapshots["tab_1"] = INITIAL_SQL
        restoreDraftAndPreferences()
        observeTextForHighlighting()
        observeTextAndSelectionForAutoSave()
        observeSelectionForCursor()
        observeSearchMatches()
        observeActiveTabDirtyState()
        observeLanguageIntelligence()
    }

    private fun restoreDraftAndPreferences() {
        scope.launch {
            try {
                val loadedPrefs = draftRepository.loadPreferences()
                _preferences.value = loadedPrefs
                formattingPreferencesStore?.load()?.let { formatting ->
                    if (!beautifyModifiedByUser) {
                        _beautifyOptions.value = formatting.beautify
                    }
                    if (!uglifyModifiedByUser) {
                        _uglifyOptions.value = formatting.uglify
                    }
                }

                val savedWorkspace = draftRepository.loadWorkspaceTabs()
                if (savedWorkspace != null && savedWorkspace.tabs.isNotEmpty()) {
                    tabStates.clear()
                    savedSnapshots.clear()
                    val restoredTabs = ArrayList<EditorTab>(savedWorkspace.tabs.size)
                    for (persisted in savedWorkspace.tabs) {
                        val state = TextFieldState(
                            initialText = persisted.text,
                            initialSelection = TextRange(
                                persisted.selectionStart.coerceIn(0, persisted.text.length),
                                persisted.selectionEnd.coerceIn(0, persisted.text.length),
                            ),
                        )
                        tabStates[persisted.id] = state
                        if (!persisted.isDirty) {
                            savedSnapshots[persisted.id] = persisted.text
                        }
                        restoredTabs.add(
                            EditorTab(
                                id = persisted.id,
                                title = persisted.title,
                                isDirty = persisted.isDirty,
                            ),
                        )
                        val numericSuffix = persisted.id.removePrefix("tab_").toIntOrNull()
                        if (numericSuffix != null && numericSuffix >= nextTabCounter.get()) {
                            nextTabCounter.set(numericSuffix + 1)
                        }
                    }
                    _tabs.value = restoredTabs
                    val activeId = savedWorkspace.activeTabId
                    _activeTabId.value = activeId
                    _activeTextFieldState.value = tabStates[activeId] ?: tabStates.values.first()
                }
            } finally {
                isRestored = true
                _isRestoring.value = false
            }
        }
    }

    private fun observeActiveTabDirtyState() {
        scope.launch {
            combine(_activeTabId, _activeTextFieldState) { tabId, state -> tabId to state }
                .flatMapLatest { (tabId, state) ->
                    snapshotFlow { tabId to state.text }
                }
                .distinctUntilChanged()
                .collect { (tabId, textSeq) ->
                    if (!isRestored) return@collect
                    val baseline = savedSnapshots[tabId]
                    val dirty = baseline == null || baseline.length != textSeq.length || !baseline.contentEquals(textSeq)
                    val currentTabs = _tabs.value
                    val idx = currentTabs.indexOfFirst { it.id == tabId }
                    if (idx >= 0 && currentTabs[idx].isDirty != dirty) {
                        _tabs.value = currentTabs.toMutableList().also {
                            it[idx] = it[idx].copy(isDirty = dirty)
                        }
                    }
                }
        }
    }

    private fun observeTextForHighlighting() {
        scope.launch {
            combine(
                _activeTextFieldState,
                _benchmarkTextFieldState,
                _isSqlLanguageMode,
                _dialectProfile,
            ) { activeTab, bench, isSqlMode, dialectProfile ->
                Triple(bench != null, bench ?: activeTab, isSqlMode to dialectProfile)
            }
                .flatMapLatest { (isBenchmark, active, modeAndDialect) ->
                    snapshotFlow {
                        Triple(isBenchmark to modeAndDialect, active.text, highlightRevision.incrementAndGet())
                    }
                }
                .distinctUntilChanged { old, new ->
                    old.first == new.first && old.second == new.second
                }
                .mapLatest { (modePair, textSeq, rev) ->
                    val isBenchmark = modePair.first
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
            combine(_activeTabId, _activeTextFieldState) { tabId, state -> tabId to state }
                .flatMapLatest { (tabId, active) ->
                    snapshotFlow {
                        Triple(tabId, active.text, active.selection)
                    }
                }
                .distinctUntilChanged()
                .debounce(500L)
                .collectLatest {
                    if (!isRestored) return@collectLatest
                    val workspaceState = buildWorkspaceTabsState()
                    draftRepository.saveWorkspaceTabs(workspaceState)
                }
        }
    }

    private fun observeSelectionForCursor() {
        scope.launch {
            combine(_activeTextFieldState, _benchmarkTextFieldState) { activeTab, bench ->
                bench ?: activeTab
            }
                .flatMapLatest { active ->
                    snapshotFlow {
                        active.text to active.selection.end
                    }
                }
                .distinctUntilChanged()
                .mapLatest { (text, offset) ->
                    withContext(defaultDispatcher) {
                        EditorBufferOps.offsetToPosition(text, offset)
                    }
                }
                .collect { pos ->
                    _cursorPosition.value = pos
                }
        }
    }

    private fun observeSearchMatches() {
        scope.launch {
            val activeTextFlow = combine(_activeTextFieldState, _benchmarkTextFieldState) { activeTab, bench ->
                bench ?: activeTab
            }.flatMapLatest { active ->
                snapshotFlow { active.text }
            }.distinctUntilChanged()

            combine(
                activeTextFlow,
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

    private fun observeLanguageIntelligence() {
        scope.launch {
            val activeTextFlow = combine(_activeTextFieldState, _benchmarkTextFieldState) { activeTab, bench ->
                bench ?: activeTab
            }.flatMapLatest { active ->
                snapshotFlow { active.text }
            }.distinctUntilChanged()

            combine(
                activeTextFlow.debounce(250L),
                _dialectProfile,
                _isSqlLanguageMode,
            ) { textSeq, _, _ -> textSeq }
                .mapLatest { textSeq ->
                    if (!_isSqlLanguageMode.value) {
                        emptyList()
                    } else {
                        withContext(defaultDispatcher) {
                            languageIntelligence.diagnose(textSeq)
                        }
                    }
                }
                .collect { diags ->
                    _diagnostics.value = diags
                }
        }

        scope.launch {
            val cursorStateFlow = combine(_activeTextFieldState, _benchmarkTextFieldState) { activeTab, bench ->
                bench ?: activeTab
            }.flatMapLatest { active ->
                snapshotFlow {
                    Triple(active.text, active.selection.start, active.selection.end)
                }
            }

            combine(
                cursorStateFlow.debounce(60L),
                _schemaCompletionSource,
                _completionsDismissedAtOffset,
                _dialectProfile,
            ) { (text, selStart, selEnd), schema, dismissedOffset, _ ->
                Triple(Triple(text, selStart, selEnd), schema, dismissedOffset)
            }
                .mapLatest { (cursorTriple, schema, dismissedOffset) ->
                    val (text, selStart, selEnd) = cursorTriple
                    if (!_isSqlLanguageMode.value || selStart != selEnd) {
                        Pair<BracketMatch?, List<CompletionItem>>(null, emptyList())
                    } else {
                        withContext(defaultDispatcher) {
                            val bracket = languageIntelligence.matchBracket(text, selEnd)
                            val completions = if (dismissedOffset == selEnd) {
                                emptyList()
                            } else {
                                val ctx = languageIntelligence.extractCompletionContext(text, selEnd)
                                languageIntelligence.complete(ctx, schema)
                            }
                            Pair(bracket, completions)
                        }
                    }
                }
                .collect { (bracket, completions) ->
                _bracketMatch.value = bracket
                _completionItems.value = completions
            }
        }
    }

    fun setDialectEngine(
        engineId: String,
        noBackslashEscapes: Boolean = false,
        queryLanguage: String = "sql",
    ) {
        val isSql = isSqlQueryLanguage(queryLanguage)
        val wasSql = _isSqlLanguageMode.value
        if (isSql) {
            val baseProfile = SqlDialectProfile.forEngine(engineId)
            val profile = if (noBackslashEscapes) baseProfile.copy(allowBackslashEscapes = false) else baseProfile
            val dialectChanged = profile != _dialectProfile.value
            if (!wasSql || dialectChanged) {
                val dialectLexer = SqlLexer.forDialect(profile)
                userHighlighter.setLexer(dialectLexer)
                benchmarkHighlighter.setLexer(dialectLexer)
            }
            if (dialectChanged) {
                languageIntelligence = SqlLanguageIntelligence(profile)
                _dialectProfile.value = profile
            }
            if (!wasSql) {
                _isSqlLanguageMode.value = true
            }
        } else if (wasSql) {
            userHighlighter.setLexer(null)
            benchmarkHighlighter.setLexer(null)
            _diagnostics.value = emptyList()
            _bracketMatch.value = null
            _completionItems.value = emptyList()
            _isSqlLanguageMode.value = false
        }
    }

    private fun isSqlQueryLanguage(queryLanguage: String): Boolean =
        queryLanguage.equals("sql", ignoreCase = true) ||
            queryLanguage.startsWith("sql-", ignoreCase = true)

    fun updateSchemaCompletion(
        tables: List<String>,
        views: List<String>,
        columnsByObject: Map<String, List<String>>,
    ) {
        _schemaCompletionSource.value = SchemaCompletionSource(
            tables = tables,
            views = views,
            columnsByObject = columnsByObject,
        )
    }

    fun applyCompletion(item: CompletionItem) {
        if (_isRestoring.value || !_isSqlLanguageMode.value) return
        val state = activeState
        val sel = state.selection
        if (!sel.collapsed) return
        val ctx = languageIntelligence.extractCompletionContext(state.text, sel.end)
        val replaceStart = ctx.prefixStartOffset.coerceIn(0, state.text.length)
        val replaceEnd = sel.end.coerceIn(replaceStart, state.text.length)
        val cursorOffsetInInsert = if (item.insertText.endsWith("()")) {
            item.insertText.length - 1
        } else {
            item.insertText.length
        }
        state.edit {
            replace(replaceStart, replaceEnd, item.insertText)
            selection = TextRange(replaceStart + cursorOffsetInInsert)
        }
        _completionsDismissedAtOffset.value = replaceStart + cursorOffsetInInsert
    }

    fun dismissCompletions() {
        _completionsDismissedAtOffset.value = activeState.selection.end
        _completionItems.value = emptyList()
    }

    fun updateBeautifyOptions(options: SqlBeautifyOptions) {
        beautifyModifiedByUser = true
        _beautifyOptions.value = options
        persistFormattingSettings()
    }

    fun updateUglifyOptions(options: SqlUglifyOptions) {
        uglifyModifiedByUser = true
        _uglifyOptions.value = options
        persistFormattingSettings()
    }

    private fun persistFormattingSettings() {
        val store = formattingPreferencesStore ?: return
        scope.launch {
            try {
                formattingSaveMutex.withLock {
                    val snapshot = SqlFormattingSettings(
                        beautify = _beautifyOptions.value,
                        uglify = _uglifyOptions.value,
                    )
                    store.save(snapshot)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Keep updated formatting options in memory if disk persistence fails.
            }
        }
    }

    fun formatDocument() {
        beautifySelectionOrDocument()
    }

    fun beautifySelectionOrDocument(options: SqlBeautifyOptions = _beautifyOptions.value) {
        if (_isRestoring.value || !_isSqlLanguageMode.value) return
        applyTextTransform { target ->
            languageIntelligence.beautify(target, options)
        }
    }

    fun uglifySelectionOrDocument(options: SqlUglifyOptions = _uglifyOptions.value) {
        if (_isRestoring.value || !_isSqlLanguageMode.value) return
        applyTextTransform { target ->
            languageIntelligence.uglify(target, options)
        }
    }

    fun minifySelectionOrDocument(options: SqlUglifyOptions = _uglifyOptions.value) {
        if (_isRestoring.value || !_isSqlLanguageMode.value) return
        applyTextTransform { target ->
            languageIntelligence.minify(target, options)
        }
    }

    private inline fun applyTextTransform(transform: (CharSequence) -> String) {
        val state = activeState
        val sel = state.selection
        val hasSelection = !sel.collapsed && sel.min < sel.max
        val start = if (hasSelection) sel.min.coerceIn(0, state.text.length) else 0
        val end = if (hasSelection) sel.max.coerceIn(start, state.text.length) else state.text.length
        val slice = state.text.subSequence(start, end)
        val transformed = transform(slice)
        if (transformed == slice.toString()) return
        state.edit {
            replace(start, end, transformed)
            selection = if (hasSelection) {
                TextRange(start, start + transformed.length)
            } else {
                TextRange(transformed.length)
            }
        }
    }

    fun loadSqlInActiveTab(sql: String) {
        if (_isRestoring.value) return
        activeState.edit {
            replace(0, length, sql)
            selection = TextRange(sql.length)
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

    fun createTab(title: String? = null, initialText: String = ""): String {
        val num = nextTabCounter.incrementAndGet()
        val id = "tab_$num"
        val resolvedTitle = title?.trim()?.takeIf { it.isNotEmpty() } ?: nextAvailableQueryTitle()
        val state = TextFieldState(
            initialText = initialText,
            initialSelection = TextRange(initialText.length),
        )
        tabStates[id] = state
        savedSnapshots[id] = initialText
        _tabs.value = _tabs.value + EditorTab(id = id, title = resolvedTitle, isDirty = false)
        _activeTabId.value = id
        _activeTextFieldState.value = state
        flushDraft()
        return id
    }

    private fun nextAvailableQueryTitle(): String {
        val existingTitles = _tabs.value.mapTo(HashSet()) { it.title }
        var index = 1
        while ("Query$index" in existingTitles) {
            index++
        }
        return "Query$index"
    }

    fun selectTab(tabId: String) {
        val state = tabStates[tabId] ?: return
        _activeTabId.value = tabId
        _activeTextFieldState.value = state
        flushDraft()
    }

    fun renameTab(tabId: String, newTitle: String) {
        val clean = newTitle.trim()
        if (clean.isEmpty()) return
        _tabs.value = _tabs.value.map { tab ->
            if (tab.id == tabId) tab.copy(title = clean) else tab
        }
        flushDraft()
    }

    fun saveTab(tabId: String = _activeTabId.value) {
        val state = tabStates[tabId] ?: return
        savedSnapshots[tabId] = state.text.toString()
        _tabs.value = _tabs.value.map { tab ->
            if (tab.id == tabId) tab.copy(isDirty = false) else tab
        }
        flushDraft()
    }

    fun requestCloseTab(tabId: String) {
        val tab = _tabs.value.firstOrNull { it.id == tabId } ?: return
        if (tab.isDirty || computeTabDirty(tabId)) {
            _pendingCloseTabId.value = tabId
        } else {
            closeTabImmediately(tabId)
        }
    }

    fun confirmCloseTab() {
        val tabId = _pendingCloseTabId.value ?: return
        _pendingCloseTabId.value = null
        closeTabImmediately(tabId)
    }

    fun saveAndClosePendingTab() {
        val tabId = _pendingCloseTabId.value ?: return
        _pendingCloseTabId.value = null
        saveTab(tabId)
        closeTabImmediately(tabId)
    }

    fun dismissCloseTabPrompt() {
        _pendingCloseTabId.value = null
    }

    private fun closeTabImmediately(tabId: String) {
        val currentTabs = _tabs.value
        if (currentTabs.size <= 1) {
            val freshId = "tab_${nextTabCounter.incrementAndGet()}"
            val freshState = TextFieldState(initialText = "")
            tabStates.clear()
            savedSnapshots.clear()
            tabStates[freshId] = freshState
            savedSnapshots[freshId] = ""
            _tabs.value = listOf(EditorTab(id = freshId, title = "Query1", isDirty = false))
            _activeTabId.value = freshId
            _activeTextFieldState.value = freshState
            flushDraft()
            return
        }

        val removeIdx = currentTabs.indexOfFirst { it.id == tabId }
        if (removeIdx < 0) return
        val remaining = currentTabs.filterNot { it.id == tabId }
        tabStates.remove(tabId)
        savedSnapshots.remove(tabId)
        _tabs.value = remaining

        if (_activeTabId.value == tabId) {
            val nextIdx = (removeIdx - 1).coerceIn(0, remaining.lastIndex)
            val nextTab = remaining[nextIdx]
            _activeTabId.value = nextTab.id
            _activeTextFieldState.value = tabStates[nextTab.id] ?: tabStates.values.first()
        }
        flushDraft()
    }

    fun insertTextAtCursor(snippet: String) {
        if (_isRestoring.value) return
        activeState.edit {
            val start = selection.min.coerceIn(0, length)
            val end = selection.max.coerceIn(0, length)
            replace(start, end, snippet)
            selection = TextRange(start + snippet.length)
        }
    }

    private fun computeTabDirty(tabId: String): Boolean {
        val state = tabStates[tabId] ?: return false
        val baseline = savedSnapshots[tabId] ?: return true
        val textSeq = state.text
        return baseline.length != textSeq.length || baseline != textSeq.toString()
    }

    private fun buildWorkspaceTabsState(): WorkspaceTabsState {
        val persisted = _tabs.value.map { tab ->
            val state = tabStates[tab.id]
            val text = state?.text?.toString().orEmpty()
            val sel = state?.selection ?: TextRange(0)
            PersistedTab(
                id = tab.id,
                title = tab.title,
                text = text,
                selectionStart = sel.start.coerceIn(0, text.length),
                selectionEnd = sel.end.coerceIn(0, text.length),
                isDirty = computeTabDirty(tab.id),
            )
        }
        return WorkspaceTabsState(
            tabs = persisted,
            activeTabId = _activeTabId.value,
        )
    }

    fun flushDraft() {
        if (!isRestored) return
        val workspaceState = buildWorkspaceTabsState()
        scope.launch(NonCancellable) {
            draftRepository.saveWorkspaceTabs(workspaceState)
        }
    }

    fun flushDraftBlocking() {
        if (!isRestored) return
        val workspaceState = buildWorkspaceTabsState()
        runBlocking(ioDispatcher) {
            draftRepository.saveWorkspaceTabs(workspaceState)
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
