package com.mysteriouszero.mind.feature.theme.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import com.mysteriouszero.mind.feature.theme.model.ThemeColorCategory

@Composable
fun ThemeSectionPreview(
    category: ThemeColorCategory,
    resolvedTheme: ResolvedTheme,
    modifier: Modifier = Modifier,
) {
    MindTheme(resolvedTheme = resolvedTheme) {
        val c = LocalMindColors.current
        Surface(
            modifier = modifier
                .fillMaxWidth()
                .border(1.dp, c.outline.copy(alpha = 0.45f), MaterialTheme.shapes.small),
            shape = MaterialTheme.shapes.small,
            color = c.background,
        ) {
            when (category) {
                ThemeColorCategory.APPLICATION -> {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "App Background & Surface",
                            style = MaterialTheme.typography.labelMedium,
                            color = c.onBackground,
                        )
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = c.surface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, c.outline.copy(alpha = 0.5f), MaterialTheme.shapes.small),
                        ) {
                            Row(
                                modifier = Modifier.padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = "Surface text",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = c.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                                FeedbackDot(c.primary, "Primary", c.onSurface)
                                FeedbackDot(c.secondary, "Sec", c.onSurface)
                                FeedbackDot(c.accent, "Acc", c.onSurface)
                            }
                        }
                    }
                }
                ThemeColorCategory.NAVIGATION -> {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        // Mobile Top App Bar with DB Pill + Action
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(c.toolbar)
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Surface(shape = CircleShape, color = c.navigationSelected) {
                                Text(
                                    text = "mindtest",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = c.onSurface,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                )
                            }
                            Surface(shape = CircleShape, color = c.button) {
                                Text(
                                    text = "Run",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = c.onButton,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
                                )
                            }
                        }
                        // Mobile Query Tab Strip
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(c.surface)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(MaterialTheme.shapes.extraSmall)
                                    .background(c.navigationSelected)
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                            ) {
                                Text("Query1", fontSize = 10.sp, color = c.onSurface, fontWeight = FontWeight.Medium)
                            }
                            Text("Query2", fontSize = 10.sp, color = c.onSurface.copy(alpha = 0.7f))
                        }
                        // Mobile Sheet / Card + Dialog
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(8.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = c.card,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    text = "Sheet / Card",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = c.onSurface,
                                    modifier = Modifier.padding(8.dp),
                                )
                            }
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = c.dialog,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    text = "Dialog",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = c.onSurface,
                                    modifier = Modifier.padding(8.dp),
                                )
                            }
                        }
                    }
                }
                ThemeColorCategory.SQL_EDITOR -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(c.editorBackground)
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        PreviewSqlLine(
                            lineNum = "1",
                            lineNumColor = c.lineNumbers,
                            content = buildAnnotatedString {
                                withStyle(SpanStyle(color = c.comment)) { append("-- Comment & diagnostics") }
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
                                withStyle(SpanStyle(color = c.type, background = c.selection)) { append("users") }
                                withStyle(SpanStyle(color = c.editorForeground)) { append(" ") }
                                withStyle(SpanStyle(color = c.keyword, fontWeight = FontWeight.Medium)) { append("WHERE ") }
                                withStyle(SpanStyle(color = c.editorForeground)) { append("id ") }
                                withStyle(SpanStyle(color = c.operator)) { append("= ") }
                                withStyle(SpanStyle(color = c.parameter)) { append(":id") }
                                withStyle(SpanStyle(color = c.punctuation)) { append(" ") }
                                withStyle(SpanStyle(color = c.keyword, fontWeight = FontWeight.Medium)) { append("AND ") }
                                withStyle(SpanStyle(color = c.number)) { append("1") }
                                withStyle(SpanStyle(color = c.operator)) { append("=") }
                                withStyle(SpanStyle(color = c.string)) { append("'ok'") }
                            },
                        )
                        Row(
                            modifier = Modifier.padding(top = 3.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(modifier = Modifier.size(width = 2.dp, height = 12.dp).background(c.cursor))
                            Text("Cursor", fontSize = 10.sp, color = c.editorForeground)
                            FeedbackDot(c.errorDiagnostic, "Error", c.editorForeground)
                            FeedbackDot(c.warningDiagnostic, "Warning", c.editorForeground)
                        }
                    }
                }
                ThemeColorCategory.DATA_BROWSER -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(8.dp)
                            .clip(MaterialTheme.shapes.small)
                            .border(1.dp, c.outline.copy(alpha = 0.4f), MaterialTheme.shapes.small),
                    ) {
                        PreviewTableRow(c.tableHeader, "id", c.onSurface, "name", c.onSurface, "note", c.onSurface)
                        PreviewTableRow(c.tableRow, "1", c.number, "Alice", c.onSurface, "NULL", c.nullValue, c3Italic = true)
                        PreviewTableRow(c.alternateTableRow, "2", c.number, "Bob", c.onSurface, "alt", c.onSurface)
                        PreviewTableRow(c.selectedRow, "3", c.number, "Carol", c.onSurface, "selected", c.onSurface)
                    }
                }
                ThemeColorCategory.ERD -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp, horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        MiniErdEntity("users", c.entityBackground, c.entityHeader, c.entityBorder, c.onSurface)
                        Box(modifier = Modifier.width(26.dp).height(2.dp).background(c.relationshipLine))
                        Text(
                            text = "1:N",
                            fontSize = 10.sp,
                            color = c.relationshipLabel,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                        Box(modifier = Modifier.width(26.dp).height(2.dp).background(c.relationshipLine))
                        MiniErdEntity("orders", c.entityBackground, c.entityHeader, c.entityBorder, c.onSurface)
                    }
                }
                ThemeColorCategory.FEEDBACK -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FeedbackDot(c.success, "Success", c.onBackground)
                        FeedbackDot(c.warning, "Warning", c.onBackground)
                        FeedbackDot(c.error, "Error", c.onBackground)
                        FeedbackDot(c.information, "Info", c.onBackground)
                    }
                }
            }
        }
    }
}

