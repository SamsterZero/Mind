package com.mysteriouszero.mind.feature.theme.repository

import com.mysteriouszero.mind.feature.database.domain.JsonCodec
import com.mysteriouszero.mind.feature.theme.engine.ThemeValidator
import com.mysteriouszero.mind.feature.theme.model.ThemeColorToken
import com.mysteriouszero.mind.feature.theme.model.ThemeColors
import com.mysteriouszero.mind.feature.theme.model.ThemePreset
import com.mysteriouszero.mind.feature.theme.model.ThemeVariant

/**
 * Versioned JSON serializer/deserializer for [ThemePreset], designed for future
 * cross-platform compatibility between Android Kotlin and desktop Rust Mind.
 */
object ThemeSerializer {

    fun encode(preset: ThemePreset, pretty: Boolean = true): String {
        val root = linkedMapOf<String, Any?>(
            "schemaVersion" to preset.schemaVersion,
            "id" to preset.id,
            "name" to preset.name,
            "description" to preset.description,
            "light" to preset.light?.let { mapOf("colors" to it.colors.toHexMap()) },
            "dark" to preset.dark?.let { mapOf("colors" to it.colors.toHexMap()) },
        )
        return JsonCodec.stringify(root, pretty = pretty)
    }

    fun decode(jsonText: String, markBuiltIn: Boolean = false): Result<ThemePreset> = runCatching {
        val root = JsonCodec.parse(jsonText) as? Map<*, *>
            ?: throw IllegalArgumentException("Theme JSON root must be an object.")

        val rawVersion = root["schemaVersion"] as? Number
            ?: throw IllegalArgumentException("Missing or invalid 'schemaVersion'.")
        val versionDouble = rawVersion.toDouble()
        if (!versionDouble.isFinite() || versionDouble % 1.0 != 0.0 || versionDouble < 1.0 || versionDouble > ThemePreset.CURRENT_SCHEMA_VERSION) {
            throw IllegalArgumentException(
                "Unsupported schemaVersion $rawVersion (supported: 1..${ThemePreset.CURRENT_SCHEMA_VERSION}).",
            )
        }
        val schemaVersion = versionDouble.toInt()

        val id = (root["id"] as? String)?.trim()?.takeIf { it.isNotEmpty() }
            ?: throw IllegalArgumentException("Missing or blank 'id'.")
        val name = (root["name"] as? String)?.trim()?.takeIf { it.isNotEmpty() }
            ?: throw IllegalArgumentException("Missing or blank 'name'.")
        val description = (root["description"] as? String)?.trim()?.takeIf { it.isNotEmpty() }

        val light = root["light"]?.let { parseVariant(it, "light") }
        val dark = root["dark"]?.let { parseVariant(it, "dark") }

        val preset = ThemePreset(
            id = id,
            name = name,
            description = description,
            schemaVersion = schemaVersion,
            light = light,
            dark = dark,
            isBuiltIn = markBuiltIn,
        )
        ThemeValidator.validate(preset).getOrThrow()
    }

