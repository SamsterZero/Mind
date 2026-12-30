package com.mysteriouszero.mind.feature.theme.model

enum class AppearanceMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark"),
}

enum class ThemeColorCategory(val label: String) {
    APPLICATION("Application"),
    NAVIGATION("Navigation & Components"),
    SQL_EDITOR("SQL Editor"),
    DATA_BROWSER("Data Browser"),
    ERD("ER Diagram"),
    FEEDBACK("Feedback"),
}

enum class ThemeColorToken(
    val key: String,
    val label: String,
    val category: ThemeColorCategory,
) {
    // Application
    BACKGROUND("background", "Background", ThemeColorCategory.APPLICATION),
    SURFACE("surface", "Surface", ThemeColorCategory.APPLICATION),
    PRIMARY("primary", "Primary", ThemeColorCategory.APPLICATION),
    SECONDARY("secondary", "Secondary", ThemeColorCategory.APPLICATION),
    ACCENT("accent", "Accent", ThemeColorCategory.APPLICATION),
    ON_BACKGROUND("onBackground", "On Background", ThemeColorCategory.APPLICATION),
    ON_SURFACE("onSurface", "On Surface", ThemeColorCategory.APPLICATION),
    OUTLINE("outline", "Outline", ThemeColorCategory.APPLICATION),

    // Navigation & Components
    TOOLBAR("toolbar", "Toolbar", ThemeColorCategory.NAVIGATION),
    SIDEBAR("sidebar", "Sidebar", ThemeColorCategory.NAVIGATION),
    NAVIGATION_SELECTED("navigationSelected", "Navigation Selected", ThemeColorCategory.NAVIGATION),
    CARD("card", "Card", ThemeColorCategory.NAVIGATION),
    DIALOG("dialog", "Dialog", ThemeColorCategory.NAVIGATION),
    BUTTON("button", "Button", ThemeColorCategory.NAVIGATION),
    ON_BUTTON("onButton", "On Button", ThemeColorCategory.NAVIGATION),

    // SQL Editor
    EDITOR_BACKGROUND("editorBackground", "Editor Background", ThemeColorCategory.SQL_EDITOR),
    EDITOR_FOREGROUND("editorForeground", "Editor Foreground", ThemeColorCategory.SQL_EDITOR),
    CURSOR("cursor", "Cursor", ThemeColorCategory.SQL_EDITOR),
    SELECTION("selection", "Selection", ThemeColorCategory.SQL_EDITOR),
    CURRENT_LINE("currentLine", "Current Line", ThemeColorCategory.SQL_EDITOR),
    LINE_NUMBERS("lineNumbers", "Line Numbers", ThemeColorCategory.SQL_EDITOR),
    KEYWORD("keyword", "Keywords", ThemeColorCategory.SQL_EDITOR),
    STRING("string", "Strings", ThemeColorCategory.SQL_EDITOR),
    NUMBER("number", "Numbers", ThemeColorCategory.SQL_EDITOR),
    COMMENT("comment", "Comments", ThemeColorCategory.SQL_EDITOR),
    FUNCTION("function", "Functions", ThemeColorCategory.SQL_EDITOR),
    TYPE("type", "Types", ThemeColorCategory.SQL_EDITOR),
    OPERATOR("operator", "Operators", ThemeColorCategory.SQL_EDITOR),
    PARAMETER("parameter", "Parameters", ThemeColorCategory.SQL_EDITOR),
    PUNCTUATION("punctuation", "Punctuation", ThemeColorCategory.SQL_EDITOR),
    ERROR_DIAGNOSTIC("errorDiagnostic", "Error Diagnostics", ThemeColorCategory.SQL_EDITOR),
    WARNING_DIAGNOSTIC("warningDiagnostic", "Warning Diagnostics", ThemeColorCategory.SQL_EDITOR),

    // Data Browser
    TABLE_HEADER("tableHeader", "Table Header", ThemeColorCategory.DATA_BROWSER),
    TABLE_ROW("tableRow", "Table Row", ThemeColorCategory.DATA_BROWSER),
    ALTERNATE_TABLE_ROW("alternateTableRow", "Alternate Row", ThemeColorCategory.DATA_BROWSER),
    SELECTED_ROW("selectedRow", "Selected Row", ThemeColorCategory.DATA_BROWSER),
    NULL_VALUE("nullValue", "NULL Values", ThemeColorCategory.DATA_BROWSER),

    // ERD
    ENTITY_BACKGROUND("entityBackground", "Entity Background", ThemeColorCategory.ERD),
    ENTITY_HEADER("entityHeader", "Entity Header", ThemeColorCategory.ERD),
    ENTITY_BORDER("entityBorder", "Entity Border", ThemeColorCategory.ERD),
    RELATIONSHIP_LINE("relationshipLine", "Relationship Lines", ThemeColorCategory.ERD),
    RELATIONSHIP_LABEL("relationshipLabel", "Relationship Labels", ThemeColorCategory.ERD),

    // Feedback
    SUCCESS("success", "Success", ThemeColorCategory.FEEDBACK),
    WARNING("warning", "Warning", ThemeColorCategory.FEEDBACK),
    ERROR("error", "Error", ThemeColorCategory.FEEDBACK),
    INFORMATION("information", "Information", ThemeColorCategory.FEEDBACK),
}

