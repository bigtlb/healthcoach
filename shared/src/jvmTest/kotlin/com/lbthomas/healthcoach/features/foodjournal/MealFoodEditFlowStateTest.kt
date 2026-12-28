package com.lbthomas.healthcoach.features.foodjournal

import com.lbthomas.healthcoach.core.enums.MealTime
import com.lbthomas.healthcoach.features.foodjournal.data.FoodItemData
import com.lbthomas.healthcoach.features.foodjournal.data.MealEntryData
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

class MealFoodEditFlowStateTest {

    @Test
    fun beginEditingFoodForMealKeepsTheCurrentlySelectedPortion() {
        val savedMeal = MealEntryData(
            id = "meal-entry",
            date = LocalDate(2026, 12, 26),
            mealTime = MealTime.DINNER,
            foodId = "food-item",
            foodPortionId = "saved-portion",
            foodName = "Food",
            portionLabelSnapshot = "Saved portion",
            portionQuantitySnapshot = 1.0,
            portionMultiplier = 2.0,
            updatedAt = 0L,
            totalCaloriesSnapshot = 200.0
        )
        val foodItem = FoodItemData(
            id = "food-item",
            name = "Food",
            unitName = "serving",
            unitQuantity = 1.0,
            caloriesPerUnit = 100.0,
            updatedAt = 0L
        )
        val flowState = MealFoodEditFlowState()

        flowState.beginEditingFoodForMeal(savedMeal, selectedPortionId = "currently-selected-portion")

        assertEquals(
            "currently-selected-portion",
            flowState.mealEntryForFood(foodItem)?.foodPortionId
        )
    }
}