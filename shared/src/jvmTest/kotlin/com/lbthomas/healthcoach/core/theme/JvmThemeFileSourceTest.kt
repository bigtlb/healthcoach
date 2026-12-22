package com.lbthomas.healthcoach.core.theme

import androidx.compose.ui.graphics.Color
import healthcoach.shared.generated.resources.Res
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class JvmThemeFileSourceTest {
    private val directory = Files.createTempDirectory("healthcoach-themes-test").toFile()
    private val defaultGraphJson = resource("files/themes/default.graph.json")

    @AfterTest
    fun cleanUp() {
        directory.deleteRecursively()
    }

    @Test
    fun discoversByFilenameAndPersistsMissingGraphDefaults() {
        File(directory, "ocean-blue.material.json").writeText(resource("files/themes/blue.material.json"))

        val themes = JvmThemeFileSource.load(directory, defaultGraphJson)
        val graphFile = File(directory, "ocean-blue.graph.json")

        assertEquals(listOf("OCEAN-BLUE"), themes.map { it.id })
        assertEquals("Ocean Blue", themes.single().displayName)
        assertTrue(graphFile.isFile)
        assertTrue(graphFile.readText().contains("\"id\": \"OCEAN-BLUE\""))
        assertTrue(graphFile.readText().contains("\"targetReference\": \"#4C5C92\""))
    }

    @Test
    fun partialSidecarRetainsProvidedColorsAndFillsMissingValues() {
        File(directory, "custom.material.json").writeText(resource("files/themes/blue.material.json"))
        val graphFile = File(directory, "custom.graph.json")
        graphFile.writeText("""{"schemaVersion":1,"id":"CUSTOM","light":{"graphWeight":{"color":"#010203"}}}""")

        val themes = JvmThemeFileSource.load(directory, defaultGraphJson)

        assertEquals(1, themes.size)
        assertTrue(graphFile.readText().contains("\"color\": \"#010203\""))
        assertTrue(graphFile.readText().contains("\"graphSystolic\""))
    }

    @Test
    fun completeSidecarIsNotChanged() {
        File(directory, "custom.material.json").writeText(resource("files/themes/default.material.json"))
        val completeGraph = defaultGraphJson.replace("\"DEFAULT\"", "\"CUSTOM\"")
        val graphFile = File(directory, "custom.graph.json")
        graphFile.writeText(completeGraph)

        assertEquals(1, JvmThemeFileSource.load(directory, defaultGraphJson).size)
        assertEquals(completeGraph, graphFile.readText())
    }

    @Test
    fun malformedLocalThemeIsSkippedWithoutHidingOtherThemes() {
        File(directory, "bad.material.json").writeText("{")
        File(directory, "good.material.json").writeText(resource("files/themes/teal.material.json"))

        val themes = JvmThemeFileSource.load(directory, defaultGraphJson)

        assertEquals(listOf("GOOD"), themes.map { it.id })
        assertFalse(File(directory, "bad.graph.json").exists())
        assertTrue(File(directory, "good.graph.json").isFile)
    }

    @Test
    fun localThemeWithBuiltInIdOverridesPackagedDefinition() = runBlocking {
        val packaged = loadPackagedThemeDefinitions()
        File(directory, "default.material.json").writeText(resource("files/themes/blue.material.json"))

        val merged = mergeThemeDefinitions(packaged, JvmThemeFileSource.load(directory, defaultGraphJson))
        val defaultTheme = merged.first { it.id == "DEFAULT" }

        assertEquals("Default", defaultTheme.displayName)
        assertEquals(Color(0xFF4C5C92), defaultTheme.lightScheme.primary)
    }

    private fun resource(path: String): String = runBlocking {
        Res.readBytes(path).decodeToString()
    }
}