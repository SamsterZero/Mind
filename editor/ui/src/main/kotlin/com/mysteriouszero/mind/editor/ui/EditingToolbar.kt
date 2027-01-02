package com.mysteriouszero.mind.editor.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatIndentDecrease
import androidx.compose.material.icons.automirrored.rounded.FormatIndentIncrease
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CodeOff
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.UnfoldLess
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.mysteriouszero.mind.editor.language.api.CompletionItem
import com.mysteriouszero.mind.editor.language.api.CompletionKind

@Composable
fun EditorToolbar(
    enabled: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onIndent: () -> Unit,
    onOutdent: () -> Unit,
    onToggleComment: () -> Unit,
    onBeautify: () -> Unit,
    onUglify: () -> Unit,
    onMinify: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onUndo, enabled = enabled && canUndo) {
            Icon(imageVector = Icons.AutoMirrored.Rounded.Undo, contentDescription = "Undo")
        }
        IconButton(onClick = onRedo, enabled = enabled && canRedo) {
            Icon(imageVector = Icons.AutoMirrored.Rounded.Redo, contentDescription = "Redo")
        }
        IconButton(onClick = onIndent, enabled = enabled) {
            Icon(imageVector = Icons.AutoMirrored.Rounded.FormatIndentIncrease, contentDescription = "Indent")
        }
        IconButton(onClick = onOutdent, enabled = enabled) {
            Icon(imageVector = Icons.AutoMirrored.Rounded.FormatIndentDecrease, contentDescription = "Outdent")
        }
        IconButton(onClick = onToggleComment, enabled = enabled) {
            Icon(imageVector = Icons.Rounded.CodeOff, contentDescription = "Toggle line comment")
        }
        IconButton(onClick = onBeautify, enabled = enabled) {
            Icon(imageVector = Icons.Rounded.AutoFixHigh, contentDescription = "Format")
        }
        IconButton(onClick = onUglify, enabled = enabled) {
            Icon(imageVector = Icons.Rounded.Compress, contentDescription = "Compact")
        }
        IconButton(onClick = onMinify, enabled = enabled) {
            Icon(imageVector = Icons.Rounded.UnfoldLess, contentDescription = "Minify")
        }
    }
}

@Composable
fun AutocompleteSuggestionStrip(
    items: List<CompletionItem>,
    onSelect: (CompletionItem) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    pillSurfaceModifier: @Composable () -> Modifier = { Modifier },
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items.forEach { item ->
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
                modifier = pillSurfaceModifier()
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
                .then(pillSurfaceModifier())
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
