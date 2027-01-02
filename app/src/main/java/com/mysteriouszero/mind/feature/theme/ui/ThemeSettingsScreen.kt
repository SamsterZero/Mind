package com.mysteriouszero.mind.feature.theme.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import com.mysteriouszero.mind.core.designsystem.MindCompactTextField
import com.mysteriouszero.mind.core.designsystem.MindSegmentedPillSelector
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.mysteriouszero.mind.core.designsystem.LiquidGlassTopAppBar
import com.mysteriouszero.mind.core.designsystem.liquidGlassBackdropSource
import com.mysteriouszero.mind.core.designsystem.rememberLiquidGlassBackdropState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.mysteriouszero.mind.core.designsystem.LocalMindColors
import com.mysteriouszero.mind.editor.language.api.LexerLineState
import com.mysteriouszero.mind.feature.editor.language.SqlBeautifyOptions
import com.mysteriouszero.mind.feature.editor.language.SqlKeywordCasing
import com.mysteriouszero.mind.feature.editor.language.SqlLanguageIntelligence
import com.mysteriouszero.mind.feature.editor.language.SqlLexer
import com.mysteriouszero.mind.feature.editor.language.SqlUglifyOptions
import com.mysteriouszero.mind.core.designsystem.toSqlSyntaxPalette
import com.mysteriouszero.mind.feature.theme.engine.ThemeResolver
import com.mysteriouszero.mind.feature.theme.model.AppearanceMode
import com.mysteriouszero.mind.feature.theme.model.ThemePreset
import com.mysteriouszero.mind.feature.theme.model.ThemeSelectionState
import com.mysteriouszero.mind.feature.theme.presets.BundledThemePresets

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThemeSettingsScreen(
    presets: List<ThemePreset>,
    selection: ThemeSelectionState,
    onSelectAppearanceMode: (AppearanceMode) -> Unit,
    onSelectPreset: (String) -> Unit,
    onOpenThemeManager: () -> Unit,
    onBack: () -> Unit,
    beautifyOptions: SqlBeautifyOptions = SqlBeautifyOptions(),
    uglifyOptions: SqlUglifyOptions = SqlUglifyOptions(),
    onUpdateBeautifyOptions: (SqlBeautifyOptions) -> Unit = {},
    onUpdateUglifyOptions: (SqlUglifyOptions) -> Unit = {},
    confirmDestructiveQueries: Boolean = true,
    onUpdateConfirmDestructiveQueries: (Boolean) -> Unit = {},
) {
    val systemDark = isSystemInDarkTheme()
    val activePreset = presets.firstOrNull { it.id == selection.selectedPresetId }
        ?: BundledThemePresets.defaultPreset
    val resolved = ThemeResolver.resolve(
        preset = activePreset,
        mode = selection.appearanceMode,
        systemIsDark = systemDark,
        fallbackPreset = BundledThemePresets.defaultPreset,
    )
    var dropdownExpanded by remember { mutableStateOf(false) }

    val backdropState = rememberLiquidGlassBackdropState()

    Scaffold(
        contentWindowInsets = ScaffoldDefaults.contentWindowInsets.exclude(WindowInsets.navigationBars),
        topBar = {
            LiquidGlassTopAppBar(
                backdropState = backdropState,
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .liquidGlassBackdropSource(backdropState)
                .padding(bottom = padding.calculateBottomPadding())
                .verticalScroll(rememberScrollState())
                .padding(
                    start = 16.dp,
                    end = 16.dp,
                    top = padding.calculateTopPadding() + 12.dp,
                    bottom = 12.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = "Appearance",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Appearance Mode",
                    style = MaterialTheme.typography.labelLarge,
                )
                MindSegmentedPillSelector(
                    options = AppearanceMode.entries,
                    selectedOption = selection.appearanceMode,
                    onSelectOption = onSelectAppearanceMode,
                    labelFor = { it.label },
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Live Preview",
                    style = MaterialTheme.typography.labelLarge,
                )
                ThemePreviewCard(resolvedTheme = resolved)
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Theme Preset",
                    style = MaterialTheme.typography.labelLarge,
                )
                ExposedDropdownMenuBox(
                    expanded = dropdownExpanded,
                    onExpandedChange = { dropdownExpanded = it },
                ) {
                    MindCompactTextField(
                        value = activePreset.name,
                        onValueChange = {},
                        readOnly = true,
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = dropdownExpanded) },
                        modifier = Modifier.fillMaxWidth(),
                        fieldModifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
                    )
                    DropdownMenu(
                        expanded = dropdownExpanded,
                        onDismissRequest = { dropdownExpanded = false },
                    ) {
                        val context = LocalContext.current
                        presets.forEach { preset ->
                            val dots = resolvePresetSwatchDots(preset, resolved.isDark, context)
                            DropdownMenuItem(
                                text = {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        if (dots != null) {
                                            Box(
                                                modifier = Modifier
                                                    .size(12.dp)
                                                    .clip(CircleShape)
                                                    .background(dots.second),
                                            )
                                        }
                                        Column {
                                            Text(preset.name, style = MaterialTheme.typography.bodyMedium)
                                            val tag = buildList {
                                                if (preset.hasLight) add("Light")
                                                if (preset.hasDark) add("Dark")
                                                if (!preset.isBuiltIn) add("Custom")
                                            }.joinToString(" • ")
                                            Text(
                                                tag,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                },
                                onClick = {
                                    onSelectPreset(preset.id)
                                    dropdownExpanded = false
                                },
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Start,
            ) {
                TextButton(onClick = onOpenThemeManager) {
                    Icon(Icons.Rounded.Palette, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(8.dp))
                    Text("Manage Themes")
                }
            }

            HorizontalDivider()

            Text(
                text = "Execution",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )

            SettingSwitchRow(
                title = "Confirm destructive queries",
                subtitle = "Prompt before DROP, TRUNCATE, or UPDATE/DELETE without WHERE",
                checked = confirmDestructiveQueries,
                onCheckedChange = onUpdateConfirmDestructiveQueries,
            )

            HorizontalDivider()

            Text(
                text = "SQL Formatting",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Keyword casing",
                    style = MaterialTheme.typography.labelLarge,
                )
                MindSegmentedPillSelector(
                    options = SqlKeywordCasing.entries,
                    selectedOption = beautifyOptions.keywordCasing,
                    onSelectOption = { casing ->
                        onUpdateBeautifyOptions(beautifyOptions.copy(keywordCasing = casing))
                    },
                    labelFor = { casing ->
                        when (casing) {
                            SqlKeywordCasing.UPPERCASE -> "UPPER"
                            SqlKeywordCasing.LOWERCASE -> "lower"
                            SqlKeywordCasing.PRESERVE -> "As typed"
                        }
                    },
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Indent width",
                    style = MaterialTheme.typography.labelLarge,
                )
                MindSegmentedPillSelector(
                    options = listOf(2, 4),
                    selectedOption = beautifyOptions.tabSize,
                    onSelectOption = { spaces ->
                        onUpdateBeautifyOptions(beautifyOptions.copy(tabSize = spaces))
                    },
                    labelFor = { "$it spaces" },
                )
            }

            SettingSwitchRow(
                title = "Break major clauses onto new lines",
                checked = beautifyOptions.breakMajorClauses,
                onCheckedChange = { checked ->
                    onUpdateBeautifyOptions(beautifyOptions.copy(breakMajorClauses = checked))
                },
            )
            SettingSwitchRow(
                title = "Leading commas",
                checked = beautifyOptions.breakBeforeComma,
                onCheckedChange = { checked ->
                    onUpdateBeautifyOptions(beautifyOptions.copy(breakBeforeComma = checked))
                },
            )

            Text(
                text = "Minify",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            SettingSwitchRow(
                title = "Preserve SQL comments when minifying",
                checked = uglifyOptions.preserveComments,
                onCheckedChange = { checked ->
                    onUpdateUglifyOptions(uglifyOptions.copy(preserveComments = checked))
                },
            )

            val formatter = remember { SqlLanguageIntelligence() }
            val formattedSample = remember(beautifyOptions) {
                formatter.beautify(
                    "-- Active user emails\nSelect id, name, email, COALESCE(note, 'a, b -- c') From users Where active = 1 Order By name;",
                    beautifyOptions,
                )
            }
            val mindColors = LocalMindColors.current
            val palette = remember(mindColors) { mindColors.toSqlSyntaxPalette() }
            val highlightedSample = remember(formattedSample, palette, mindColors.editorForeground) {
                buildAnnotatedString {
                    append(formattedSample)
                    var lineState = LexerLineState.NORMAL
                    var lineStart = 0
                    for (line in formattedSample.split('\n')) {
                        val lexed = SqlLexer.lexLine(line, lineState)
                        for (tok in lexed.tokens) {
                            addStyle(
                                SpanStyle(color = palette.colorFor(tok.type, mindColors.editorForeground)),
                                lineStart + tok.start,
                                lineStart + tok.end,
                            )
                        }
                        lineState = lexed.endState
                        lineStart += line.length + 1
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Preview",
                    style = MaterialTheme.typography.labelLarge,
                )
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = mindColors.editorBackground,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = highlightedSample,
                        softWrap = false,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = mindColors.editorForeground,
                        modifier = Modifier
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    )
                }
            }

            Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    subtitle: String? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            )
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
        )
    }
}