    private fun parseVariant(raw: Any, variantName: String): ThemeVariant {
        val obj = raw as? Map<*, *>
            ?: throw IllegalArgumentException("Variant '$variantName' must be a JSON object.")
        val colorsMap = obj["colors"] as? Map<*, *>
            ?: throw IllegalArgumentException("Variant '$variantName' is missing 'colors' object.")

        val parsed = HashMap<ThemeColorToken, Long>(ThemeColorToken.entries.size)
        for (token in ThemeColorToken.entries) {
            val rawHex = colorsMap[token.key] as? String
                ?: throw IllegalArgumentException(
                    "Variant '$variantName' is missing required color '${token.key}'.",
                )
            val argb = ThemeColors.parseHexColor(rawHex)
                ?: throw IllegalArgumentException(
                    "Invalid hex color '$rawHex' for '${token.key}' in variant '$variantName'.",
                )
            parsed[token] = argb
        }

        return ThemeVariant(
            colors = ThemeColors(
                background = parsed.getValue(ThemeColorToken.BACKGROUND),
                surface = parsed.getValue(ThemeColorToken.SURFACE),
                primary = parsed.getValue(ThemeColorToken.PRIMARY),
                secondary = parsed.getValue(ThemeColorToken.SECONDARY),
                accent = parsed.getValue(ThemeColorToken.ACCENT),
                onBackground = parsed.getValue(ThemeColorToken.ON_BACKGROUND),
                onSurface = parsed.getValue(ThemeColorToken.ON_SURFACE),
                outline = parsed.getValue(ThemeColorToken.OUTLINE),
                toolbar = parsed.getValue(ThemeColorToken.TOOLBAR),
                sidebar = parsed.getValue(ThemeColorToken.SIDEBAR),
                navigationSelected = parsed.getValue(ThemeColorToken.NAVIGATION_SELECTED),
                card = parsed.getValue(ThemeColorToken.CARD),
                dialog = parsed.getValue(ThemeColorToken.DIALOG),
                button = parsed.getValue(ThemeColorToken.BUTTON),
                onButton = parsed.getValue(ThemeColorToken.ON_BUTTON),
                editorBackground = parsed.getValue(ThemeColorToken.EDITOR_BACKGROUND),
                editorForeground = parsed.getValue(ThemeColorToken.EDITOR_FOREGROUND),
                cursor = parsed.getValue(ThemeColorToken.CURSOR),
                selection = parsed.getValue(ThemeColorToken.SELECTION),
                currentLine = parsed.getValue(ThemeColorToken.CURRENT_LINE),
                lineNumbers = parsed.getValue(ThemeColorToken.LINE_NUMBERS),
                keyword = parsed.getValue(ThemeColorToken.KEYWORD),
                string = parsed.getValue(ThemeColorToken.STRING),
                number = parsed.getValue(ThemeColorToken.NUMBER),
                comment = parsed.getValue(ThemeColorToken.COMMENT),
                function = parsed.getValue(ThemeColorToken.FUNCTION),
                type = parsed.getValue(ThemeColorToken.TYPE),
                operator = parsed.getValue(ThemeColorToken.OPERATOR),
                parameter = parsed.getValue(ThemeColorToken.PARAMETER),
                punctuation = parsed.getValue(ThemeColorToken.PUNCTUATION),
                errorDiagnostic = parsed.getValue(ThemeColorToken.ERROR_DIAGNOSTIC),
                warningDiagnostic = parsed.getValue(ThemeColorToken.WARNING_DIAGNOSTIC),
                tableHeader = parsed.getValue(ThemeColorToken.TABLE_HEADER),
                tableRow = parsed.getValue(ThemeColorToken.TABLE_ROW),
                alternateTableRow = parsed.getValue(ThemeColorToken.ALTERNATE_TABLE_ROW),
                selectedRow = parsed.getValue(ThemeColorToken.SELECTED_ROW),
                nullValue = parsed.getValue(ThemeColorToken.NULL_VALUE),
                entityBackground = parsed.getValue(ThemeColorToken.ENTITY_BACKGROUND),
                entityHeader = parsed.getValue(ThemeColorToken.ENTITY_HEADER),
                entityBorder = parsed.getValue(ThemeColorToken.ENTITY_BORDER),
                relationshipLine = parsed.getValue(ThemeColorToken.RELATIONSHIP_LINE),
                relationshipLabel = parsed.getValue(ThemeColorToken.RELATIONSHIP_LABEL),
                success = parsed.getValue(ThemeColorToken.SUCCESS),
                warning = parsed.getValue(ThemeColorToken.WARNING),
                error = parsed.getValue(ThemeColorToken.ERROR),
                information = parsed.getValue(ThemeColorToken.INFORMATION),
            ),
        )
    }
}
