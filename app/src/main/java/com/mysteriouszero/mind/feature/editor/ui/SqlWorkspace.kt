package com.mysteriouszero.mind.feature.editor.ui

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SecondaryScrollableTabRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mysteriouszero.mind.editor.core.CompletionItem
import com.mysteriouszero.mind.editor.core.CompletionKind
import com.mysteriouszero.mind.editor.core.EditorCommand
import com.mysteriouszero.mind.editor.core.HighlightSnapshot
import com.mysteriouszero.mind.editor.core.SqlBeautifyOptions
import com.mysteriouszero.mind.editor.core.SqlKeywordCasing
import com.mysteriouszero.mind.editor.core.SqlUglifyOptions
import com.mysteriouszero.mind.editor.core.TextPosition
import com.mysteriouszero.mind.feature.database.domain.CsvImportOptions
import com.mysteriouszero.mind.feature.database.domain.DataExchange
import com.mysteriouszero.mind.feature.database.domain.DataExchangeFormat
import com.mysteriouszero.mind.feature.database.domain.DatabaseObject
import com.mysteriouszero.mind.feature.database.domain.DatabaseObjectKind
import com.mysteriouszero.mind.feature.database.domain.ImportAtomicityPolicy
import com.mysteriouszero.mind.feature.database.domain.cleanDatabaseDisplayName
import com.mysteriouszero.mind.feature.database.ui.DatabaseExplorerSheet
import com.mysteriouszero.mind.feature.database.ui.DatabaseSelectorDialog
import com.mysteriouszero.mind.feature.database.ui.DatabaseToolsSheet
import com.mysteriouszero.mind.feature.database.ui.DatabaseViewModel
import com.mysteriouszero.mind.feature.database.ui.ErdDiagramView
import com.mysteriouszero.mind.feature.database.ui.ParameterInputDialog
import com.mysteriouszero.mind.feature.database.ui.QueryLibrarySheet
import com.mysteriouszero.mind.feature.database.ui.QueryResultsPanel
import com.mysteriouszero.mind.feature.database.ui.WelcomeScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SqlWorkspace(
    onRunQuery: (() -> Unit)? = null,
    onOpenSettings: () -> Unit = {},
    editorViewModel: EditorViewModel = viewModel(),
    databaseViewModel: DatabaseViewModel = viewModel(),
    isImeVisible: Boolean = WindowInsets.isImeVisible,
    showWelcomeInitially: Boolean = true,
) {
    val isRestoring by editorViewModel.isRestoring.collectAsState()
    val benchmarkState by editorViewModel.benchmarkTextFieldState.collectAsState()
    val activeTabState by editorViewModel.activeTextFieldState.collectAsState()
    val editorState = benchmarkState ?: activeTabState
    val tabs by editorViewModel.tabs.collectAsState()
    val activeTabId by editorViewModel.activeTabId.collectAsState()
    val pendingCloseTabId by editorViewModel.pendingCloseTabId.collectAsState()
    val highlightSnapshotState = editorViewModel.highlightSnapshot.collectAsState()
    val preferences by editorViewModel.preferences.collectAsState()
    val isFindVisible by editorViewModel.isFindVisible.collectAsState()
    val isReplaceVisible by editorViewModel.isReplaceVisible.collectAsState()
    val findQuery by editorViewModel.findQuery.collectAsState()
    val replaceQuery by editorViewModel.replaceQuery.collectAsState()
    val matchCase by editorViewModel.matchCase.collectAsState()
    val searchMatchesState = editorViewModel.searchMatches.collectAsState()
    val activeMatchIndexState = editorViewModel.activeMatchIndex.collectAsState()
    val completionItems by editorViewModel.completionItems.collectAsState()
    val diagnosticsState = editorViewModel.diagnostics.collectAsState()
    val bracketMatchState = editorViewModel.bracketMatch.collectAsState()
    val beautifyOptions by editorViewModel.beautifyOptions.collectAsState()
    val uglifyOptions by editorViewModel.uglifyOptions.collectAsState()
    val activeConnection by databaseViewModel.activeConnection.collectAsState()
    val activeEngine by databaseViewModel.engineFlow.collectAsState()
    val activeCapabilities by databaseViewModel.capabilitiesFlow.collectAsState()
    val recentConnections by databaseViewModel.recentConnections.collectAsState()
    val connectionError by databaseViewModel.connectionError.collectAsState()
    val isConnectingRemote by databaseViewModel.isConnectingRemote.collectAsState()
    val isTestingRemoteConnection by databaseViewModel.isTestingRemoteConnection.collectAsState()
    val remoteTestResult by databaseViewModel.remoteTestResult.collectAsState()
    val pendingRemoteReconnect by databaseViewModel.pendingRemoteReconnect.collectAsState()
    val isExecuting by databaseViewModel.isExecuting.collectAsState()
    val isResultsVisible by databaseViewModel.isResultsVisible.collectAsState()
    val executionSummary by databaseViewModel.executionSummary.collectAsState()
    val pendingParameters by databaseViewModel.pendingParameters.collectAsState()
    val schemaObjects by databaseViewModel.schemaObjects.collectAsState()
    val schemaColumnsByObject by databaseViewModel.schemaColumnsByObject.collectAsState()
    val isLoadingSchema by databaseViewModel.isLoadingSchema.collectAsState()
    val schemaError by databaseViewModel.schemaError.collectAsState()
    val selectedObjectDetails by databaseViewModel.selectedObjectDetails.collectAsState()
    val browsingPage by databaseViewModel.browsingPage.collectAsState()
    val isLoadingData by databaseViewModel.isLoadingData.collectAsState()
    val dataOperationError by databaseViewModel.dataOperationError.collectAsState()
    val queryHistory by databaseViewModel.queryHistory.collectAsState()
    val savedQueries by databaseViewModel.savedQueries.collectAsState()
    val isImportingData by databaseViewModel.isImportingData.collectAsState()
    val lastImportResult by databaseViewModel.lastImportResult.collectAsState()
    val indexes by databaseViewModel.indexes.collectAsState()
    val schemaDiagram by databaseViewModel.schemaDiagram.collectAsState()
    val isLoadingDiagram by databaseViewModel.isLoadingDiagram.collectAsState()
    val erdSavedPositions by databaseViewModel.erdSavedPositions.collectAsState()
    val databaseProperties by databaseViewModel.databaseProperties.collectAsState()
    val integrityCheckResult by databaseViewModel.integrityCheckResult.collectAsState()
    val foreignKeyViolations by databaseViewModel.foreignKeyViolations.collectAsState()
    val attachedDatabases by databaseViewModel.attachedDatabases.collectAsState()
    val isRunningMaintenance by databaseViewModel.isRunningMaintenance.collectAsState()
    val maintenanceMessage by databaseViewModel.maintenanceMessage.collectAsState()
    var showDbSelector by remember { mutableStateOf(false) }
    var showExplorer by remember { mutableStateOf(false) }
    var isErdTabOpen by remember { mutableStateOf(false) }
    var isErdTabSelected by remember { mutableStateOf(false) }
    var showTools by remember { mutableStateOf(false) }
    var showQueryLibrary by remember { mutableStateOf(false) }
    var showFormatOptions by remember { mutableStateOf(false) }
    var showWelcome by remember { mutableStateOf(showWelcomeInitially) }
    var showRemoteDialog by remember { mutableStateOf(false) }
    var pendingNewDbFileName by remember { mutableStateOf("database.db") }
    var pendingAttachAlias by remember { mutableStateOf<String?>(null) }
    var renamingTab by remember { mutableStateOf<EditorTab?>(null) }
    var pendingExportPayload by remember { mutableStateOf<String?>(null) }
    var pendingImportRequest by remember { mutableStateOf<PendingImportRequest?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(schemaObjects, schemaColumnsByObject) {
        val tables = schemaObjects.filter { it.kind == DatabaseObjectKind.TABLE }.map { it.name }
        val views = schemaObjects.filter { it.kind == DatabaseObjectKind.VIEW }.map { it.name }
        editorViewModel.updateSchemaCompletion(
            tables = tables,
            views = views,
            columnsByObject = schemaColumnsByObject,
        )
    }

    val createDbLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/x-sqlite3"),
    ) { uri: Uri? ->
        val fallbackName = pendingNewDbFileName
        if (uri != null) {
            val resolvedName = resolveDisplayName(context, uri) ?: fallbackName
            databaseViewModel.createDatabaseFile(uri, resolvedName)
            showWelcome = false
        }
    }

    val openDbLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            val resolvedName = resolveDisplayName(context, uri) ?: "database.db"
            databaseViewModel.openDatabaseFile(uri, resolvedName)
            showWelcome = false
        }
    }

    val backupDbLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/x-sqlite3"),
    ) { uri: Uri? ->
        if (uri != null) {
            coroutineScope.launch {
                val bytesRes = databaseViewModel.backupActiveDatabaseBytes()
                val writeRes = bytesRes.mapCatching { bytes ->
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { stream ->
                            stream.write(bytes)
                        } ?: error("Unable to open backup output stream")
                    }
                }
                snackbarHostState.showSnackbar(
                    if (writeRes.isSuccess) "Database backup saved"
                    else "Backup failed: ${writeRes.exceptionOrNull()?.message}",
                )
            }
        }
    }

    val restoreDbLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            databaseViewModel.restoreDatabaseFromUri(uri)
        }
    }

    val attachDbLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        val alias = pendingAttachAlias
        pendingAttachAlias = null
        if (uri != null && alias != null) {
            databaseViewModel.attachDatabaseFromUri(uri, alias)
        }
    }

    val createCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri: Uri? ->
        val payload = pendingExportPayload
        pendingExportPayload = null
        if (uri != null && payload != null) {
            coroutineScope.launch {
                val writeRes = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { stream ->
                            stream.write(payload.toByteArray(Charsets.UTF_8))
                        } ?: error("Unable to open output stream")
                    }
                }
                snackbarHostState.showSnackbar(
                    if (writeRes.isSuccess) "Exported CSV file"
                    else "Export failed: ${writeRes.exceptionOrNull()?.message}",
                )
            }
        }
    }

    val createJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri: Uri? ->
        val payload = pendingExportPayload
        pendingExportPayload = null
        if (uri != null && payload != null) {
            coroutineScope.launch {
                val writeRes = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { stream ->
                            stream.write(payload.toByteArray(Charsets.UTF_8))
                        } ?: error("Unable to open output stream")
                    }
                }
                snackbarHostState.showSnackbar(
                    if (writeRes.isSuccess) "Exported JSON file"
                    else "Export failed: ${writeRes.exceptionOrNull()?.message}",
                )
            }
        }
    }

    val openImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        val req = pendingImportRequest
        pendingImportRequest = null
        if (uri != null && req != null) {
            coroutineScope.launch {
                val readRes = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use {
                            it.readText()
                        } ?: error("Unable to open selected file")
                    }
                }
                readRes.onSuccess { text ->
                    databaseViewModel.importObjectData(
                        obj = req.obj,
                        format = req.format,
                        content = text,
                        atomicity = req.atomicity,
                        csvOptions = req.csvOptions,
                    )
                }.onFailure { err ->
                    snackbarHostState.showSnackbar("Import failed: ${err.message}")
                }
            }
        }
    }

    DisposableEffect(lifecycleOwner, editorViewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                editorViewModel.flushDraft()
                databaseViewModel.syncActiveDatabaseToFile()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(activeEngine.id) {
        editorViewModel.setDialectEngine(activeEngine.id)
    }

    BackHandler(enabled = isErdTabOpen && isErdTabSelected) {
        isErdTabSelected = false
    }

    BackHandler(enabled = isFindVisible && !(isErdTabOpen && isErdTabSelected)) {
        editorViewModel.closeFind()
    }

    BackHandler(enabled = isResultsVisible && !isFindVisible && !(isErdTabOpen && isErdTabSelected)) {
        databaseViewModel.dismissResults()
    }

    LaunchedEffect(activeConnection) {
        if (activeConnection != null) {
            showWelcome = false
        }
    }

    LaunchedEffect(connectionError, showWelcome, activeConnection) {
        val error = connectionError
        if (error != null && (!showWelcome || activeConnection != null)) {
            snackbarHostState.showSnackbar(error)
            databaseViewModel.clearConnectionError()
        }
    }

    if (showRemoteDialog || pendingRemoteReconnect != null) {
        com.mysteriouszero.mind.feature.database.ui.RemoteConnectionDialog(
            engines = databaseViewModel.remoteEngines,
            initialRecent = pendingRemoteReconnect,
            isConnecting = isConnectingRemote,
            isTesting = isTestingRemoteConnection,
            testResult = remoteTestResult,
            connectionError = connectionError,
            onCreateSqliteDatabase = { suggestedName ->
                pendingNewDbFileName = suggestedName
                createDbLauncher.launch(suggestedName)
            },
            onTestConnection = { config ->
                databaseViewModel.testRemoteConnection(config)
            },
            onConnect = { config ->
                databaseViewModel.connectRemote(config) {
                    showRemoteDialog = false
                    showWelcome = false
                }
            },
            onDismiss = {
                showRemoteDialog = false
                databaseViewModel.clearPendingRemoteReconnect()
                databaseViewModel.clearRemoteTestResult()
                databaseViewModel.clearConnectionError()
            },
        )
    }

    if (showWelcome && activeConnection == null) {
        WelcomeScreen(
            recentConnections = recentConnections,
            connectionError = connectionError,
            onCreateNewDatabase = { suggestedName ->
                pendingNewDbFileName = suggestedName
                createDbLauncher.launch(suggestedName)
            },
            onOpenDatabaseFile = { openDbLauncher.launch(arrayOf("*/*")) },
            onConnectRemote = {
                databaseViewModel.clearConnectionError()
                showRemoteDialog = true
            },
            onOpenInMemory = {
                databaseViewModel.openInMemory()
                showWelcome = false
            },
            onOpenRecent = { recent ->
                databaseViewModel.openRecentConnection(recent)
                if (!recent.isRemote) {
                    showWelcome = false
                }
            },
            onRemoveRecent = databaseViewModel::removeRecentConnection,
            onContinueWithoutDb = { showWelcome = false },
            onOpenSettings = onOpenSettings,
            onDismissError = databaseViewModel::clearConnectionError,
        )
        return
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .imePadding(),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (benchmarkState != null) {
                                Surface(
                                    shape = MaterialTheme.shapes.small,
                                    tonalElevation = 2.dp,
                                ) {
                                    Text(
                                        text = "benchmark_5k.sql",
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                            Surface(
                                onClick = {
                                    showDbSelector = true
                                },
                                shape = androidx.compose.foundation.shape.CircleShape,
                                tonalElevation = 2.dp,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(
                                        start = if (activeConnection != null) 4.dp else 12.dp,
                                        end = 12.dp,
                                        top = 4.dp,
                                        bottom = 4.dp,
                                    ),
                                ) {
                                    if (activeConnection != null) {
                                        com.mysteriouszero.mind.feature.database.ui.DatabaseEngineIcon(
                                            engineId = activeEngine.id,
                                            size = 24.dp,
                                        )
                                    }
                                    Text(
                                        text = activeConnection?.displayName?.let(::cleanDatabaseDisplayName) ?: "No DB",
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                }
                            }
                        }
                        EditorStatusSubtitle(
                            cursorPositionFlow = editorViewModel.cursorPosition,
                        )
                    }
                },
                actions = {
                    val activeTab = tabs.firstOrNull { it.id == activeTabId }
                    if (activeTab?.isDirty == true && benchmarkState == null) {
                        IconButton(onClick = { editorViewModel.saveTab(activeTab.id) }) {
                            Icon(
                                imageVector = Icons.Rounded.Save,
                                contentDescription = "Save tab",
                            )
                        }
                    }
                    if (databaseViewModel.capabilities.supportsSchemaInspection) {
                        IconButton(onClick = {
                            databaseViewModel.refreshSchema()
                            showExplorer = true
                        }) {
                            Icon(
                                imageVector = Icons.Rounded.Storage,
                                contentDescription = "Object explorer",
                            )
                        }
                    }
                    IconButton(onClick = { showQueryLibrary = true }) {
                        Icon(
                            imageVector = Icons.Rounded.History,
                            contentDescription = "Query history and saved queries",
                        )
                    }
                    IconButton(onClick = {
                        if (isFindVisible) editorViewModel.closeFind() else editorViewModel.openFind()
                    }) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = "Find and replace",
                        )
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = "Settings",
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
                            imageVector = Icons.Rounded.PlayArrow,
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
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (completionItems.isNotEmpty() && !isRestoring) {
                        AutocompleteSuggestionStrip(
                            items = completionItems,
                            onSelect = editorViewModel::applyCompletion,
                            onDismiss = editorViewModel::dismissCompletions,
                        )
                    }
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
                                onClick = { editorViewModel.beautifySelectionOrDocument() },
                                enabled = !isRestoring,
                            ) {
                                Text("Beautify")
                            }
                            TextButton(
                                onClick = { editorViewModel.uglifySelectionOrDocument() },
                                enabled = !isRestoring,
                            ) {
                                Text("Uglify")
                            }
                            TextButton(
                                onClick = { showFormatOptions = true },
                                enabled = !isRestoring,
                            ) {
                                Text("Format...")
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
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (benchmarkState == null) {
                EditorTabBar(
                    tabs = tabs,
                    activeTabId = activeTabId,
                    isErdTabOpen = isErdTabOpen,
                    isErdTabSelected = isErdTabSelected,
                    onSelectTab = { tabId ->
                        isErdTabSelected = false
                        editorViewModel.selectTab(tabId)
                    },
                    onSelectErdTab = { isErdTabSelected = true },
                    onCloseErdTab = {
                        isErdTabOpen = false
                        isErdTabSelected = false
                    },
                    onCreateTab = {
                        isErdTabSelected = false
                        editorViewModel.createTab()
                    },
                    onRenameTab = { renamingTab = it },
                    onSaveTab = { editorViewModel.saveTab(it.id) },
                    onCloseTab = { editorViewModel.requestCloseTab(it.id) },
                )
            }

            if (isErdTabOpen && isErdTabSelected && benchmarkState == null) {
                ErdDiagramView(
                    connectionName = activeConnection?.displayName?.let(::cleanDatabaseDisplayName) ?: "No DB",
                    diagram = schemaDiagram,
                    isLoading = isLoadingDiagram,
                    savedPositions = erdSavedPositions,
                    onSavePositions = databaseViewModel::saveErdPositions,
                    onResetLayout = databaseViewModel::resetErdLayout,
                    onRefresh = databaseViewModel::loadSchemaDiagram,
                    onNavigateToTable = { tableObj ->
                        databaseViewModel.inspectObject(tableObj)
                        showExplorer = true
                    },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                )
            } else {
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
                diagnostics = diagnosticsState,
                bracketMatch = bracketMatchState,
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
            }

            if (isResultsVisible) {
                QueryResultsPanel(
                    isExecuting = isExecuting,
                    summary = executionSummary,
                    onCancel = databaseViewModel::cancelExecution,
                    onDismiss = databaseViewModel::dismissResults,
                    onExportResult = { rowsResult, format ->
                        val payload = when (format) {
                            DataExchangeFormat.CSV -> DataExchange.exportToCsv(rowsResult.columns, rowsResult.rows)
                            DataExchangeFormat.JSON -> DataExchange.exportToJson(rowsResult.columns, rowsResult.rows)
                        }
                        pendingExportPayload = payload
                        val suggested = "query_result.${format.extension}"
                        when (format) {
                            DataExchangeFormat.CSV -> createCsvLauncher.launch(suggested)
                            DataExchangeFormat.JSON -> createJsonLauncher.launch(suggested)
                        }
                    },
                )
            }
        }

        if (showDbSelector) {
            DatabaseSelectorDialog(
                engine = activeEngine,
                capabilities = activeCapabilities,
                activeConnection = activeConnection,
                recentConnections = recentConnections,
                onCreateDatabaseFile = { suggestedName ->
                    pendingNewDbFileName = suggestedName
                    createDbLauncher.launch(suggestedName)
                },
                onOpenDatabaseFile = { openDbLauncher.launch(arrayOf("*/*")) },
                onConnectRemote = {
                    databaseViewModel.clearConnectionError()
                    showRemoteDialog = true
                },
                onSelectRecent = databaseViewModel::openRecentConnection,
                onRemoveRecent = databaseViewModel::removeRecentConnection,
                onSelectInMemory = databaseViewModel::openInMemory,
                onDisconnect = {
                    databaseViewModel.disconnect()
                    showWelcome = true
                },
                onDismiss = { showDbSelector = false },
            )
        }

        if (showExplorer) {
            DatabaseExplorerSheet(
                engine = activeEngine,
                capabilities = activeCapabilities,
                connectionName = activeConnection?.displayName ?: "No DB",
                objects = schemaObjects,
                isLoadingSchema = isLoadingSchema,
                schemaError = schemaError,
                selectedDetails = selectedObjectDetails,
                browsingPage = browsingPage,
                isLoadingData = isLoadingData,
                dataError = dataOperationError,
                onRefreshSchema = databaseViewModel::refreshSchema,
                onInspectObject = databaseViewModel::inspectObject,
                onBrowseObject = databaseViewModel::openDataBrowser,
                onCloseDataBrowser = databaseViewModel::closeDataBrowser,
                onInsertName = { name ->
                    editorViewModel.insertTextAtCursor(name)
                    showExplorer = false
                },
                onGenerateQuery = { obj ->
                    val quoted = "\"${obj.name.replace("\"", "\"\"")}\""
                    editorViewModel.insertTextAtCursor("SELECT * FROM $quoted LIMIT 100;\n")
                    showExplorer = false
                },
                onInsertRecord = databaseViewModel::insertRecord,
                onUpdateRecord = databaseViewModel::updateRecord,
                onDeleteRecord = databaseViewModel::deleteRecord,
                isImportingData = isImportingData,
                lastImportResult = lastImportResult,
                onDismissImportResult = databaseViewModel::clearImportResult,
                onExportObject = { obj, format ->
                    coroutineScope.launch {
                        val res = databaseViewModel.exportObjectData(obj, format)
                        res.onSuccess { payload ->
                            pendingExportPayload = payload
                            val suggested = "${obj.name}.${format.extension}"
                            when (format) {
                                DataExchangeFormat.CSV -> createCsvLauncher.launch(suggested)
                                DataExchangeFormat.JSON -> createJsonLauncher.launch(suggested)
                            }
                        }.onFailure { err ->
                            snackbarHostState.showSnackbar("Export failed: ${err.message}")
                        }
                    }
                },
                onImportObject = { obj, format, atomicity, csvOptions ->
                    pendingImportRequest = PendingImportRequest(obj, format, atomicity, csvOptions)
                    openImportLauncher.launch(arrayOf("*/*"))
                },
                indexes = indexes,
                onOpenErd = {
                    showExplorer = false
                    databaseViewModel.loadSchemaDiagram()
                    isErdTabOpen = true
                    isErdTabSelected = true
                },
                onOpenTools = {
                    showExplorer = false
                    databaseViewModel.clearMaintenanceStatus()
                    databaseViewModel.loadMaintenanceTools()
                    showTools = true
                },
                onCreateIndex = databaseViewModel::createIndex,
                onDropIndex = databaseViewModel::dropIndex,
                onDismiss = {
                    showExplorer = false
                    databaseViewModel.closeDataBrowser()
                },
            )
        }

        if (showTools) {
            DatabaseToolsSheet(
                connectionName = activeConnection?.displayName ?: "No DB",
                isInMemory = activeConnection?.isInMemory ?: false,
                properties = databaseProperties,
                integrityResult = integrityCheckResult,
                fkViolations = foreignKeyViolations,
                attachedDatabases = attachedDatabases,
                isRunning = isRunningMaintenance,
                statusMessage = maintenanceMessage,
                onRunIntegrityCheck = databaseViewModel::runIntegrityCheck,
                onRunForeignKeyCheck = databaseViewModel::runForeignKeyCheck,
                onRunVacuum = databaseViewModel::runVacuum,
                onRunAnalyze = databaseViewModel::runAnalyze,
                onRunReindex = databaseViewModel::runReindex,
                onBackupDatabase = {
                    val base = activeConnection?.displayName?.removeSuffix(".db") ?: "database"
                    backupDbLauncher.launch("${base}_backup.db")
                },
                onRestoreDatabase = { restoreDbLauncher.launch(arrayOf("*/*")) },
                onAttachDatabase = { alias ->
                    pendingAttachAlias = alias
                    attachDbLauncher.launch(arrayOf("*/*"))
                },
                onDetachDatabase = databaseViewModel::detachDatabase,
                onDismiss = { showTools = false },
            )
        }

        if (showFormatOptions) {
            SqlFormatOptionsDialog(
                initialBeautify = beautifyOptions,
                initialUglify = uglifyOptions,
                onApplyBeautify = { opts ->
                    editorViewModel.updateBeautifyOptions(opts)
                    editorViewModel.beautifySelectionOrDocument(opts)
                    showFormatOptions = false
                },
                onApplyUglify = { opts ->
                    editorViewModel.updateUglifyOptions(opts)
                    editorViewModel.uglifySelectionOrDocument(opts)
                    showFormatOptions = false
                },
                onDismiss = { showFormatOptions = false },
            )
        }

        if (showQueryLibrary) {
            QueryLibrarySheet(
                history = queryHistory,
                savedQueries = savedQueries,
                activeConnectionId = activeConnection?.id,
                activeConnectionName = activeConnection?.displayName,
                currentEditorSql = editorState.text.toString(),
                onLoadSql = editorViewModel::loadSqlInActiveTab,
                onOpenInNewTab = { title, sql ->
                    editorViewModel.createTab(title = title, initialText = sql)
                },
                onSaveQuery = databaseViewModel::saveQuery,
                onDeleteSavedQuery = databaseViewModel::deleteSavedQuery,
                onDeleteHistoryEntry = databaseViewModel::deleteHistoryEntry,
                onClearHistory = databaseViewModel::clearHistory,
                onDismiss = { showQueryLibrary = false },
            )
        }

        renamingTab?.let { tab ->
            RenameTabDialog(
                initialTitle = tab.title,
                onConfirm = { newTitle ->
                    editorViewModel.renameTab(tab.id, newTitle)
                    renamingTab = null
                },
                onDismiss = { renamingTab = null },
            )
        }

        pendingCloseTabId?.let { pendingId ->
            val pendingTab = tabs.firstOrNull { it.id == pendingId }
            if (pendingTab != null) {
                AlertDialog(
                    onDismissRequest = editorViewModel::dismissCloseTabPrompt,
                    title = { Text("Unsaved changes") },
                    text = { Text("Tab '${pendingTab.title}' has unsaved changes.") },
                    confirmButton = {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(onClick = editorViewModel::confirmCloseTab) {
                                Text("Discard", color = MaterialTheme.colorScheme.error)
                            }
                            TextButton(onClick = editorViewModel::saveAndClosePendingTab) {
                                Text("Save & Close")
                            }
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = editorViewModel::dismissCloseTabPrompt) {
                            Text("Cancel")
                        }
                    },
                )
            }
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
                    Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Previous match")
                }
                IconButton(onClick = onFindNext, enabled = matchCount > 0) {
                    Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Next match")
                }
                TextButton(onClick = onToggleReplace) {
                    Text(if (isReplaceVisible) "Hide" else "Replace")
                }
                IconButton(onClick = onClose) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close find")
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
) {
    val cursorPos by cursorPositionFlow.collectAsState()
    Text(
        text = "Ln ${cursorPos.line + 1}, Col ${cursorPos.column + 1}",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun EditorTabBar(
    tabs: List<EditorTab>,
    activeTabId: String,
    isErdTabOpen: Boolean = false,
    isErdTabSelected: Boolean = false,
    onSelectTab: (String) -> Unit,
    onSelectErdTab: () -> Unit = {},
    onCloseErdTab: () -> Unit = {},
    onCreateTab: () -> Unit,
    onRenameTab: (EditorTab) -> Unit,
    onSaveTab: (EditorTab) -> Unit,
    onCloseTab: (EditorTab) -> Unit,
) {
    val selectedIndex = if (isErdTabOpen && isErdTabSelected) {
        tabs.size
    } else {
        tabs.indexOfFirst { it.id == activeTabId }.coerceAtLeast(0)
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (tabs.isNotEmpty() || isErdTabOpen) {
            SecondaryScrollableTabRow(
                selectedTabIndex = selectedIndex,
                edgePadding = 4.dp,
                modifier = Modifier.weight(1f),
            ) {
                tabs.forEach { tab ->
                    val isActive = tab.id == activeTabId && !(isErdTabOpen && isErdTabSelected)
                    var menuExpanded by remember(tab.id) { mutableStateOf(false) }

                    Tab(
                        selected = isActive,
                        onClick = { onSelectTab(tab.id) },
                        text = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = if (tab.isDirty) "${tab.title} •" else tab.title,
                                    maxLines = 1,
                                )
                                if (isActive) {
                                    Box {
                                        IconButton(
                                            onClick = { menuExpanded = true },
                                            modifier = Modifier.size(20.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.MoreVert,
                                                contentDescription = "Tab options",
                                                modifier = Modifier.size(14.dp),
                                            )
                                        }
                                        DropdownMenu(
                                            expanded = menuExpanded,
                                            onDismissRequest = { menuExpanded = false },
                                        ) {
                                            DropdownMenuItem(
                                                text = { Text("Rename") },
                                                onClick = {
                                                    menuExpanded = false
                                                    onRenameTab(tab)
                                                },
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Save") },
                                                onClick = {
                                                    menuExpanded = false
                                                    onSaveTab(tab)
                                                },
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Close") },
                                                onClick = {
                                                    menuExpanded = false
                                                    onCloseTab(tab)
                                                },
                                            )
                                        }
                                    }
                                }
                                IconButton(
                                    onClick = { onCloseTab(tab) },
                                    modifier = Modifier.size(20.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Close ${tab.title}",
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                            }
                        },
                    )
                }
                if (isErdTabOpen) {
                    Tab(
                        selected = isErdTabSelected,
                        onClick = onSelectErdTab,
                        text = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = "ER Diagram",
                                    maxLines = 1,
                                    style = MaterialTheme.typography.labelMedium,
                                )
                                IconButton(
                                    onClick = onCloseErdTab,
                                    modifier = Modifier.size(20.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Close ER Diagram",
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                            }
                        },
                    )
                }
            }
        }
        IconButton(
            onClick = onCreateTab,
            modifier = Modifier.padding(horizontal = 4.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = "New tab",
            )
        }
    }
}

