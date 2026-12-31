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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatIndentDecrease
import androidx.compose.material.icons.automirrored.rounded.FormatIndentIncrease
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CodeOff
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.UnfoldLess
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FindReplace
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.mysteriouszero.mind.core.designsystem.LiquidGlassEdge
import com.mysteriouszero.mind.core.designsystem.LiquidGlassTopAppBar
import com.mysteriouszero.mind.core.designsystem.liquidGlassBackdropSource
import com.mysteriouszero.mind.core.designsystem.liquidGlassSurface
import com.mysteriouszero.mind.core.designsystem.rememberLiquidGlassBackdropState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mysteriouszero.mind.R
import com.mysteriouszero.mind.core.designsystem.MindCompactTextField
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
import com.mysteriouszero.mind.feature.database.domain.SqlDialect
import com.mysteriouszero.mind.feature.database.domain.SqlStatementSplitter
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SqlWorkspace(
    onRunQuery: (() -> Unit)? = null,
    isOverlayOpen: Boolean = false,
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
    var showWelcome by remember { mutableStateOf(showWelcomeInitially) }
    var showRemoteDialog by remember { mutableStateOf(false) }
    var pendingNewDbFileName by remember { mutableStateOf("database.db") }
    var pendingAttachAlias by remember { mutableStateOf<String?>(null) }
    var renamingTab by remember { mutableStateOf<EditorTab?>(null) }
    var pendingExportPayload by remember { mutableStateOf<String?>(null) }
    var pendingImportRequest by remember { mutableStateOf<PendingImportRequest?>(null) }
    var pendingRunAllConfirmation by remember { mutableStateOf<PendingDestructiveRun?>(null) }
    val transientHighlightState = remember { mutableStateOf<TextRange?>(null) }
    var transientHighlightVersion by remember { mutableIntStateOf(0) }
    val haptic = LocalHapticFeedback.current
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(transientHighlightVersion) {
        if (transientHighlightVersion > 0) {
            delay(700L)
            transientHighlightState.value = null
        }
    }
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

    LaunchedEffect(activeEngine.id, activeConnection?.noBackslashEscapes) {
        editorViewModel.setDialectEngine(
            engineId = activeEngine.id,
            noBackslashEscapes = activeConnection?.noBackslashEscapes == true,
        )
    }

    LaunchedEffect(activeConnection?.id) {
        if (activeConnection == null || !databaseViewModel.capabilities.supportsSchemaInspection) {
            isErdTabOpen = false
            isErdTabSelected = false
        } else if (isErdTabOpen) {
            databaseViewModel.loadSchemaDiagram()
        }
    }

    BackHandler(enabled = !isOverlayOpen && isErdTabOpen && isErdTabSelected) {
        isErdTabSelected = false
    }

    BackHandler(enabled = !isOverlayOpen && isFindVisible && !(isErdTabOpen && isErdTabSelected)) {
        editorViewModel.closeFind()
    }

    BackHandler(enabled = !isOverlayOpen && isResultsVisible && !isFindVisible && !(isErdTabOpen && isErdTabSelected)) {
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

    val backdropState = rememberLiquidGlassBackdropState()

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .imePadding(),
        contentWindowInsets = ScaffoldDefaults.contentWindowInsets.exclude(WindowInsets.navigationBars),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            LiquidGlassTopAppBar(
                backdropState = backdropState,
                expandedHeight = 48.dp,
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
                    }
                },
                actions = {
                    if (databaseViewModel.capabilities.supportsSchemaInspection) {
                        IconButton(onClick = {
                            databaseViewModel.refreshSchema()
                            showExplorer = true
                        }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_database),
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
                        if (isErdTabOpen && isErdTabSelected && benchmarkState == null) {
                            isErdTabSelected = false
                            editorViewModel.openFind()
                        } else if (isFindVisible) {
                            editorViewModel.closeFind()
                        } else {
                            editorViewModel.openFind()
                        }
                    }) {
                        Icon(
                            imageVector = Icons.Rounded.FindReplace,
                            contentDescription = "Find and replace",
                        )
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = "Settings",
                        )
                    }
                },
                bottomContent = if (isFindVisible && !(isErdTabOpen && isErdTabSelected && benchmarkState == null)) {
                    {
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
                } else {
                    null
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
                            backdropState = backdropState,
                            onSelect = editorViewModel::applyCompletion,
                            onDismiss = editorViewModel::dismissCompletions,
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .liquidGlassSurface(
                                backdropState = backdropState,
                                tintColor = MaterialTheme.colorScheme.surface,
                                backdropBaseColor = MaterialTheme.colorScheme.background,
                                edge = LiquidGlassEdge.TOP,
                                blurRadius = 20.dp,
                                shadowElevation = 6.dp,
                            )
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = { editorState.undoState.undo() },
                            enabled = !isRestoring && editorState.undoState.canUndo,
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Undo,
                                contentDescription = "Undo",
                            )
                        }
                        IconButton(
                            onClick = { editorState.undoState.redo() },
                            enabled = !isRestoring && editorState.undoState.canRedo,
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Redo,
                                contentDescription = "Redo",
                            )
                        }
                        IconButton(
                            onClick = { editorViewModel.indentSelection() },
                            enabled = !isRestoring,
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.FormatIndentIncrease,
                                contentDescription = "Indent",
                            )
                        }
                        IconButton(
                            onClick = { editorViewModel.outdentSelection() },
                            enabled = !isRestoring,
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.FormatIndentDecrease,
                                contentDescription = "Outdent",
                            )
                        }
                        IconButton(
                            onClick = { editorViewModel.toggleLineComment() },
                            enabled = !isRestoring,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CodeOff,
                                contentDescription = "Toggle line comment",
                            )
                        }
                        IconButton(
                            onClick = { editorViewModel.beautifySelectionOrDocument(beautifyOptions) },
                            enabled = !isRestoring,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoFixHigh,
                                contentDescription = "Beautify SQL",
                            )
                        }
                        IconButton(
                            onClick = { editorViewModel.uglifySelectionOrDocument(uglifyOptions) },
                            enabled = !isRestoring,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Compress,
                                contentDescription = "Uglify SQL (single line per query)",
                            )
                        }
                        IconButton(
                            onClick = { editorViewModel.minifySelectionOrDocument(uglifyOptions) },
                            enabled = !isRestoring,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.UnfoldLess,
                                contentDescription = "Minify SQL (single line)",
                            )
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .liquidGlassBackdropSource(backdropState),
        ) {
            val maxResultsHeight = (
                this.maxHeight -
                    innerPadding.calculateTopPadding() -
                    innerPadding.calculateBottomPadding()
                ).coerceAtLeast(140.dp)
            val tabRowHeight = if (benchmarkState == null) 52.dp else 0.dp
            Column(modifier = Modifier.fillMaxSize()) {
            if (isErdTabOpen && isErdTabSelected && benchmarkState == null) {
                val erdBackdropState = rememberLiquidGlassBackdropState()
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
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
                            .fillMaxSize()
                            .liquidGlassBackdropSource(erdBackdropState)
                            .padding(top = innerPadding.calculateTopPadding() + tabRowHeight),
                    )
                    if (benchmarkState == null) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(top = innerPadding.calculateTopPadding() + 8.dp),
                        ) {
                            EditorTabBar(
                                tabs = tabs,
                                activeTabId = activeTabId,
                                backdropState = erdBackdropState,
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
                                onSaveTab = { tab ->
                                    editorViewModel.saveTab(tab.id)
                                    val sqlToSave = editorState.text.toString()
                                    if (sqlToSave.isNotBlank()) {
                                        databaseViewModel.saveQuery(
                                            title = tab.title,
                                            sql = sqlToSave,
                                            scopeToConnection = false,
                                        )
                                    }
                                },
                                onOpenHistory = { showQueryLibrary = true },
                                onOpenFind = {
                                    if (isFindVisible) editorViewModel.closeFind() else editorViewModel.openFind()
                                },
                                onCloseTab = { editorViewModel.requestCloseTab(it.id) },
                            )
                        }
                    }
                }
            } else {
                val runButtonBackdropState = rememberLiquidGlassBackdropState()
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
                    SqlEditor(
                        state = editorState,
                        highlightSnapshot = highlightSnapshotState,
                        enabled = !isRestoring,
                        preferences = preferences,
                        searchMatches = searchMatchesState,
                        activeMatchIndex = activeMatchIndexState,
                        diagnostics = diagnosticsState,
                        bracketMatch = bracketMatchState,
                        transientHighlightRange = transientHighlightState,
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
                        modifier = Modifier
                            .fillMaxSize()
                            .liquidGlassBackdropSource(runButtonBackdropState),
                        topContentPadding = innerPadding.calculateTopPadding() + tabRowHeight,
                        bottomContentPadding = innerPadding.calculateBottomPadding() +
                            if (!isResultsVisible && !isImeVisible) {
                                WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                            } else {
                                0.dp
                            },
                    )
                    if (benchmarkState == null) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(top = innerPadding.calculateTopPadding() + 8.dp),
                        ) {
                            EditorTabBar(
                                tabs = tabs,
                                activeTabId = activeTabId,
                                backdropState = runButtonBackdropState,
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
                                onSaveTab = { tab ->
                                    editorViewModel.saveTab(tab.id)
                                    val sqlToSave = editorState.text.toString()
                                    if (sqlToSave.isNotBlank()) {
                                        databaseViewModel.saveQuery(
                                            title = tab.title,
                                            sql = sqlToSave,
                                            scopeToConnection = false,
                                        )
                                    }
                                },
                                onOpenHistory = { showQueryLibrary = true },
                                onOpenFind = {
                                    if (isFindVisible) editorViewModel.closeFind() else editorViewModel.openFind()
                                },
                                onCloseTab = { editorViewModel.requestCloseTab(it.id) },
                            )
                        }
                    }
                    EditorStatusSubtitle(
                        cursorPositionFlow = editorViewModel.cursorPosition,
                        backdropState = runButtonBackdropState,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .then(
                                if (!isResultsVisible && !isImeVisible) {
                                    Modifier.navigationBarsPadding()
                                } else {
                                    Modifier
                                },
                            )
                            .padding(
                                start = 12.dp,
                                bottom = innerPadding.calculateBottomPadding() + 12.dp,
                            ),
                    )
                    @OptIn(ExperimentalFoundationApi::class)
                    val fabShape = FloatingActionButtonDefaults.shape
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .then(
                                if (!isResultsVisible && !isImeVisible) {
                                    Modifier.navigationBarsPadding()
                                } else {
                                    Modifier
                                },
                            )
                            .padding(
                                end = 16.dp,
                                bottom = innerPadding.calculateBottomPadding() + 16.dp,
                            )
                            .size(56.dp)
                            .liquidGlassSurface(
                                backdropState = runButtonBackdropState,
                                tintColor = MaterialTheme.colorScheme.primaryContainer,
                                edge = LiquidGlassEdge.ALL,
                                shape = fabShape,
                                blurRadius = 18.dp,
                                shadowElevation = 8.dp,
                            )
                            .combinedClickable(
                                onClick = {
                                    if (onRunQuery != null) {
                                        onRunQuery()
                                    } else {
                                        val dialect = SqlDialect.fromEngineId(activeEngine.id)
                                        val noBackslashEscapes = activeConnection?.noBackslashEscapes == true
                                        val stmt = SqlStatementSplitter.statementAtCursor(
                                            source = editorState.text,
                                            cursorOffset = editorState.selection.end,
                                            dialect = dialect,
                                            noBackslashEscapes = noBackslashEscapes,
                                        )
                                        if (stmt != null) {
                                            transientHighlightState.value = TextRange(stmt.startOffset, stmt.endOffset)
                                            transientHighlightVersion++
                                            val executableSql = stmt.toExecutableSql(dialect)
                                            val reasons = if (preferences.confirmDestructiveQueries) {
                                                SqlStatementSplitter.findDestructiveReasons(
                                                    source = executableSql,
                                                    dialect = dialect,
                                                    noBackslashEscapes = noBackslashEscapes,
                                                )
                                            } else {
                                                emptySet()
                                            }
                                            if (reasons.isNotEmpty()) {
                                                pendingRunAllConfirmation = PendingDestructiveRun(
                                                    sql = executableSql,
                                                    reasons = reasons,
                                                    isRunAll = false,
                                                    connectionId = activeConnection?.id,
                                                )
                                            } else {
                                                databaseViewModel.runSql(
                                                    fullText = executableSql,
                                                    selectionStart = 0,
                                                    selectionEnd = 0,
                                                )
                                            }
                                        } else {
                                            databaseViewModel.runSql(
                                                fullText = editorState.text,
                                                selectionStart = 0,
                                                selectionEnd = 0,
                                            )
                                        }
                                    }
                                },
                                onLongClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    val dialect = SqlDialect.fromEngineId(activeEngine.id)
                                    val fullSql = editorState.text.toString()
                                    val noBackslashEscapes = activeConnection?.noBackslashEscapes == true
                                    val reasons = if (preferences.confirmDestructiveQueries) {
                                        SqlStatementSplitter.findDestructiveReasons(
                                            source = fullSql,
                                            dialect = dialect,
                                            noBackslashEscapes = noBackslashEscapes,
                                        )
                                    } else {
                                        emptySet()
                                    }
                                    if (reasons.isNotEmpty()) {
                                        pendingRunAllConfirmation = PendingDestructiveRun(
                                            sql = fullSql,
                                            reasons = reasons,
                                            isRunAll = true,
                                            connectionId = activeConnection?.id,
                                        )
                                    } else {
                                        databaseViewModel.runSql(
                                            fullText = fullSql,
                                            selectionStart = 0,
                                            selectionEnd = 0,
                                        )
                                    }
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = "Run statement at cursor (long-press to run all)",
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
            }

            if (isResultsVisible) {
                Box(
                    modifier = Modifier
                        .then(if (!isImeVisible) Modifier.navigationBarsPadding() else Modifier)
                        .padding(bottom = innerPadding.calculateBottomPadding()),
                ) {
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
                        maxHeight = maxResultsHeight,
                    )
                }
            }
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
                onClearSelectedDetails = databaseViewModel::clearObjectDetails,
                onBrowseObject = databaseViewModel::openDataBrowser,
                onCloseDataBrowser = databaseViewModel::closeDataBrowser,
                onInsertName = { name ->
                    isErdTabSelected = false
                    editorViewModel.insertTextAtCursor(name)
                    showExplorer = false
                },
                onGenerateQuery = { obj ->
                    val quoted = "\"${obj.name.replace("\"", "\"\"")}\""
                    isErdTabSelected = false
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

        pendingRunAllConfirmation?.let { pending ->
            val stmtCount = remember(pending.sql, activeEngine.id, activeConnection?.noBackslashEscapes) {
                SqlStatementSplitter.split(
                    source = pending.sql,
                    dialect = SqlDialect.fromEngineId(activeEngine.id),
                    noBackslashEscapes = activeConnection?.noBackslashEscapes == true,
                ).size
            }
            AlertDialog(
                onDismissRequest = { pendingRunAllConfirmation = null },
                title = { Text(if (pending.isRunAll) "Confirm Run All" else "Confirm Execution") },
                text = {
                    val subject = if (pending.isRunAll) "script ($stmtCount statements)" else "statement"
                    Text("This $subject contains ${pending.reasons.joinToString(", ")}. Continue?")
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            pendingRunAllConfirmation = null
                            if (pending.connectionId == activeConnection?.id) {
                                databaseViewModel.runSql(
                                    fullText = pending.sql,
                                    selectionStart = 0,
                                    selectionEnd = 0,
                                )
                            } else {
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar("Active database connection changed; execution cancelled.")
                                }
                            }
                        },
                    ) {
                        Text(
                            text = if (pending.isRunAll) "Run All" else "Run",
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                },
                dismissButton = {
                    TextButton(onClick = { pendingRunAllConfirmation = null }) {
                        Text("Cancel")
                    }
                },
            )
        }

        if (showQueryLibrary) {
            QueryLibrarySheet(
                history = queryHistory,
                savedQueries = savedQueries,
                activeConnectionId = activeConnection?.id,
                activeConnectionName = activeConnection?.displayName,
                currentEditorSql = editorState.text.toString(),
                onLoadSql = { sql ->
                    isErdTabSelected = false
                    editorViewModel.loadSqlInActiveTab(sql)
                },
                onOpenInNewTab = { title, sql ->
                    isErdTabSelected = false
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
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                IconButton(
                    onClick = onToggleReplace,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = if (isReplaceVisible) {
                            Icons.Rounded.KeyboardArrowDown
                        } else {
                            Icons.AutoMirrored.Rounded.KeyboardArrowRight
                        },
                        contentDescription = if (isReplaceVisible) "Hide replace" else "Show replace",
                        modifier = Modifier.size(20.dp),
                    )
                }
                MindCompactTextField(
                    value = findQuery,
                    onValueChange = onFindQueryChange,
                    placeholder = "Find",
                    modifier = Modifier.weight(1f),
                    trailingIcon = {
                        Text(
                            text = if (matchCount == 0) "0/0" else "${activeIndex + 1}/$matchCount",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Surface(
                            shape = MaterialTheme.shapes.extraSmall,
                            color = if (matchCase) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                            modifier = Modifier
                                .clip(MaterialTheme.shapes.extraSmall)
                                .clickable(onClick = onToggleMatchCase),
                        ) {
                            Text(
                                text = "Aa",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (matchCase) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                            )
                        }
                    },
                )
                IconButton(
                    onClick = onFindPrevious,
                    enabled = matchCount > 0,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowUp,
                        contentDescription = "Previous match",
                        modifier = Modifier.size(20.dp),
                    )
                }
                IconButton(
                    onClick = onFindNext,
                    enabled = matchCount > 0,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = "Next match",
                        modifier = Modifier.size(20.dp),
                    )
                }
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close find",
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            if (isReplaceVisible) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    MindCompactTextField(
                        value = replaceQuery,
                        onValueChange = onReplaceQueryChange,
                        placeholder = "Replace",
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = onReplaceCurrent,
                        enabled = matchCount > 0,
                        modifier = Modifier.height(36.dp),
                    ) {
                        Text("Replace")
                    }
                    TextButton(
                        onClick = onReplaceAll,
                        enabled = matchCount > 0,
                        modifier = Modifier.height(36.dp),
                    ) {
                        Text("All")
                    }
                }
            }
        }
}

