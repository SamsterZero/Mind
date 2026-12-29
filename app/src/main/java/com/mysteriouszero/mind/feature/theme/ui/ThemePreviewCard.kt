package com.mysteriouszero.mind.feature.theme.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mysteriouszero.mind.core.designsystem.LocalMindColors
import com.mysteriouszero.mind.core.designsystem.MindTheme
import com.mysteriouszero.mind.feature.theme.model.ResolvedTheme

@Composable
fun ThemePreviewCard(
    resolvedTheme: ResolvedTheme,
    modifier: Modifier = Modifier,
) {
    MindTheme(resolvedTheme = resolvedTheme) {
        val c = LocalMindColors.current
        Surface(
            modifier = modifier
                .fillMaxWidth()
                .border(1.dp, c.outline.copy(alpha = 0.45f), MaterialTheme.shapes.medium),
            shape = MaterialTheme.shapes.medium,
            color = c.background,
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Mini Toolbar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(c.toolbar)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "${resolvedTheme.preset.name} (${if (resolvedTheme.isDark) "Dark" else "Light"})",
                        style = MaterialTheme.typography.labelMedium,
                        color = c.onSurface,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Surface(
                        shape = CircleShape,
                        color = c.navigationSelected,
                    ) {
                        Text(
                            text = "mindtest",
                            style = MaterialTheme.typography.labelSmall,
                            color = c.onSurface,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }

                // Mini SQL Editor
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(c.editorBackground)
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    PreviewSqlLine(
                        lineNum = "1",
                        lineNumColor = c.lineNumbers,
                        content = buildAnnotatedString {
                            withStyle(SpanStyle(color = c.comment)) { append("-- Live SQL preview") }
                        },
                    )
                    PreviewSqlLine(
                        lineNum = "2",
                        lineNumColor = c.lineNumbers,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(c.currentLine),
                        content = buildAnnotatedString {
                            withStyle(SpanStyle(color = c.keyword, fontWeight = FontWeight.Medium)) { append("SELECT ") }
                            withStyle(SpanStyle(color = c.function)) { append("COUNT") }
                            withStyle(SpanStyle(color = c.punctuation)) { append("(") }
                            withStyle(SpanStyle(color = c.operator)) { append("*") }
                            withStyle(SpanStyle(color = c.punctuation)) { append(") ") }
                            withStyle(SpanStyle(color = c.keyword, fontWeight = FontWeight.Medium)) { append("FROM ") }
                            withStyle(SpanStyle(color = c.editorForeground)) { append("users ") }
                            withStyle(SpanStyle(color = c.keyword, fontWeight = FontWeight.Medium)) { append("WHERE ") }
                            withStyle(SpanStyle(color = c.editorForeground)) { append("tag ") }
                            withStyle(SpanStyle(color = c.operator)) { append("= ") }
                            withStyle(SpanStyle(color = c.string)) { append("'vip'") }
                            withStyle(SpanStyle(color = c.punctuation)) { append(";") }
                        },
                    )
                }

                // Mini Data Browser + ERD + Feedback
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.small)
                            .border(1.dp, c.entityBorder.copy(alpha = 0.5f), MaterialTheme.shapes.small),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(c.tableHeader)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Text("id", style = MaterialTheme.typography.labelSmall, color = c.onSurface, modifier = Modifier.weight(0.5f))
                            Text("name", style = MaterialTheme.typography.labelSmall, color = c.onSurface, modifier = Modifier.weight(1f))
                            Text("note", style = MaterialTheme.typography.labelSmall, color = c.onSurface, modifier = Modifier.weight(1f))
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(c.tableRow)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Text("1", style = MaterialTheme.typography.labelSmall, color = c.number, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(0.5f))
                            Text("Alice", style = MaterialTheme.typography.labelSmall, color = c.onSurface, modifier = Modifier.weight(1f))
                            Text("NULL", style = MaterialTheme.typography.labelSmall, color = c.nullValue, fontStyle = FontStyle.Italic, modifier = Modifier.weight(1f))
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FeedbackDot(c.success, "OK", c.onSurface)
                        FeedbackDot(c.warning, "Warn", c.onSurface)
                        FeedbackDot(c.error, "Err", c.onSurface)
                        Spacer(Modifier.weight(1f))
                        Surface(shape = CircleShape, color = c.button) {
                            Text(
                                text = "Run",
                                style = MaterialTheme.typography.labelSmall,
                                color = c.onButton,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewSqlLine(
    lineNum: String,
    lineNumColor: Color,
    content: androidx.compose.ui.text.AnnotatedString,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = lineNum,
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            color = lineNumColor,
        )
        Text(
            text = content,
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
        )
    }
}

@Composable
private fun FeedbackDot(color: Color, label: String, textColor: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color),
        )
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = textColor)
    }
}
