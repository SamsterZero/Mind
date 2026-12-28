package com.mysteriouszero.mind.feature.editor.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mysteriouszero.mind.editor.core.EditorCommand
import com.mysteriouszero.mind.editor.core.HighlightSnapshot
import com.mysteriouszero.mind.editor.core.TextPosition
import com.mysteriouszero.mind.feature.database.ui.DatabaseSelectorDialog
import com.mysteriouszero.mind.feature.database.ui.DatabaseViewModel
import com.mysteriouszero.mind.feature.database.ui.ParameterInputDialog
import com.mysteriouszero.mind.feature.database.ui.QueryResultsPanel
import kotlinx.coroutines.flow.StateFlow

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SqlWorkspace(
    onRunQuery: (() -> Unit)? = null,
    editorViewModel: EditorViewModel = viewModel(),
    databaseViewModel: DatabaseViewModel = viewModel(),
    isImeVisible: Boolean = WindowInsets.isImeVisible,
) {
    val isRestoring by editorViewModel.isRestoring.collectAsState()
    val benchmarkState by editorViewModel.benchmarkTextFieldState.collectAsState()
    val editorState = benchmarkState ?: editorViewModel.textFieldState
    val highlightSnapshotState = editorViewModel.highlightSnapshot.collectAsState()
    val preferences by editorViewModel.preferences.collectAsState()
    val isFindVisible by editorViewModel.isFindVisible.collectAsState()
    val isReplaceVisible by editorViewModel.isReplaceVisible.collectAsState()
    val findQuery by editorViewModel.findQuery.collectAsState()
    val replaceQuery by editorViewModel.replaceQuery.collectAsState()
    val matchCase by editorViewModel.matchCase.collectAsState()
    val searchMatchesState = editorViewModel.searchMatches.collectAsState()
    val activeMatchIndexState = editorViewModel.activeMatchIndex.collectAsState()
    val activeConnection by databaseViewModel.activeConnection.collectAsState()
    val availableDatabases by databaseViewModel.availableDatabases.collectAsState()
    val isExecuting by databaseViewModel.isExecuting.collectAsState()
    val isResultsVisible by databaseViewModel.isResultsVisible.collectAsState()
    val executionSummary by databaseViewModel.executionSummary.collectAsState()
    val pendingParameters by databaseViewModel.pendingParameters.collectAsState()
    var showDbSelector by remember { mutableStateOf(false) }
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner, editorViewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                editorViewModel.flushDraft()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .imePadding(),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text("Mind")
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                tonalElevation = 2.dp,
                            ) {
                                Text(
                                    text = if (benchmarkState != null) "benchmark_5k.sql" else "query.sql",
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                            Surface(
                                onClick = {
                                    databaseViewModel.refreshDatabaseList()
                                    showDbSelector = true
                                },
                                shape = MaterialTheme.shapes.small,
                                tonalElevation = 2.dp,
                            ) {
                                Text(
                                    text = activeConnection?.displayName ?: "No DB",
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                        EditorStatusSubtitle(
                            cursorPositionFlow = editorViewModel.cursorPosition,
                            highlightSnapshotState = highlightSnapshotState,
                        )
                    }
                },
                actions = {
                    IconButton(onClick = {
                        if (isFindVisible) editorViewModel.closeFind() else editorViewModel.openFind()
                    }) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = "Find and replace",
                        )
                    }
                    IconButton(onClick = {
                        if (onRunQuery != null) {
                            onRunQuery()
                        } else {
                            databaseViewModel.runSql(
                                fullText = editorState.text,
                                selectionStart = editorState.selection.start,
                                selectionEnd = editorState.selection.end,
                            )
                        }
                    }) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = "Run query",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                },
            )
        },
        bottomBar = {
            AnimatedVisibility(
                visible = isImeVisible,
                enter = fadeIn() + expandVertically(expandFrom = Alignment.Bottom),
                exit = fadeOut() + shrinkVertically(shrinkTowards = Alignment.Bottom),
            ) {
                Surface(tonalElevation = 2.dp) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        TextButton(
                            onClick = { editorState.undoState.undo() },
                            enabled = !isRestoring && editorState.undoState.canUndo,
                        ) {
                            Text("Undo")
                        }
                        TextButton(
                            onClick = { editorState.undoState.redo() },
                            enabled = !isRestoring && editorState.undoState.canRedo,
                        ) {
                            Text("Redo")
                        }
                        TextButton(
                            onClick = { editorViewModel.indentSelection() },
                            enabled = !isRestoring,
                        ) {
                            Text("Tab")
                        }
                        TextButton(
                            onClick = { editorViewModel.outdentSelection() },
                            enabled = !isRestoring,
                        ) {
                            Text("Shift-Tab")
                        }
                        TextButton(
                            onClick = { editorViewModel.toggleLineComment() },
                            enabled = !isRestoring,
                        ) {
                            Text("Comment")
                        }
                        TextButton(
                            onClick = { editorViewModel.selectCurrentLine() },
                            enabled = !isRestoring,
                        ) {
                            Text("Line")
                        }
                        TextButton(
                            onClick = { editorViewModel.toggleBenchmark5kLines() },
                            enabled = !isRestoring,
                        ) {
                            Text(if (benchmarkState != null) "Exit 5k" else "5k Lines")
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (isFindVisible) {
                FindReplaceBar(
                    findQuery = findQuery,
                    replaceQuery = replaceQuery,
                    matchCase = matchCase,
                    isReplaceVisible = isReplaceVisible,
                    matchCount = searchMatchesState.value.size,
                    activeIndex = activeMatchIndexState.value,
                    onFindQueryChange = editorViewModel::updateFindQuery,
                    onReplaceQueryChange = editorViewModel::updateReplaceQuery,
                    onToggleMatchCase = editorViewModel::toggleMatchCase,
                    onToggleReplace = editorViewModel::toggleReplaceVisible,
                    onFindPrevious = editorViewModel::findPrevious,
                    onFindNext = editorViewModel::findNext,
                    onReplaceCurrent = editorViewModel::replaceCurrent,
                    onReplaceAll = editorViewModel::replaceAll,
                    onClose = editorViewModel::closeFind,
                )
            }

            SqlEditor(
                state = editorState,
                highlightSnapshot = highlightSnapshotState,
                enabled = !isRestoring,
                preferences = preferences,
                searchMatches = searchMatchesState,
                activeMatchIndex = activeMatchIndexState,
                onCommand = { cmd ->
                    when (cmd) {
                        EditorCommand.INDENT -> {
                            editorViewModel.indentSelection()
                            true
                        }
                        EditorCommand.OUTDENT -> {
                            editorViewModel.outdentSelection()
                            true
                        }
                        EditorCommand.TOGGLE_LINE_COMMENT -> {
                            editorViewModel.toggleLineComment()
                            true
                        }
                        EditorCommand.DUPLICATE_LINE -> {
                            editorViewModel.duplicateCurrentLine()
                            true
                        }
                        EditorCommand.SELECT_LINE -> {
                            editorViewModel.selectCurrentLine()
                            true
                        }
                        EditorCommand.FIND -> {
                            editorViewModel.openFind(showReplace = false)
                            true
                        }
                        EditorCommand.REPLACE -> {
                            editorViewModel.openFind(showReplace = true)
                            true
                        }
                        else -> false
                    }
                },
                modifier = Modifier.weight(1f),
            )

            if (isResultsVisible) {
                QueryResultsPanel(
                    isExecuting = isExecuting,
                    summary = executionSummary,
                    onCancel = databaseViewModel::cancelExecution,
                    onDismiss = databaseViewModel::dismissResults,
                )
            }
        }

        if (showDbSelector) {
            DatabaseSelectorDialog(
                activeConnection = activeConnection,
                availableDatabases = availableDatabases,
                onSelectDatabase = databaseViewModel::openDatabase,
                onSelectInMemory = databaseViewModel::openInMemory,
                onDismiss = { showDbSelector = false },
            )
        }

        pendingParameters?.let { pending ->
            ParameterInputDialog(
                parameterNames = pending.parameterNames,
                onRun = databaseViewModel::submitParameters,
                onDismiss = databaseViewModel::dismissParameterPrompt,
            )
        }
    }
}

