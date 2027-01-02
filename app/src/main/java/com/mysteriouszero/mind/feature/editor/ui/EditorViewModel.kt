package com.mysteriouszero.mind.feature.editor.ui

import android.app.Application
import androidx.compose.foundation.text.input.TextFieldState
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mysteriouszero.mind.editor.core.BracketMatch
import com.mysteriouszero.mind.editor.language.api.CompletionItem
import com.mysteriouszero.mind.editor.language.api.EditorDiagnostic
import com.mysteriouszero.mind.editor.core.EditorPreferences
import com.mysteriouszero.mind.editor.language.api.HighlightSnapshot
import com.mysteriouszero.mind.editor.core.SearchMatch
import com.mysteriouszero.mind.feature.editor.language.SqlBeautifyOptions
import com.mysteriouszero.mind.feature.editor.language.SqlUglifyOptions
import com.mysteriouszero.mind.editor.core.TextPosition
import com.mysteriouszero.mind.feature.editor.data.DocumentDraftRepository
import com.mysteriouszero.mind.feature.editor.data.SqlFormattingPreferencesStore
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow

class EditorViewModel(application: Application) : AndroidViewModel(application) {

    private val session = EditorSession(
        draftRepository = DocumentDraftRepository(File(application.filesDir, "drafts")),
        defaultDispatcher = Dispatchers.Default,
        ioDispatcher = Dispatchers.IO,
        scope = viewModelScope,
        formattingPreferencesStore = SqlFormattingPreferencesStore(
            File(application.filesDir, "sql_formatting_prefs.json"),
        ),
    )

    val textFieldState: TextFieldState get() = session.textFieldState
    val activeTextFieldState: StateFlow<TextFieldState> get() = session.activeTextFieldState
    val tabs: StateFlow<List<EditorTab>> get() = session.tabs
    val activeTabId: StateFlow<String> get() = session.activeTabId
    val pendingCloseTabId: StateFlow<String?> get() = session.pendingCloseTabId
    val isRestoring: StateFlow<Boolean> get() = session.isRestoring
    val benchmarkTextFieldState: StateFlow<TextFieldState?> get() = session.benchmarkTextFieldState
    val highlightSnapshot: StateFlow<HighlightSnapshot> get() = session.highlightSnapshot
    val cursorPosition: StateFlow<TextPosition> get() = session.cursorPosition
    val preferences: StateFlow<EditorPreferences> get() = session.preferences
    val isFindVisible: StateFlow<Boolean> get() = session.isFindVisible
    val isReplaceVisible: StateFlow<Boolean> get() = session.isReplaceVisible
    val findQuery: StateFlow<String> get() = session.findQuery
    val replaceQuery: StateFlow<String> get() = session.replaceQuery
    val matchCase: StateFlow<Boolean> get() = session.matchCase
    val searchMatches: StateFlow<List<SearchMatch>> get() = session.searchMatches
    val activeMatchIndex: StateFlow<Int> get() = session.activeMatchIndex
    val completionItems: StateFlow<List<CompletionItem>> get() = session.completionItems
    val diagnostics: StateFlow<List<EditorDiagnostic>> get() = session.diagnostics
    val bracketMatch: StateFlow<BracketMatch?> get() = session.bracketMatch
    val beautifyOptions: StateFlow<SqlBeautifyOptions> get() = session.beautifyOptions
    val uglifyOptions: StateFlow<SqlUglifyOptions> get() = session.uglifyOptions

    fun updatePreferences(newPreferences: EditorPreferences) = session.updatePreferences(newPreferences)
    fun openFind(showReplace: Boolean = false) = session.openFind(showReplace)
    fun closeFind() = session.closeFind()
    fun toggleReplaceVisible() = session.toggleReplaceVisible()
    fun updateFindQuery(query: String) = session.updateFindQuery(query)
    fun updateReplaceQuery(query: String) = session.updateReplaceQuery(query)
    fun toggleMatchCase() = session.toggleMatchCase()
    fun findNext() = session.findNext()
    fun findPrevious() = session.findPrevious()
    fun replaceCurrent() = session.replaceCurrent()
    fun replaceAll() = session.replaceAll()
    fun indentSelection() = session.indentSelection()
    fun outdentSelection() = session.outdentSelection()
    fun toggleLineComment() = session.toggleLineComment()
    fun duplicateCurrentLine() = session.duplicateCurrentLine()
    fun selectCurrentLine() = session.selectCurrentLine()
    fun flushDraft() = session.flushDraft()
    fun toggleBenchmark5kLines() = session.toggleBenchmark5kLines()
    fun createTab(title: String? = null, initialText: String = "") = session.createTab(title, initialText)
    fun selectTab(tabId: String) = session.selectTab(tabId)
    fun renameTab(tabId: String, newTitle: String) = session.renameTab(tabId, newTitle)
    fun saveTab(tabId: String = activeTabId.value) = session.saveTab(tabId)
    fun requestCloseTab(tabId: String) = session.requestCloseTab(tabId)
    fun confirmCloseTab() = session.confirmCloseTab()
    fun saveAndClosePendingTab() = session.saveAndClosePendingTab()
    fun dismissCloseTabPrompt() = session.dismissCloseTabPrompt()
    fun insertTextAtCursor(snippet: String) = session.insertTextAtCursor(snippet)
    fun setDialectEngine(
        engineId: String,
        noBackslashEscapes: Boolean = false,
        queryLanguage: String = "sql",
    ) = session.setDialectEngine(engineId, noBackslashEscapes, queryLanguage)
    fun updateSchemaCompletion(
        tables: List<String>,
        views: List<String>,
        columnsByObject: Map<String, List<String>>,
    ) = session.updateSchemaCompletion(tables, views, columnsByObject)
    fun applyCompletion(item: CompletionItem) = session.applyCompletion(item)
    fun dismissCompletions() = session.dismissCompletions()
    fun formatDocument() = session.formatDocument()
    fun beautifySelectionOrDocument(options: SqlBeautifyOptions = beautifyOptions.value) =
        session.beautifySelectionOrDocument(options)
    fun uglifySelectionOrDocument(options: SqlUglifyOptions = uglifyOptions.value) =
        session.uglifySelectionOrDocument(options)
    fun minifySelectionOrDocument(options: SqlUglifyOptions = uglifyOptions.value) =
        session.minifySelectionOrDocument(options)
    fun updateBeautifyOptions(options: SqlBeautifyOptions) = session.updateBeautifyOptions(options)
    fun updateUglifyOptions(options: SqlUglifyOptions) = session.updateUglifyOptions(options)
    fun loadSqlInActiveTab(sql: String) = session.loadSqlInActiveTab(sql)

    override fun onCleared() {
        session.flushDraftBlocking()
        super.onCleared()
    }
}
