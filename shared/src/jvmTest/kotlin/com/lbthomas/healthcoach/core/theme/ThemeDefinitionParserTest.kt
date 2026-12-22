package com.lbthomas.healthcoach.core.theme

import androidx.compose.ui.graphics.Color
import healthcoach.shared.generated.resources.Res
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ThemeDefinitionParserTest {
    @Test
    fun packagedCatalogMapsLightDarkMaterialAndGraphValues() = runBlocking {
        val themes = loadPackagedThemeDefinitions()

        assertEquals(listOf("DEFAULT", "BLUE", "GREEN", "TEAL", "MUSTARD", "ORANGE", "YELLOW"), themes.map { it.id })
        val defaultTheme = themes.first()
        assertEquals(Color(0xFF884B6A), defaultTheme.lightScheme.primary)
        assertEquals(Color(0xFFFDB0D5), defaultTheme.darkScheme.primary)
        assertEquals(Color(0xFF1E88E5), defaultTheme.lightGraph.extendedColors.graphWeight.color)
        assertEquals(Color(0xFF9D8D92), defaultTheme.darkGraph.maintenanceReference)
    }

    @Test
    fun addedMaterialThemesPreserveExportRolesAndUseThemeReferencesForGraphs() = runBlocking {
        val themes = loadPackagedThemeDefinitions().associateBy { it.id }

        val mustard = requireNotNull(themes["MUSTARD"])
        assertEquals(Color(0xFF7A590C), mustard.lightScheme.primary)
        assertEquals(Color(0xFFECC06C), mustard.darkScheme.primary)
        assertEquals(Color(0xFF7F7667), mustard.lightGraph.maintenanceReference)
        assertEquals(Color(0xFF7A590C), mustard.lightGraph.targetReference)
        assertEquals(Color(0xFF9A8F80), mustard.darkGraph.maintenanceReference)
        assertEquals(Color(0xFFECC06C), mustard.darkGraph.targetReference)

        val orange = requireNotNull(themes["ORANGE"])
        assertEquals(Color(0xFF8D4D2D), orange.previewColor)
        assertEquals(Color(0xFF8D4D2D), orange.lightScheme.primary)
        assertEquals(Color(0xFF765749), orange.lightScheme.secondary)
        assertEquals(Color(0xFF655F31), orange.lightScheme.tertiary)
        assertEquals(Color(0xFFFFB693), orange.darkScheme.primary)
        assertEquals(Color(0xFF85736C), orange.lightGraph.maintenanceReference)
        assertEquals(Color(0xFF8D4D2D), orange.lightGraph.targetReference)
        assertEquals(Color(0xFFA08D85), orange.darkGraph.maintenanceReference)
        assertEquals(Color(0xFFFFB693), orange.darkGraph.targetReference)

        val yellow = requireNotNull(themes["YELLOW"])
        assertEquals(Color(0xFF6D5E0F), yellow.lightScheme.primary)
        assertEquals(Color(0xFFDBC66E), yellow.darkScheme.primary)
        assertEquals(Color(0xFF7C7767), yellow.lightGraph.maintenanceReference)
        assertEquals(Color(0xFF6D5E0F), yellow.lightGraph.targetReference)
        assertEquals(Color(0xFF969080), yellow.darkGraph.maintenanceReference)
        assertEquals(Color(0xFFDBC66E), yellow.darkGraph.targetReference)
    }

    @Test
    fun unknownThemeIdFallsBackToDefault() = runBlocking {
        val themes = loadPackagedThemeDefinitions()

        assertEquals("DEFAULT", themes.resolveTheme("CUSTOM-DESKTOP-THEME")?.id)
        assertEquals("BLUE", themes.resolveTheme("BLUE")?.id)
    }

    @Test
    fun missingGraphValuesUsePackagedDefaultsAndMaterialReferences() = runBlocking {
        val material = resource("files/themes/blue.material.json")
        val partialGraph = """
            {"schemaVersion":1,"id":"CUSTOM","light":{"graphWeight":{"color":"#010203"}}}
        """.trimIndent()

        val resolved = ThemeDefinitionParser.resolveGraphSidecar(
            themeId = "CUSTOM",
            materialJson = material,
            graphJson = partialGraph,
            defaultGraphJson = resource("files/themes/default.graph.json")
        )
        val theme = ThemeDefinitionParser.parse(
            entry = ThemeCatalogEntry("CUSTOM", "Custom", materialFile = "custom.material.json", graphFile = "custom.graph.json"),
            materialJson = material,
            graphJson = resolved.json
        )

        assertTrue(resolved.needsPersistence)
        assertEquals(Color(0xFF010203), theme.lightGraph.extendedColors.graphWeight.color)
        assertEquals(Color(0xFFFFFFFF), theme.lightGraph.extendedColors.graphWeight.onColor)
        assertEquals(Color(0xFF767680), theme.lightGraph.maintenanceReference)
        assertEquals(Color(0xFF4C5C92), theme.lightGraph.targetReference)
    }

    @Test
    fun completeGraphSidecarDoesNotNeedPersistence() = runBlocking {
        val resolved = ThemeDefinitionParser.resolveGraphSidecar(
            themeId = "CUSTOM",
            materialJson = resource("files/themes/default.material.json"),
            graphJson = resource("files/themes/default.graph.json").replace("\"DEFAULT\"", "\"CUSTOM\""),
            defaultGraphJson = resource("files/themes/default.graph.json")
        )

        assertFalse(resolved.needsPersistence)
    }

    @Test
    fun invalidMaterialColorIsRejected() = runBlocking {
        val invalidMaterial = resource("files/themes/default.material.json").replaceFirst("#884B6A", "#GGGGGG")

        assertFailsWith<IllegalArgumentException> {
            ThemeDefinitionParser.parse(
                entry = ThemeCatalogEntry(
                    id = "DEFAULT",
                    name = "Default",
                    materialFile = "default.material.json",
                    graphFile = "default.graph.json"
                ),
                materialJson = invalidMaterial,
                graphJson = resource("files/themes/default.graph.json")
            )
        }
        Unit
    }

    private suspend fun resource(path: String): String = Res.readBytes(path).decodeToString()
}