@Composable
private fun FindReplaceBar(
    findQuery: String,
    replaceQuery: String,
    matchCase: Boolean,
    isReplaceVisible: Boolean,
    matchCount: Int,
    activeIndex: Int,
    onFindQueryChange: (String) -> Unit,
    onReplaceQueryChange: (String) -> Unit,
    onToggleMatchCase: () -> Unit,
    onToggleReplace: () -> Unit,
    onFindPrevious: () -> Unit,
    onFindNext: () -> Unit,
    onReplaceCurrent: () -> Unit,
    onReplaceAll: () -> Unit,
    onClose: () -> Unit,
) {
    Surface(tonalElevation = 3.dp) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                OutlinedTextField(
                    value = findQuery,
                    onValueChange = onFindQueryChange,
                    placeholder = { Text("Find") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = if (matchCount == 0) "0/0" else "${activeIndex + 1}/$matchCount",
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                TextButton(onClick = onToggleMatchCase) {
                    Text(if (matchCase) "Aa*" else "Aa")
                }
                IconButton(onClick = onFindPrevious, enabled = matchCount > 0) {
                    Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Previous match")
                }
                IconButton(onClick = onFindNext, enabled = matchCount > 0) {
                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Next match")
                }
                TextButton(onClick = onToggleReplace) {
                    Text(if (isReplaceVisible) "Hide" else "Replace")
                }
                IconButton(onClick = onClose) {
                    Icon(Icons.Default.Close, contentDescription = "Close find")
                }
            }

            if (isReplaceVisible) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    OutlinedTextField(
                        value = replaceQuery,
                        onValueChange = onReplaceQueryChange,
                        placeholder = { Text("Replace with") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onReplaceCurrent, enabled = matchCount > 0) {
                        Text("Replace")
                    }
                    TextButton(onClick = onReplaceAll, enabled = matchCount > 0) {
                        Text("All")
                    }
                }
            }
        }
    }
}

@Composable
private fun EditorStatusSubtitle(
    cursorPositionFlow: StateFlow<TextPosition>,
    highlightSnapshotState: State<HighlightSnapshot>,
) {
    val cursorPos by cursorPositionFlow.collectAsState()
    val stats = highlightSnapshotState.value.stats
    Text(
        text = "Ln ${cursorPos.line + 1}, Col ${cursorPos.column + 1} • " +
            "${stats.linesRelexed}/${stats.totalLines} lines lexed",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
