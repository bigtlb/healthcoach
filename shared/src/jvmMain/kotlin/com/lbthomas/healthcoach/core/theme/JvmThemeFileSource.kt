package com.lbthomas.healthcoach.core.theme

import co.touchlab.kermit.Logger
import com.lbthomas.healthcoach.core.database.createDbFolder
import java.io.File

internal object JvmThemeFileSource {
    fun load(directory: File, defaultGraphJson: String): List<ThemeDefinition> {
        if (!directory.exists()) return emptyList()
        if (!directory.isDirectory) {
            Logger.w("Local theme path is not a directory: ${directory.absolutePath}")
            return emptyList()
        }

        val materialFiles = directory.listFiles()
        if (materialFiles == null) {
            Logger.w("Unable to read local theme directory: ${directory.absolutePath}")
            return emptyList()
        }

        val loaded = mutableListOf<ThemeDefinition>()
        val loadedIds = mutableSetOf<String>()
        materialFiles
            .filter { it.isFile && it.name.endsWith(MATERIAL_FILE_SUFFIX) }
            .sortedBy { it.name }
            .forEach { materialFile ->
                val stem = materialFile.name.removeSuffix(MATERIAL_FILE_SUFFIX)
                val id = stem.replace(INVALID_ID_CHARACTERS, "_").uppercase()
                if (!id.matches(THEME_ID_PATTERN)) {
                    Logger.w("Ignoring local theme with invalid filename: ${materialFile.name}")
                    return@forEach
                }
                if (id in loadedIds) {
                    Logger.w("Ignoring duplicate local theme ID '$id' from ${materialFile.name}")
                    return@forEach
                }

                val graphFile = File(directory, "$stem$GRAPH_FILE_SUFFIX")
                try {
                    val materialJson = materialFile.readText()
                    val graphJson = graphFile.takeIf(File::isFile)?.readText()
                    val resolvedGraph = ThemeDefinitionParser.resolveGraphSidecar(
                        themeId = id,
                        materialJson = materialJson,
                        graphJson = graphJson,
                        defaultGraphJson = defaultGraphJson
                    )
                    val entry = ThemeCatalogEntry(
                        id = id,
                        name = displayName(stem),
                        materialFile = materialFile.name,
                        graphFile = graphFile.name
                    )
                    val definition = ThemeDefinitionParser.parse(entry, materialJson, resolvedGraph.json)
                    if (resolvedGraph.needsPersistence) {
                        runCatching { graphFile.writeText(resolvedGraph.json) }
                            .onFailure {
                                Logger.w("Unable to write completed graph sidecar ${graphFile.absolutePath}: ${it.message}")
                            }
                    }
                    loaded += definition
                    loadedIds += id
                } catch (failure: Exception) {
                    Logger.w("Ignoring invalid local theme ${materialFile.name}: ${failure.message}")
                }
            }
        return loaded
    }

    private fun displayName(stem: String): String = stem
        .split(NAME_SEPARATOR)
        .filter(String::isNotBlank)
        .joinToString(" ") { segment -> segment.replaceFirstChar(Char::titlecase) }

    private const val MATERIAL_FILE_SUFFIX = ".material.json"
    private const val GRAPH_FILE_SUFFIX = ".graph.json"
    private val INVALID_ID_CHARACTERS = Regex("[^A-Za-z0-9._-]+")
    private val NAME_SEPARATOR = Regex("[^A-Za-z0-9]+")
    private val THEME_ID_PATTERN = Regex("[A-Za-z0-9._-]+")
}

actual suspend fun loadLocalThemeDefinitions(defaultGraphJson: String): List<ThemeDefinition> =
    JvmThemeFileSource.load(File(createDbFolder(), "themes"), defaultGraphJson)