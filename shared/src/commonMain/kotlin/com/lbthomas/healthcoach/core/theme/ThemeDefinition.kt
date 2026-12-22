package com.lbthomas.healthcoach.core.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

@Immutable
data class ThemeGraphTokens(
    val extendedColors: ExtendedColorScheme,
    val maintenanceReference: Color,
    val targetReference: Color,
    val bloodPressureCategories: Map<String, Color>
)

@Immutable
data class ThemeDefinition(
    val id: String,
    val displayName: String,
    val previewColor: Color,
    val lightScheme: ColorScheme,
    val darkScheme: ColorScheme,
    val lightGraph: ThemeGraphTokens,
    val darkGraph: ThemeGraphTokens
)

@Serializable
data class ThemeCatalogEntry(
    val id: String,
    val name: String,
    val previewColor: String? = null,
    val materialFile: String,
    val graphFile: String
)

internal data class ResolvedGraphSidecar(
    val json: String,
    val needsPersistence: Boolean
)

internal object ThemeDefinitionParser {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
    }

    fun parse(
        entry: ThemeCatalogEntry,
        materialJson: String,
        graphJson: String
    ): ThemeDefinition {
        require(entry.id.matches(THEME_ID_PATTERN)) { "Invalid theme ID '${entry.id}'" }
        require(entry.name.isNotBlank()) { "Theme '${entry.id}' has no display name" }

        val material = json.decodeFromString<MaterialThemeFile>(materialJson)
        val graph = json.decodeFromString<GraphThemeFile>(graphJson)
        require(graph.schemaVersion == THEME_SCHEMA_VERSION) {
            "Unsupported graph schema version ${graph.schemaVersion} for '${entry.id}'"
        }
        require(graph.id == entry.id) {
            "Graph file ID '${graph.id}' does not match theme ID '${entry.id}'"
        }

        return ThemeDefinition(
            id = entry.id,
            displayName = entry.name,
            previewColor = entry.previewColor?.let(::parseThemeColor)
                ?: parseThemeColor(material.schemes.light.primary),
            lightScheme = material.schemes.light.toColorScheme(isDark = false),
            darkScheme = material.schemes.dark.toColorScheme(isDark = true),
            lightGraph = graph.light.toThemeGraphTokens(),
            darkGraph = graph.dark.toThemeGraphTokens()
        )
    }

    fun resolveGraphSidecar(
        themeId: String,
        materialJson: String,
        graphJson: String?,
        defaultGraphJson: String
    ): ResolvedGraphSidecar {
        require(themeId.matches(THEME_ID_PATTERN)) { "Invalid theme ID '$themeId'" }

        val material = json.decodeFromString<MaterialThemeFile>(materialJson)
        val defaultElement = json.parseToJsonElement(defaultGraphJson).jsonObject
        val defaultGraph = json.decodeFromJsonElement<GraphThemeFile>(defaultElement)
        require(defaultGraph.schemaVersion == THEME_SCHEMA_VERSION) {
            "Unsupported default graph schema version ${defaultGraph.schemaVersion}"
        }
        defaultGraph.light.toThemeGraphTokens()
        defaultGraph.dark.toThemeGraphTokens()

        val fallback = defaultElement.toMutableMap().apply {
            put("id", JsonPrimitive(themeId))
            put("light", defaultElement.getValue("light").jsonObject.withMaterialReferences(material.schemes.light))
            put("dark", defaultElement.getValue("dark").jsonObject.withMaterialReferences(material.schemes.dark))
        }
        val supplied = graphJson?.let { json.parseToJsonElement(it).jsonObject } ?: JsonObject(emptyMap())
        val suppliedSchemaVersion = supplied["schemaVersion"]?.jsonPrimitive?.intOrNull
        require(suppliedSchemaVersion == null || suppliedSchemaVersion == THEME_SCHEMA_VERSION) {
            "Unsupported graph schema version $suppliedSchemaVersion for '$themeId'"
        }
        val suppliedId = supplied["id"]?.jsonPrimitive?.contentOrNull
        require(suppliedId == null || suppliedId == themeId) {
            "Graph file ID '$suppliedId' does not match theme ID '$themeId'"
        }

        val (merged, needsPersistence) = mergeGraphJson(JsonObject(fallback), supplied)
        val resolved = json.decodeFromJsonElement<GraphThemeFile>(merged)
        require(resolved.schemaVersion == THEME_SCHEMA_VERSION) {
            "Unsupported graph schema version ${resolved.schemaVersion} for '$themeId'"
        }
        require(resolved.id == themeId) { "Graph file ID '${resolved.id}' does not match theme ID '$themeId'" }
        resolved.light.toThemeGraphTokens()
        resolved.dark.toThemeGraphTokens()
        return ResolvedGraphSidecar(
            json = json.encodeToString(merged),
            needsPersistence = needsPersistence
        )
    }

    private fun JsonObject.withMaterialReferences(scheme: MaterialScheme): JsonObject =
        JsonObject(toMutableMap().apply {
            put("maintenanceReference", JsonPrimitive(scheme.outline))
            put("targetReference", JsonPrimitive(scheme.primary))
        })

    private fun mergeGraphJson(
        fallback: JsonObject,
        supplied: JsonObject
    ): Pair<JsonObject, Boolean> {
        var usedFallback = fallback.keys.any { it !in supplied }
        val merged = fallback.toMutableMap()
        supplied.forEach { (key, suppliedValue) ->
            val fallbackValue = fallback[key]
            if (fallbackValue is JsonObject && suppliedValue is JsonObject) {
                val (mergedValue, nestedFallback) = mergeGraphJson(fallbackValue, suppliedValue)
                merged[key] = mergedValue
                usedFallback = usedFallback || nestedFallback
            } else {
                merged[key] = suppliedValue
            }
        }
        return JsonObject(merged) to usedFallback
    }

    private fun MaterialScheme.toColorScheme(isDark: Boolean): ColorScheme {
        val scheme = this
        val colors = arrayOf(
            scheme.primary,
            scheme.onPrimary,
            scheme.primaryContainer,
            scheme.onPrimaryContainer,
            scheme.secondary,
            scheme.onSecondary,
            scheme.secondaryContainer,
            scheme.onSecondaryContainer,
            scheme.tertiary,
            scheme.onTertiary,
            scheme.tertiaryContainer,
            scheme.onTertiaryContainer,
            scheme.error,
            scheme.onError,
            scheme.errorContainer,
            scheme.onErrorContainer,
            scheme.background,
            scheme.onBackground,
            scheme.surface,
            scheme.onSurface,
            scheme.surfaceVariant,
            scheme.onSurfaceVariant,
            scheme.outline,
            scheme.outlineVariant,
            scheme.scrim,
            scheme.inverseSurface,
            scheme.inverseOnSurface,
            scheme.inversePrimary,
            scheme.surfaceDim,
            scheme.surfaceBright,
            scheme.surfaceContainerLowest,
            scheme.surfaceContainerLow,
            scheme.surfaceContainer,
            scheme.surfaceContainerHigh,
            scheme.surfaceContainerHighest
        ).map(::parseThemeColor)

        return if (isDark) {
            darkColorScheme(
                primary = colors[0],
                onPrimary = colors[1],
                primaryContainer = colors[2],
                onPrimaryContainer = colors[3],
                secondary = colors[4],
                onSecondary = colors[5],
                secondaryContainer = colors[6],
                onSecondaryContainer = colors[7],
                tertiary = colors[8],
                onTertiary = colors[9],
                tertiaryContainer = colors[10],
                onTertiaryContainer = colors[11],
                error = colors[12],
                onError = colors[13],
                errorContainer = colors[14],
                onErrorContainer = colors[15],
                background = colors[16],
                onBackground = colors[17],
                surface = colors[18],
                onSurface = colors[19],
                surfaceVariant = colors[20],
                onSurfaceVariant = colors[21],
                outline = colors[22],
                outlineVariant = colors[23],
                scrim = colors[24],
                inverseSurface = colors[25],
                inverseOnSurface = colors[26],
                inversePrimary = colors[27],
                surfaceDim = colors[28],
                surfaceBright = colors[29],
                surfaceContainerLowest = colors[30],
                surfaceContainerLow = colors[31],
                surfaceContainer = colors[32],
                surfaceContainerHigh = colors[33],
                surfaceContainerHighest = colors[34]
            )
        } else {
            lightColorScheme(
                primary = colors[0],
                onPrimary = colors[1],
                primaryContainer = colors[2],
                onPrimaryContainer = colors[3],
                secondary = colors[4],
                onSecondary = colors[5],
                secondaryContainer = colors[6],
                onSecondaryContainer = colors[7],
                tertiary = colors[8],
                onTertiary = colors[9],
                tertiaryContainer = colors[10],
                onTertiaryContainer = colors[11],
                error = colors[12],
                onError = colors[13],
                errorContainer = colors[14],
                onErrorContainer = colors[15],
                background = colors[16],
                onBackground = colors[17],
                surface = colors[18],
                onSurface = colors[19],
                surfaceVariant = colors[20],
                onSurfaceVariant = colors[21],
                outline = colors[22],
                outlineVariant = colors[23],
                scrim = colors[24],
                inverseSurface = colors[25],
                inverseOnSurface = colors[26],
                inversePrimary = colors[27],
                surfaceDim = colors[28],
                surfaceBright = colors[29],
                surfaceContainerLowest = colors[30],
                surfaceContainerLow = colors[31],
                surfaceContainer = colors[32],
                surfaceContainerHigh = colors[33],
                surfaceContainerHighest = colors[34]
            )
        }
    }

    private fun GraphScheme.toThemeGraphTokens(): ThemeGraphTokens {
        require(bloodPressureCategories.keys == BLOOD_PRESSURE_CATEGORY_IDS) {
            "Graph colors must define every blood-pressure category"
        }
        return ThemeGraphTokens(
            extendedColors = ExtendedColorScheme(
                graphWeight = graphWeight.toColorFamily(),
                graphSystolic = graphSystolic.toColorFamily(),
                graphDiastolic = graphDiastolic.toColorFamily(),
                graphPulse = graphPulse.toColorFamily(),
                graphCalories = graphCalories.toColorFamily(),
                weightIncrease = weightIncrease.toColorFamily(),
                weightDecrease = weightDecrease.toColorFamily(),
                weightNoChange = weightNoChange.toColorFamily()
            ),
            maintenanceReference = parseThemeColor(maintenanceReference),
            targetReference = parseThemeColor(targetReference),
            bloodPressureCategories = bloodPressureCategories.mapValues { (_, value) -> parseThemeColor(value) }
        )
    }

    private fun ColorFamilyJson.toColorFamily() = ColorFamily(
        color = parseThemeColor(color),
        onColor = parseThemeColor(onColor),
        colorContainer = parseThemeColor(colorContainer),
        onColorContainer = parseThemeColor(onColorContainer)
    )

    private fun parseThemeColor(hex: String): Color {
        require(hex.matches(HEX_COLOR_PATTERN)) { "Invalid theme color '$hex'; expected #RRGGBB" }
        return Color((OPAQUE_ALPHA or hex.substring(1).toLong(16)).toInt())
    }

    private const val THEME_SCHEMA_VERSION = 1
    private const val OPAQUE_ALPHA = 0xFF000000L
    private val THEME_ID_PATTERN = Regex("[A-Za-z0-9._-]+")
    private val HEX_COLOR_PATTERN = Regex("#[0-9A-Fa-f]{6}")
    private val BLOOD_PRESSURE_CATEGORY_IDS = setOf(
        "NORMAL",
        "ELEVATED",
        "STAGE_1_HYPERTENSION",
        "STAGE_2_HYPERTENSION",
        "HYPERTENSIVE_CRISIS"
    )
}

