package com.lbthomas.healthcoach.features.foodjournal.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FoodModelsTest {
    @Test
    fun nextFoodItemIdAdvancesInOrderAndReturnsNullAtEndOrWhenCurrentFoodIsMissing() {
        val foods = listOf(foodSummary("food-a"), foodSummary("food-b"), foodSummary("food-c"))

        assertEquals("food-b", nextFoodItemId(foods, "food-a"))
        assertNull(nextFoodItemId(foods, "food-c"))
        assertNull(nextFoodItemId(foods, "food-missing"))
    }

    private fun foodSummary(id: String) = FoodItemSummary(
        id = id,
        name = id,
        brand = null,
        description = null,
        defaultPortionId = null,
        portionLabel = "Serving",
        portionQuantity = 1.0,
        foodUnitName = "serving",
        caloriesPerUnit = 100.0,
        usageCount = 0L,
        lastUsedAt = 0L
    )
}