package com.lbthomas.healthcoach.features.foodjournal.ui.search

import com.lbthomas.healthcoach.features.foodjournal.data.OnlineFoodDetails
import com.lbthomas.healthcoach.features.foodjournal.data.OnlineFoodPortion
import com.lbthomas.healthcoach.features.foodjournal.data.OnlineFoodSearchItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class OnlineFoodSearchSummaryTest {

    @Test
    fun summaryShowsServingCaloriesAndAvailablePortionCount() {
        val item = OnlineFoodSearchItem(
            provider = "openfoodfacts",
            sourceItemId = "0031000109479",
            name = "Double Backyard BBQ",
            details = OnlineFoodDetails(
                portions = listOf(
                    OnlineFoodPortion(
                        label = "Serving",
                        quantity = 280.0,
                        unitName = "g",
                        nutrients = mapOf("nutrient-energy" to 436.8)
                    ),
                    OnlineFoodPortion("Package", 1.0, "package", mapOf("nutrient-energy" to 624.0)),
                    OnlineFoodPortion("100 g", 100.0, "g", mapOf("nutrient-energy" to 156.0))
                )
            )
        )

        assertEquals("Serving (280 g) • 437 kcal • 3 portion types", onlineFoodSearchSummary(item))
    }

    @Test
    fun summaryIsAbsentWhenSearchResponseHasNoNutritionDetails() {
        val item = OnlineFoodSearchItem(
            provider = "openfoodfacts",
            sourceItemId = "0123456789012",
            name = "Food without details"
        )

        assertNull(onlineFoodSearchSummary(item))
    }
}