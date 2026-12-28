package com.mysteriouszero.mind.feature.editor.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.rememberTextFieldState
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mysteriouszero.mind.editor.core.HighlightUpdateStats
import com.mysteriouszero.mind.editor.core.TextPosition

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SqlWorkspace(
    onRunQuery: () -> Unit = {},
) {
    val editorState = rememberTextFieldState(initialText = INITIAL_SQL)
    var cursorPos by remember { mutableStateOf(TextPosition(0, 0)) }
    var highlightStats by remember { mutableStateOf(HighlightUpdateStats(0, 1)) }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .imePadding(),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Mind")
                        Text(
                            text = "Ln ${cursorPos.line + 1}, Col ${cursorPos.column + 1} • " +
                                "${highlightStats.linesRelexed}/${highlightStats.totalLines} lines lexed",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                        onClick = {
                            editorState.edit {
                                replace(0, length, generateLargeSampleSql(5000))
                            }
                        },
                    ) {
                        Text("5k Lines")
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
                modifier = Modifier.weight(1f),
                onCursorPositionChanged = { cursorPos = it },
                onHighlightStatsChanged = { highlightStats = it },
            )
        }
    }
}

private fun generateLargeSampleSql(lines: Int): String = buildString(lines * 56) {
    appendLine("-- Generated $lines-line SQLite benchmark query")
    for (i in 1..lines) {
        append("SELECT id, name, ROUND(score * 1.5, 2) FROM users WHERE id = ")
        append(i)
        append(" AND status = 'active';\n")
    }
}

private val INITIAL_SQL = """
-- Mind SQL Editor (Phase 0 Spike)
SELECT
    id,
    name,
    email
FROM users
WHERE active = 1
ORDER BY name;
""".trimIndent()
