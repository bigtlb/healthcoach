package com.lbthomas.healthcoach.features.foodjournal.ui.journal

import com.lbthomas.healthcoach.core.enums.MealTime
import com.lbthomas.healthcoach.features.foodjournal.data.MealEntryData
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

class MealTimeSectionCardTest {

    @Test
    fun testFormatPortionCalculationMultiplierOne() {
        val entry = MealEntryData(
            id = "1",
            date = LocalDate(2026, 10, 5),
            mealTime = MealTime.BREAKFAST,
            foodId = "101",
            foodName = "Greek Yogurt",
            foodDescription = null,
            brand = null,
            portionLabelSnapshot = "Serving",
            portionQuantitySnapshot = 0.25,
            portionMeasureUnitNameSnapshot = "Cup",
            portionMeasureUnitAbbreviationSnapshot = "cup",
            portionMultiplier = 1.0,
            updatedAt = 0L,
            totalCaloriesSnapshot = 0.0
        )

        assertEquals("0.25 cup · Serving", formatPortionCalculation(entry))
    }

    @Test
    fun testFormatPortionCalculationMultiplierNotOne() {
        val entry = MealEntryData(
            id = "1",
            date = LocalDate(2026, 10, 5),
            mealTime = MealTime.BREAKFAST,
            foodId = "101",
            foodName = "Greek Yogurt",
            foodDescription = null,
            brand = null,
            portionLabelSnapshot = "Serving",
            portionQuantitySnapshot = 0.25,
            portionMeasureUnitNameSnapshot = "Cup",
            portionMeasureUnitAbbreviationSnapshot = "cup",
            portionMultiplier = 2.0,
            updatedAt = 0L,
            totalCaloriesSnapshot = 0.0
        )

        assertEquals("2 × (0.25 cup · Serving)", formatPortionCalculation(entry))
    }

    @Test
    fun testFormatPortionCalculationFractionalMultiplier() {
        val entry = MealEntryData(
            id = "1",
            date = LocalDate(2026, 10, 5),
            mealTime = MealTime.LUNCH,
            foodId = "102",
            foodName = "Rolled Oats",
            foodDescription = null,
            brand = "Quaker",
            portionLabelSnapshot = "Serving",
            portionQuantitySnapshot = 0.5,
            portionMeasureUnitNameSnapshot = "Cup",
            portionMeasureUnitAbbreviationSnapshot = "cup",
            portionMultiplier = 1.5,
            updatedAt = 0L,
            totalCaloriesSnapshot = 0.0
        )

        assertEquals("1.5 × (0.5 cup · Serving)", formatPortionCalculation(entry))
    }

    @Test
    fun testFormatLegacyPortionWithoutGuessingMeasureUnit() {
        val entry = MealEntryData(
            id = "legacy",
            date = LocalDate(2026, 10, 5),
            mealTime = MealTime.BREAKFAST,
            foodName = "Historical food",
            portionLabelSnapshot = "Custom serving",
            portionQuantitySnapshot = 1.0,
            portionMultiplier = 1.0,
            updatedAt = 0L,
            totalCaloriesSnapshot = 0.0
        )

        assertEquals("1 Custom serving", formatPortionCalculation(entry))
    }
}