@Serializable
private data class MaterialThemeFile(
    val schemes: MaterialSchemes
)

@Serializable
private data class MaterialSchemes(
    val light: MaterialScheme,
    val dark: MaterialScheme
)

@Serializable
private data class MaterialScheme(
    val primary: String,
    val onPrimary: String,
    val primaryContainer: String,
    val onPrimaryContainer: String,
    val secondary: String,
    val onSecondary: String,
    val secondaryContainer: String,
    val onSecondaryContainer: String,
    val tertiary: String,
    val onTertiary: String,
    val tertiaryContainer: String,
    val onTertiaryContainer: String,
    val error: String,
    val onError: String,
    val errorContainer: String,
    val onErrorContainer: String,
    val background: String,
    val onBackground: String,
    val surface: String,
    val onSurface: String,
    val surfaceVariant: String,
    val onSurfaceVariant: String,
    val outline: String,
    val outlineVariant: String,
    val scrim: String,
    val inverseSurface: String,
    val inverseOnSurface: String,
    val inversePrimary: String,
    val surfaceDim: String,
    val surfaceBright: String,
    val surfaceContainerLowest: String,
    val surfaceContainerLow: String,
    val surfaceContainer: String,
    val surfaceContainerHigh: String,
    val surfaceContainerHighest: String
)

@Serializable
private data class GraphThemeFile(
    val schemaVersion: Int,
    val id: String,
    val light: GraphScheme,
    val dark: GraphScheme
)

@Serializable
private data class GraphScheme(
    val graphWeight: ColorFamilyJson,
    val graphSystolic: ColorFamilyJson,
    val graphDiastolic: ColorFamilyJson,
    val graphPulse: ColorFamilyJson,
    val graphCalories: ColorFamilyJson,
    val weightIncrease: ColorFamilyJson,
    val weightDecrease: ColorFamilyJson,
    val weightNoChange: ColorFamilyJson,
    val maintenanceReference: String,
    val targetReference: String,
    val bloodPressureCategories: Map<String, String>
)

@Serializable
private data class ColorFamilyJson(
    val color: String,
    val onColor: String,
    val colorContainer: String,
    val onColorContainer: String
)