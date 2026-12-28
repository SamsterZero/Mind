package com.mysteriouszero.mind.feature.editor.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mysteriouszero.mind.editor.core.HighlightSnapshot
import com.mysteriouszero.mind.editor.core.TextPosition
import kotlinx.coroutines.flow.StateFlow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SqlWorkspace(
    onRunQuery: () -> Unit = {},
    editorViewModel: EditorViewModel = viewModel(),
) {
    val benchmarkState by editorViewModel.benchmarkTextFieldState.collectAsState()
    val editorState = benchmarkState ?: editorViewModel.textFieldState
    val highlightSnapshotState = editorViewModel.highlightSnapshot.collectAsState()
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
                        Text("Mind")
                        EditorStatusSubtitle(
                            cursorPositionFlow = editorViewModel.cursorPosition,
                            highlightSnapshotState = highlightSnapshotState,
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onRunQuery) {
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
            Surface(tonalElevation = 2.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    TextButton(
                        onClick = { editorState.undoState.undo() },
                        enabled = editorState.undoState.canUndo,
                    ) {
                        Text("Undo")
                    }
                    TextButton(
                        onClick = { editorState.undoState.redo() },
                        enabled = editorState.undoState.canRedo,
                    ) {
                        Text("Redo")
                    }
                    TextButton(
                        onClick = {
                            editorState.edit {
                                replace(selection.min, selection.max, "    ")
                            }
                        },
                    ) {
                        Text("Tab")
                    }
                    TextButton(
                        onClick = { editorViewModel.toggleBenchmark5kLines() },
                    ) {
                        Text(if (benchmarkState != null) "Exit 5k" else "5k Lines")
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
            SqlEditor(
                state = editorState,
                highlightSnapshot = highlightSnapshotState,
                modifier = Modifier.weight(1f),
            )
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