@Composable
fun ThemePreviewCard(
    resolvedTheme: ResolvedTheme,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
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
                        .padding(horizontal = 10.dp, vertical = if (compact) 5.dp else 8.dp),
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

                // Mobile Query Tab Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(c.surface)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .clip(MaterialTheme.shapes.extraSmall)
                            .background(c.navigationSelected)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text("Query1", fontSize = 10.sp, color = c.onSurface, fontWeight = FontWeight.Medium)
                    }
                    Text("ER Diagram", fontSize = 10.sp, color = c.onSurface.copy(alpha = 0.7f))
                }

                // Mobile Full-Width SQL Editor
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(c.editorBackground)
                        .padding(if (compact) 7.dp else 10.dp),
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

                // Mini Data Browser (header, normal, alternate, selected) + Mini ERD + Feedback
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(if (compact) 8.dp else 10.dp),
                    verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.small)
                            .border(1.dp, c.outline.copy(alpha = 0.4f), MaterialTheme.shapes.small),
                    ) {
                        PreviewTableRow(
                            bg = c.tableHeader,
                            c1 = "id",
                            c1Color = c.onSurface,
                            c2 = "name",
                            c2Color = c.onSurface,
                            c3 = "note",
                            c3Color = c.onSurface,
                        )
                        PreviewTableRow(
                            bg = c.tableRow,
                            c1 = "1",
                            c1Color = c.number,
                            c2 = "Alice",
                            c2Color = c.onSurface,
                            c3 = "NULL",
                            c3Color = c.nullValue,
                            c3Italic = true,
                        )
                        PreviewTableRow(
                            bg = c.alternateTableRow,
                            c1 = "2",
                            c1Color = c.number,
                            c2 = "Bob",
                            c2Color = c.onSurface,
                            c3 = "vip",
                            c3Color = c.onSurface,
                        )
                        PreviewTableRow(
                            bg = c.selectedRow,
                            c1 = "3",
                            c1Color = c.number,
                            c2 = "Carol",
                            c2Color = c.onSurface,
                            c3 = "active",
                            c3Color = c.onSurface,
                        )
                    }

                    // Mini ERD
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        MiniErdEntity(
                            name = "users",
                            bg = c.entityBackground,
                            headerBg = c.entityHeader,
                            borderColor = c.entityBorder,
                            textColor = c.onSurface,
                        )
                        Box(
                            modifier = Modifier
                                .width(22.dp)
                                .height(2.dp)
                                .background(c.relationshipLine),
                        )
                        Text(
                            text = "1:N",
                            fontSize = 10.sp,
                            color = c.relationshipLabel,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                        Box(
                            modifier = Modifier
                                .width(22.dp)
                                .height(2.dp)
                                .background(c.relationshipLine),
                        )
                        MiniErdEntity(
                            name = "orders",
                            bg = c.entityBackground,
                            headerBg = c.entityHeader,
                            borderColor = c.entityBorder,
                            textColor = c.onSurface,
                        )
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
private fun PreviewTableRow(
    bg: Color,
    c1: String,
    c1Color: Color,
    c2: String,
    c2Color: Color,
    c3: String,
    c3Color: Color,
    c3Italic: Boolean = false,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(c1, style = MaterialTheme.typography.labelSmall, color = c1Color, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(0.45f))
        Text(c2, style = MaterialTheme.typography.labelSmall, color = c2Color, modifier = Modifier.weight(1f))
        Text(
            c3,
            style = MaterialTheme.typography.labelSmall,
            color = c3Color,
            fontStyle = if (c3Italic) FontStyle.Italic else FontStyle.Normal,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun MiniErdEntity(
    name: String,
    bg: Color,
    headerBg: Color,
    borderColor: Color,
    textColor: Color,
) {
    Column(
        modifier = Modifier
            .clip(MaterialTheme.shapes.extraSmall)
            .background(bg)
            .border(1.dp, borderColor, MaterialTheme.shapes.extraSmall),
    ) {
        Box(
            modifier = Modifier
                .background(headerBg)
                .padding(horizontal = 8.dp, vertical = 2.dp),
        ) {
            Text(
                text = name,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                color = textColor,
            )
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
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = lineNum,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            color = lineNumColor,
            modifier = Modifier.padding(end = 8.dp),
        )
        Text(
            text = content,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
        )
    }
}

@Composable
private fun FeedbackDot(
    dotColor: Color,
    label: String,
    textColor: Color,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = textColor,
        )
    }
}
