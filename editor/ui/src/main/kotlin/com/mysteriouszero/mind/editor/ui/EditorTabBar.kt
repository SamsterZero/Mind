package com.mysteriouszero.mind.editor.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FindReplace
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Immutable
data class EditorTabItem(
    val id: String,
    val title: String,
    val isDirty: Boolean,
)

@Composable
fun EditorTabBar(
    tabs: List<EditorTabItem>,
    activeTabId: String,
    isErdTabOpen: Boolean,
    isErdTabSelected: Boolean,
    onSelectTab: (String) -> Unit,
    onSelectErdTab: () -> Unit,
    onCloseErdTab: () -> Unit,
    onCreateTab: () -> Unit,
    onRenameTab: (EditorTabItem) -> Unit,
    onSaveTab: (EditorTabItem) -> Unit,
    onOpenHistory: () -> Unit,
    onOpenFind: () -> Unit,
    onCloseTab: (EditorTabItem) -> Unit,
    modifier: Modifier = Modifier,
    pillSurfaceModifier: @Composable (isActive: Boolean) -> Modifier = { Modifier },
) {
    Row(
        modifier = modifier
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
                        modifier = pillSurfaceModifier(isActive)
                            .selectable(
                                selected = isActive,
                                role = Role.Tab,
                                onClick = { onSelectTab(tab.id) },
                            ),
                    ) {
                        CompositionLocalProvider(LocalContentColor provides contentColor) {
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
                                                    Icon(imageVector = Icons.Rounded.Edit, contentDescription = null)
                                                },
                                                onClick = {
                                                    menuExpanded = false
                                                    onRenameTab(tab)
                                                },
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Save") },
                                                leadingIcon = {
                                                    Icon(imageVector = Icons.Rounded.Save, contentDescription = null)
                                                },
                                                onClick = {
                                                    menuExpanded = false
                                                    onSaveTab(tab)
                                                },
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Find & replace") },
                                                leadingIcon = {
                                                    Icon(imageVector = Icons.Rounded.FindReplace, contentDescription = null)
                                                },
                                                onClick = {
                                                    menuExpanded = false
                                                    onOpenFind()
                                                },
                                            )
                                            DropdownMenuItem(
                                                text = { Text("History") },
                                                leadingIcon = {
                                                    Icon(imageVector = Icons.Rounded.History, contentDescription = null)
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
                            modifier = pillSurfaceModifier(isErdTabSelected)
                                .selectable(
                                    selected = isErdTabSelected,
                                    role = Role.Tab,
                                    onClick = onSelectErdTab,
                                ),
                        ) {
                            CompositionLocalProvider(LocalContentColor provides erdContentColor) {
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
                .then(pillSurfaceModifier(false)),
            contentAlignment = Alignment.Center,
        ) {
            IconButton(
                onClick = onCreateTab,
                modifier = Modifier.size(32.dp),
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
}

@Composable
fun RenameTabDialog(
    initialTitle: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    textField: @Composable (
        value: String,
        onValueChange: (String) -> Unit,
        label: String,
        modifier: Modifier,
    ) -> Unit = { value, onValueChange, label, fieldModifier ->
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(label) },
            singleLine = true,
            modifier = fieldModifier,
        )
    },
) {
    var title by remember(initialTitle) { mutableStateOf(initialTitle) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename Tab") },
        text = {
            textField(title, { title = it }, "Tab name", Modifier.fillMaxWidth())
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