/**
 * Strongly typed, UI-agnostic ARGB color token model (`0xAARRGGBB` stored as `Long`).
 */
data class ThemeColors(
    // Application
    val background: Long,
    val surface: Long,
    val primary: Long,
    val secondary: Long,
    val accent: Long,
    val onBackground: Long,
    val onSurface: Long,
    val outline: Long,
    // Navigation & Components
    val toolbar: Long,
    val sidebar: Long,
    val navigationSelected: Long,
    val card: Long,
    val dialog: Long,
    val button: Long,
    val onButton: Long,
    // SQL Editor
    val editorBackground: Long,
    val editorForeground: Long,
    val cursor: Long,
    val selection: Long,
    val currentLine: Long,
    val lineNumbers: Long,
    val keyword: Long,
    val string: Long,
    val number: Long,
    val comment: Long,
    val function: Long,
    val type: Long,
    val operator: Long,
    val parameter: Long,
    val punctuation: Long,
    val errorDiagnostic: Long,
    val warningDiagnostic: Long,
    // Data Browser
    val tableHeader: Long,
    val tableRow: Long,
    val alternateTableRow: Long,
    val selectedRow: Long,
    val nullValue: Long,
    // ERD
    val entityBackground: Long,
    val entityHeader: Long,
    val entityBorder: Long,
    val relationshipLine: Long,
    val relationshipLabel: Long,
    // Feedback
    val success: Long,
    val warning: Long,
    val error: Long,
    val information: Long,
) {
    fun get(token: ThemeColorToken): Long = when (token) {
        ThemeColorToken.BACKGROUND -> background
        ThemeColorToken.SURFACE -> surface
        ThemeColorToken.PRIMARY -> primary
        ThemeColorToken.SECONDARY -> secondary
        ThemeColorToken.ACCENT -> accent
        ThemeColorToken.ON_BACKGROUND -> onBackground
        ThemeColorToken.ON_SURFACE -> onSurface
        ThemeColorToken.OUTLINE -> outline
        ThemeColorToken.TOOLBAR -> toolbar
        ThemeColorToken.SIDEBAR -> sidebar
        ThemeColorToken.NAVIGATION_SELECTED -> navigationSelected
        ThemeColorToken.CARD -> card
        ThemeColorToken.DIALOG -> dialog
        ThemeColorToken.BUTTON -> button
        ThemeColorToken.ON_BUTTON -> onButton
        ThemeColorToken.EDITOR_BACKGROUND -> editorBackground
        ThemeColorToken.EDITOR_FOREGROUND -> editorForeground
        ThemeColorToken.CURSOR -> cursor
        ThemeColorToken.SELECTION -> selection
        ThemeColorToken.CURRENT_LINE -> currentLine
        ThemeColorToken.LINE_NUMBERS -> lineNumbers
        ThemeColorToken.KEYWORD -> keyword
        ThemeColorToken.STRING -> string
        ThemeColorToken.NUMBER -> number
        ThemeColorToken.COMMENT -> comment
        ThemeColorToken.FUNCTION -> function
        ThemeColorToken.TYPE -> type
        ThemeColorToken.OPERATOR -> operator
        ThemeColorToken.PARAMETER -> parameter
        ThemeColorToken.PUNCTUATION -> punctuation
        ThemeColorToken.ERROR_DIAGNOSTIC -> errorDiagnostic
        ThemeColorToken.WARNING_DIAGNOSTIC -> warningDiagnostic
        ThemeColorToken.TABLE_HEADER -> tableHeader
        ThemeColorToken.TABLE_ROW -> tableRow
        ThemeColorToken.ALTERNATE_TABLE_ROW -> alternateTableRow
        ThemeColorToken.SELECTED_ROW -> selectedRow
        ThemeColorToken.NULL_VALUE -> nullValue
        ThemeColorToken.ENTITY_BACKGROUND -> entityBackground
        ThemeColorToken.ENTITY_HEADER -> entityHeader
        ThemeColorToken.ENTITY_BORDER -> entityBorder
        ThemeColorToken.RELATIONSHIP_LINE -> relationshipLine
        ThemeColorToken.RELATIONSHIP_LABEL -> relationshipLabel
        ThemeColorToken.SUCCESS -> success
        ThemeColorToken.WARNING -> warning
        ThemeColorToken.ERROR -> error
        ThemeColorToken.INFORMATION -> information
    }

    fun withToken(token: ThemeColorToken, argb: Long): ThemeColors = when (token) {
        ThemeColorToken.BACKGROUND -> copy(background = argb)
        ThemeColorToken.SURFACE -> copy(surface = argb)
        ThemeColorToken.PRIMARY -> copy(primary = argb)
        ThemeColorToken.SECONDARY -> copy(secondary = argb)
        ThemeColorToken.ACCENT -> copy(accent = argb)
        ThemeColorToken.ON_BACKGROUND -> copy(onBackground = argb)
        ThemeColorToken.ON_SURFACE -> copy(onSurface = argb)
        ThemeColorToken.OUTLINE -> copy(outline = argb)
        ThemeColorToken.TOOLBAR -> copy(toolbar = argb)
        ThemeColorToken.SIDEBAR -> copy(sidebar = argb)
        ThemeColorToken.NAVIGATION_SELECTED -> copy(navigationSelected = argb)
        ThemeColorToken.CARD -> copy(card = argb)
        ThemeColorToken.DIALOG -> copy(dialog = argb)
        ThemeColorToken.BUTTON -> copy(button = argb)
        ThemeColorToken.ON_BUTTON -> copy(onButton = argb)
        ThemeColorToken.EDITOR_BACKGROUND -> copy(editorBackground = argb)
        ThemeColorToken.EDITOR_FOREGROUND -> copy(editorForeground = argb)
        ThemeColorToken.CURSOR -> copy(cursor = argb)
        ThemeColorToken.SELECTION -> copy(selection = argb)
        ThemeColorToken.CURRENT_LINE -> copy(currentLine = argb)
        ThemeColorToken.LINE_NUMBERS -> copy(lineNumbers = argb)
        ThemeColorToken.KEYWORD -> copy(keyword = argb)
        ThemeColorToken.STRING -> copy(string = argb)
        ThemeColorToken.NUMBER -> copy(number = argb)
        ThemeColorToken.COMMENT -> copy(comment = argb)
        ThemeColorToken.FUNCTION -> copy(function = argb)
        ThemeColorToken.TYPE -> copy(type = argb)
        ThemeColorToken.OPERATOR -> copy(operator = argb)
        ThemeColorToken.PARAMETER -> copy(parameter = argb)
        ThemeColorToken.PUNCTUATION -> copy(punctuation = argb)
        ThemeColorToken.ERROR_DIAGNOSTIC -> copy(errorDiagnostic = argb)
        ThemeColorToken.WARNING_DIAGNOSTIC -> copy(warningDiagnostic = argb)
        ThemeColorToken.TABLE_HEADER -> copy(tableHeader = argb)
        ThemeColorToken.TABLE_ROW -> copy(tableRow = argb)
        ThemeColorToken.ALTERNATE_TABLE_ROW -> copy(alternateTableRow = argb)
        ThemeColorToken.SELECTED_ROW -> copy(selectedRow = argb)
        ThemeColorToken.NULL_VALUE -> copy(nullValue = argb)
        ThemeColorToken.ENTITY_BACKGROUND -> copy(entityBackground = argb)
        ThemeColorToken.ENTITY_HEADER -> copy(entityHeader = argb)
        ThemeColorToken.ENTITY_BORDER -> copy(entityBorder = argb)
        ThemeColorToken.RELATIONSHIP_LINE -> copy(relationshipLine = argb)
        ThemeColorToken.RELATIONSHIP_LABEL -> copy(relationshipLabel = argb)
        ThemeColorToken.SUCCESS -> copy(success = argb)
        ThemeColorToken.WARNING -> copy(warning = argb)
        ThemeColorToken.ERROR -> copy(error = argb)
        ThemeColorToken.INFORMATION -> copy(information = argb)
    }

    fun toHexMap(): Map<String, String> = ThemeColorToken.entries.associate { token ->
        token.key to formatHexColor(get(token))
    }

    companion object {
        fun formatHexColor(argb: Long): String {
            val a = (argb ushr 24) and 0xFF
            val rgb = argb and 0xFFFFFF
            return if (a == 0xFFL) {
                "#%06X".format(rgb)
            } else {
                "#%08X".format(argb and 0xFFFFFFFFL)
            }
        }

        fun parseHexColor(hex: String): Long? {
            val clean = hex.trim().removePrefix("#")
            if (!clean.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
            return when (clean.length) {
                6 -> clean.toLongOrNull(16)?.let { 0xFF000000L or it }
                8 -> clean.toLongOrNull(16)
                else -> null
            }
        }
    }
}

data class ThemeVariant(
    val colors: ThemeColors,
)

data class ThemePreset(
    val id: String,
    val name: String,
    val description: String? = null,
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val light: ThemeVariant? = null,
    val dark: ThemeVariant? = null,
    val isBuiltIn: Boolean = false,
) {
    val hasLight: Boolean get() = light != null
    val hasDark: Boolean get() = dark != null

    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
    }
}

data class ThemeSelectionState(
    val selectedPresetId: String = DEFAULT_PRESET_ID,
    val appearanceMode: AppearanceMode = AppearanceMode.SYSTEM,
) {
    companion object {
        const val DEFAULT_PRESET_ID = "adwaita"
    }
}

data class ResolvedTheme(
    val preset: ThemePreset,
    val variant: ThemeVariant,
    val isDark: Boolean,
)