@Composable
private fun EditorStatusSubtitle(
    cursorPositionFlow: StateFlow<TextPosition>,
    modifier: Modifier = Modifier,
    backdropState: com.mysteriouszero.mind.core.designsystem.LiquidGlassBackdropState? = null,
) {
    val cursorPos by cursorPositionFlow.collectAsState()
    val pillShape = androidx.compose.foundation.shape.CircleShape
    Box(
        modifier = modifier.then(
            if (backdropState != null) {
                Modifier.liquidGlassSurface(
                    backdropState = backdropState,
                    tintColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    edge = LiquidGlassEdge.ALL,
                    shape = pillShape,
                    blurRadius = 18.dp,
                    shadowElevation = 4.dp,
                )
            } else {
                Modifier
                    .clip(pillShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f))
            },
        ),
    ) {
        Text(
            text = "Ln ${cursorPos.line + 1}, Col ${cursorPos.column + 1}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        )
    }
}

@Composable
private fun EditorTabBar(
    tabs: List<EditorTab>,
    activeTabId: String,
    backdropState: com.mysteriouszero.mind.core.designsystem.LiquidGlassBackdropState,
    isErdTabOpen: Boolean = false,
    isErdTabSelected: Boolean = false,
    onSelectTab: (String) -> Unit,
    onSelectErdTab: () -> Unit = {},
    onCloseErdTab: () -> Unit = {},
    onCreateTab: () -> Unit,
    onRenameTab: (EditorTab) -> Unit,
    onSaveTab: (EditorTab) -> Unit,
    onOpenHistory: () -> Unit,
    onOpenFind: () -> Unit,
    onCloseTab: (EditorTab) -> Unit,
) {
    val pillShape = androidx.compose.foundation.shape.CircleShape
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 10.dp, end = 8.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (tabs.isNotEmpty() || isErdTabOpen) {
            val listState = rememberLazyListState()
            val selectedIndex = when {
                isErdTabOpen && isErdTabSelected -> tabs.size
                else -> tabs.indexOfFirst { it.id == activeTabId }
            }
            LaunchedEffect(selectedIndex, tabs.size, isErdTabOpen) {
                if (selectedIndex < 0) return@LaunchedEffect
                val layoutInfo = listState.layoutInfo
                val visible = layoutInfo.visibleItemsInfo.firstOrNull { it.index == selectedIndex }
                val isFullyVisible = visible != null &&
                    visible.offset >= 0 &&
                    visible.offset + visible.size <= layoutInfo.viewportEndOffset
                if (!isFullyVisible) {
                    listState.animateScrollToItem(selectedIndex)
                }
            }
            LazyRow(
                state = listState,
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items(tabs, key = { it.id }) { tab ->
                    val isActive = tab.id == activeTabId && !(isErdTabOpen && isErdTabSelected)
                    var menuExpanded by remember(tab.id) { mutableStateOf(false) }
                    val contentColor = if (isActive) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }

                    Box(
                        modifier = Modifier
                            .liquidGlassSurface(
                                backdropState = backdropState,
                                tintColor = if (isActive) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                },
                                edge = LiquidGlassEdge.ALL,
                                shape = pillShape,
                                blurRadius = 16.dp,
                                shadowElevation = 4.dp,
                            )
                            .selectable(
                                selected = isActive,
                                role = Role.Tab,
                                onClick = { onSelectTab(tab.id) },
                            ),
                    ) {
                        androidx.compose.runtime.CompositionLocalProvider(
                            androidx.compose.material3.LocalContentColor provides contentColor,
                        ) {
                        Row(
                            modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = if (tab.isDirty) "${tab.title} •" else tab.title,
                                maxLines = 1,
                                color = contentColor,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                                ),
                            )
                            if (isActive) {
                                Box(modifier = Modifier.size(20.dp)) {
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
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = Icons.Rounded.Edit,
                                                    contentDescription = null,
                                                )
                                            },
                                            onClick = {
                                                menuExpanded = false
                                                onRenameTab(tab)
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Save") },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = Icons.Rounded.Save,
                                                    contentDescription = null,
                                                )
                                            },
                                            onClick = {
                                                menuExpanded = false
                                                onSaveTab(tab)
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Find & replace") },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = Icons.Rounded.FindReplace,
                                                    contentDescription = null,
                                                )
                                            },
                                            onClick = {
                                                menuExpanded = false
                                                onOpenFind()
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text("History") },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = Icons.Rounded.History,
                                                    contentDescription = null,
                                                )
                                            },
                                            onClick = {
                                                menuExpanded = false
                                                onOpenHistory()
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
                        }
                    }
                }
                if (isErdTabOpen) {
                    item(key = "__erd_tab__") {
                        val erdContentColor = if (isErdTabSelected) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        }
                        Box(
                            modifier = Modifier
                                .liquidGlassSurface(
                                    backdropState = backdropState,
                                    tintColor = if (isErdTabSelected) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    },
                                    edge = LiquidGlassEdge.ALL,
                                    shape = pillShape,
                                    blurRadius = 16.dp,
                                    shadowElevation = 4.dp,
                                )
                                .selectable(
                                    selected = isErdTabSelected,
                                    role = Role.Tab,
                                    onClick = onSelectErdTab,
                                ),
                        ) {
                            androidx.compose.runtime.CompositionLocalProvider(
                                androidx.compose.material3.LocalContentColor provides erdContentColor,
                            ) {
                            Row(
                                modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = "ER Diagram",
                                    maxLines = 1,
                                    color = erdContentColor,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (isErdTabSelected) FontWeight.SemiBold else FontWeight.Medium,
                                    ),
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
                            }
                        }
                    }
                }
            }
        } else {
            Spacer(modifier = Modifier.weight(1f))
        }
        Box(
            modifier = Modifier
                .size(32.dp)
                .liquidGlassSurface(
                    backdropState = backdropState,
                    tintColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    edge = LiquidGlassEdge.ALL,
                    shape = pillShape,
                    blurRadius = 16.dp,
                    shadowElevation = 4.dp,
                )
                .clickable(onClick = onCreateTab),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = "New tab",
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(18.dp),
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
private fun AutocompleteSuggestionStrip(
    items: List<CompletionItem>,
    backdropState: com.mysteriouszero.mind.core.designsystem.LiquidGlassBackdropState,
    onSelect: (CompletionItem) -> Unit,
    onDismiss: () -> Unit,
) {
    val pillShape = androidx.compose.foundation.shape.CircleShape
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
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
            Box(
                modifier = Modifier
                    .liquidGlassSurface(
                        backdropState = backdropState,
                        tintColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        edge = LiquidGlassEdge.ALL,
                        shape = pillShape,
                        blurRadius = 16.dp,
                        shadowElevation = 4.dp,
                    )
                    .clickable { onSelect(item) },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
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
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .size(28.dp)
                .liquidGlassSurface(
                    backdropState = backdropState,
                    tintColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    edge = LiquidGlassEdge.ALL,
                    shape = pillShape,
                    blurRadius = 16.dp,
                    shadowElevation = 4.dp,
                )
                .clickable(onClick = onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Dismiss suggestions",
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(16.dp),
            )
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
            MindCompactTextField(
                value = title,
                onValueChange = { title = it },
                label = "Tab name",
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

private data class PendingDestructiveRun(
    val sql: String,
    val reasons: Set<String>,
    val isRunAll: Boolean,
    val connectionId: String?,
)
