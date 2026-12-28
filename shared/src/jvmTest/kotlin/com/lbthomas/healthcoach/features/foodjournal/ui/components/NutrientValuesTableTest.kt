package com.lbthomas.healthcoach.features.foodjournal.ui.components

import com.lbthomas.healthcoach.features.foodjournal.data.FoodNutrientData
import com.lbthomas.healthcoach.features.foodjournal.data.NutrientValueData
import com.lbthomas.healthcoach.features.foodjournal.data.NutrientTypeData
import com.lbthomas.healthcoach.features.foodjournal.ui.formatCalories
import kotlin.test.Test
import kotlin.test.assertEquals

class NutrientValuesTableTest {
    private val types = listOf(
        nutrientType("energy", "Calories", 0, "CORE", null, "kcal"),
        nutrientType("carbohydrate", "Total Carbohydrate", 40, "CORE", null, "g"),
        nutrientType("fiber", "Dietary Fiber", 41, "CORE", "carbohydrate", "g"),
        nutrientType("nutrient-protein", "Protein", 50, "CORE", null, "g")
    )

    @Test
    fun displayRowsAreOrderedIndentedAndKeepExplicitZeroButOmitAbsentValues() {
        val rows = buildNutrientDisplayRows(
            nutrientTypes = types,
            amounts = mapOf(
                "nutrient-protein" to NutrientDisplayAmount(5.25, "g"),
                "fiber" to NutrientDisplayAmount(0.0, "g"),
                "energy" to NutrientDisplayAmount(150.0, "kcal")
            )
        )

        assertEquals(listOf("energy", "fiber", "nutrient-protein"), rows.map { it.nutrientTypeId })
        assertEquals(1, rows[1].indentation)
        assertEquals(0.0, rows[1].value)
        assertEquals("150", formatNutrientAmount(rows.first().value, isEnergy = true))
        assertEquals(5.25, rows.last().value)
        assertEquals("5.3", formatNutrientAmount(rows.last().value, isEnergy = false))
        assertEquals(11, rows.last().percentDailyValue)
    }

    @Test
    fun existingMealPreviewScalesLiveNutrientAmountsForEditedServingCount() {
        val preview = existingMealEntryNutrientPreviewAmounts(
            nutrients = listOf(
                nutrientValue("nutrient-protein", "unit-g", 10.0)
            ),
            nutrientTypes = types,
            originalMultiplier = 2.0,
            previewMultiplier = 3.0
        )

        assertEquals(15.0, preview.getValue("nutrient-protein").value)
    }

    @Test
    fun newMealPreviewScalesOnlyNutrientsPresentOnSelectedPortion() {
        val preview = foodPortionNutrientPreviewAmounts(
            nutrients = listOf(
                FoodNutrientData("energy", "portion", "energy", "unit-kcal", 180.0, "user", 1L, "kcal"),
                FoodNutrientData("protein", "portion", "nutrient-protein", "unit-g", 8.0, "user", 1L, "g")
            ),
            nutrientTypes = types,
            multiplier = 1.5
        )

        assertEquals(270.0, preview.getValue("energy").value)
        assertEquals(12.0, preview.getValue("nutrient-protein").value)
        assertEquals(setOf("energy", "nutrient-protein"), preview.keys)
    }

    @Test
    fun dailyTotalsUseNutrientUnitsAndRetainDerivedDailyValues() {
        val amounts = dailyNutrientDisplayAmounts(
            nutrientTotals = mapOf("energy" to 1_850.0, "nutrient-protein" to 75.0),
            nutrientTypes = types
        )
        val rows = buildNutrientDisplayRows(types, amounts)

        assertEquals("kcal", amounts.getValue("energy").unitAbbreviation)
        assertEquals("g", amounts.getValue("nutrient-protein").unitAbbreviation)
        assertEquals(listOf("energy", "nutrient-protein"), rows.map { it.nutrientTypeId })
        assertEquals(150, rows.last().percentDailyValue)
    }

    @Test
    fun nonCalorieNutrientsDisplayRoundedUpToOneDecimalPlace() {
        assertEquals("150.1", formatNutrientAmount(150.01, isEnergy = false))
        assertEquals("150", formatNutrientAmount(150.0, isEnergy = false))
        assertEquals("345.5", formatNutrientAmount(345.5, isEnergy = false))
        assertEquals("345.5", formatNutrientAmount(345.490, isEnergy = false))
        assertEquals("345", formatNutrientAmount(345.0, isEnergy = false))
        assertEquals("5.3", formatNutrientAmount(5.25, isEnergy = false))
        assertEquals("17.1", formatNutrientAmount(17.004, isEnergy = false))
        assertEquals("7", formatNutrientAmount(6.976, isEnergy = false))
        assertEquals("0.3", formatNutrientAmount(0.219, isEnergy = false))
        assertEquals("0.1", formatNutrientAmount(0.0345, isEnergy = false))
        assertEquals("0.1", formatNutrientAmount(0.00041, isEnergy = false))
        assertEquals("1,200", formatNutrientAmount(1_200.0, isEnergy = false))
        assertEquals("0", formatNutrientAmount(0.0, isEnergy = false))
    }

    @Test
    fun energyNutrientsKeepWholeValuesRoundedUp() {
        assertEquals("151", formatNutrientAmount(150.01, isEnergy = true))
        assertEquals("150", formatNutrientAmount(150.0, isEnergy = true))
        assertEquals("30", formatCalories(29.400000000000002))
    }

    private fun nutrientType(
        id: String,
        name: String,
        displayOrder: Long,
        displayGroup: String,
        parentTypeId: String?,
        unit: String
    ) = NutrientTypeData(
        id = id,
        code = id,
        name = name,
        displayOrder = displayOrder,
        displayGroup = displayGroup,
        parentTypeId = parentTypeId,
        defaultUnitId = "unit-$unit",
        defaultUnitAbbreviation = unit
    )

    private fun nutrientValue(id: String, unitId: String, value: Double) = NutrientValueData(
        nutrientTypeId = id,
        nutrientUnitId = unitId,
        consumedValue = value
    )
}