private fun resolveDisplayName(context: Context, uri: Uri): String? {
    return runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) cursor.getString(idx) else null
            } else {
                null
            }
        }
    }.getOrNull()
}

private data class PendingImportRequest(
    val obj: DatabaseObject,
    val format: DataExchangeFormat,
    val atomicity: ImportAtomicityPolicy,
    val csvOptions: CsvImportOptions,
)

@Composable
private fun SqlFormatOptionsDialog(
    initialBeautify: SqlBeautifyOptions,
    initialUglify: SqlUglifyOptions,
    onApplyBeautify: (SqlBeautifyOptions) -> Unit,
    onApplyUglify: (SqlUglifyOptions) -> Unit,
    onDismiss: () -> Unit,
) {
    var keywordCasing by remember { mutableStateOf(initialBeautify.keywordCasing) }
    var breakMajorClauses by remember { mutableStateOf(initialBeautify.breakMajorClauses) }
    var breakBeforeComma by remember { mutableStateOf(initialBeautify.breakBeforeComma) }
    var preserveCommentsOnUglify by remember { mutableStateOf(initialUglify.preserveComments) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("SQL Formatting Options") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Beautify Keyword Casing", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (casing in SqlKeywordCasing.entries) {
                        val label = when (casing) {
                            SqlKeywordCasing.UPPERCASE -> "UPPER"
                            SqlKeywordCasing.LOWERCASE -> "lower"
                            SqlKeywordCasing.PRESERVE -> "Keep"
                        }
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            tonalElevation = if (keywordCasing == casing) 4.dp else 1.dp,
                            color = if (keywordCasing == casing) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                            modifier = Modifier.clickable { keywordCasing = casing },
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable { breakMajorClauses = !breakMajorClauses },
                ) {
                    androidx.compose.material3.Checkbox(
                        checked = breakMajorClauses,
                        onCheckedChange = { breakMajorClauses = it },
                    )
                    Text("Break major clauses onto new lines", style = MaterialTheme.typography.bodySmall)
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable { breakBeforeComma = !breakBeforeComma },
                ) {
                    androidx.compose.material3.Checkbox(
                        checked = breakBeforeComma,
                        onCheckedChange = { breakBeforeComma = it },
                    )
                    Text("Break before commas", style = MaterialTheme.typography.bodySmall)
                }
                HorizontalDivider()
                Text("Uglify / Minify", style = MaterialTheme.typography.labelMedium)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable { preserveCommentsOnUglify = !preserveCommentsOnUglify },
                ) {
                    androidx.compose.material3.Checkbox(
                        checked = preserveCommentsOnUglify,
                        onCheckedChange = { preserveCommentsOnUglify = it },
                    )
                    Text("Preserve SQL comments when minifying", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(
                    onClick = {
                        onApplyUglify(SqlUglifyOptions(preserveComments = preserveCommentsOnUglify))
                    },
                ) {
                    Text("Uglify")
                }
                TextButton(
                    onClick = {
                        onApplyBeautify(
                            initialBeautify.copy(
                                keywordCasing = keywordCasing,
                                breakMajorClauses = breakMajorClauses,
                                breakBeforeComma = breakBeforeComma,
                            ),
                        )
                    },
                ) {
                    Text("Beautify")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

@Composable
private fun AutocompleteSuggestionStrip(
    items: List<CompletionItem>,
    onSelect: (CompletionItem) -> Unit,
    onDismiss: () -> Unit,
) {
    Surface(tonalElevation = 4.dp) {
        Column(modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (item in items) {
                    val kindTag = when (item.kind) {
                        CompletionKind.KEYWORD -> "KW"
                        CompletionKind.FUNCTION -> "FN"
                        CompletionKind.TABLE -> "TBL"
                        CompletionKind.VIEW -> "VW"
                        CompletionKind.COLUMN -> "COL"
                        CompletionKind.SNIPPET -> "SNP"
                        CompletionKind.OTHER -> ""
                    }
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        tonalElevation = 2.dp,
                        modifier = Modifier.clickable { onSelect(item) },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            if (kindTag.isNotEmpty()) {
                                Text(
                                    text = kindTag,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            Text(
                                text = item.label,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            )
                        }
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(28.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Dismiss suggestions",
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun RenameTabDialog(
    initialTitle: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var title by remember(initialTitle) { mutableStateOf(initialTitle) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename Tab") },
        text = {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Tab name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(title) },
                enabled = title.isNotBlank(),
            ) {
                Text("Rename")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}
