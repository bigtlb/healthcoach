package com.lbthomas.healthcoach.core.theme

import androidx.compose.runtime.staticCompositionLocalOf
import co.touchlab.kermit.Logger
import healthcoach.shared.generated.resources.Res
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json

private const val THEME_RESOURCE_DIRECTORY = "files/themes"
private const val THEME_CATALOG_FILE = "catalog.json"
private const val THEME_CATALOG_SCHEMA_VERSION = 1

@Serializable
private data class ThemeCatalogManifest(
    val schemaVersion: Int,
    val themes: List<ThemeCatalogEntry>
)

private val themeCatalogJson = Json {
    ignoreUnknownKeys = true
}

expect suspend fun loadLocalThemeDefinitions(defaultGraphJson: String): List<ThemeDefinition>

val LocalThemeCatalog = staticCompositionLocalOf<List<ThemeDefinition>> { emptyList() }

fun List<ThemeDefinition>.resolveTheme(themeId: String): ThemeDefinition? =
    firstOrNull { it.id == themeId }
        ?: firstOrNull { it.id == AppTheme.DEFAULT }
        ?: firstOrNull()

suspend fun loadPackagedThemeDefinitions(): List<ThemeDefinition> {
    val manifest = parseThemeCatalogManifest(
        Res.readBytes("$THEME_RESOURCE_DIRECTORY/$THEME_CATALOG_FILE").decodeToString()
    )
    return manifest.map { entry ->
        ThemeDefinitionParser.parse(
            entry = entry,
            materialJson = Res.readBytes("$THEME_RESOURCE_DIRECTORY/${entry.materialFile}").decodeToString(),
            graphJson = Res.readBytes("$THEME_RESOURCE_DIRECTORY/${entry.graphFile}").decodeToString()
        )
    }
}

suspend fun loadAvailableThemeDefinitions(): List<ThemeDefinition> {
    val packaged = loadPackagedThemeDefinitions()
    val defaultGraphJson = Res.readBytes("$THEME_RESOURCE_DIRECTORY/default.graph.json").decodeToString()
    val local = runCatching { loadLocalThemeDefinitions(defaultGraphJson) }
        .onFailure { Logger.w("Failed to load local themes: ${it.message}") }
        .getOrDefault(emptyList())
    return mergeThemeDefinitions(packaged, local)
}

internal fun parseThemeCatalogManifest(jsonText: String): List<ThemeCatalogEntry> {
    val manifest = themeCatalogJson.decodeFromString<ThemeCatalogManifest>(jsonText)
    require(manifest.schemaVersion == THEME_CATALOG_SCHEMA_VERSION) {
        "Unsupported theme catalog schema version ${manifest.schemaVersion}"
    }
    require(manifest.themes.map { it.id }.distinct().size == manifest.themes.size) {
        "Theme catalog contains duplicate IDs"
    }
    manifest.themes.forEach { entry ->
        require(entry.id.matches(Regex("[A-Za-z0-9._-]+"))) { "Invalid theme ID '${entry.id}'" }
        require(entry.name.isNotBlank()) { "Theme '${entry.id}' has no display name" }
        require(entry.materialFile.isNotBlank() && entry.graphFile.isNotBlank()) {
            "Theme '${entry.id}' must define both JSON files"
        }
    }
    return manifest.themes
}

internal fun mergeThemeDefinitions(
    packaged: List<ThemeDefinition>,
    local: List<ThemeDefinition>
): List<ThemeDefinition> {
    val merged = linkedMapOf<String, ThemeDefinition>()
    packaged.forEach { merged[it.id] = it }
    local.forEach { merged[it.id] = it }
    return merged.values.toList()
}