package com.lbthomas.healthcoach.features.foodjournal

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lbthomas.healthcoach.features.foodjournal.data.FoodItemData
import com.lbthomas.healthcoach.features.foodjournal.data.MealEntryData
import com.lbthomas.healthcoach.features.foodjournal.data.hasSameSavedMealValues

@Stable
internal class MealFoodEditFlowState {
    private var mealEntryBeingEditedFood: MealEntryData? = null

    var foodItemRefreshCandidate: FoodItemData? by mutableStateOf(null)
        private set

    var mealRefreshCandidate: MealEntryData? by mutableStateOf(null)
        private set

    fun beginEditingFoodForMeal(entry: MealEntryData, selectedPortionId: String? = entry.foodPortionId) {
        mealEntryBeingEditedFood = entry.copy(foodPortionId = selectedPortionId ?: entry.foodPortionId)
        clearPrompt()
    }

    fun mealEntryForFood(foodItem: FoodItemData): MealEntryData? =
        mealEntryBeingEditedFood?.takeIf { it.foodId == foodItem.id }

    fun completeFoodEdit(foodItem: FoodItemData, replacement: MealEntryData?): Boolean {
        val mealEntry = mealEntryForFood(foodItem)
        mealEntryBeingEditedFood = null
        if (mealEntry == null || replacement == null || mealEntry.hasSameSavedMealValues(replacement)) {
            clearPrompt()
            return mealEntry != null
        }

        foodItemRefreshCandidate = foodItem
        mealRefreshCandidate = replacement
        return true
    }

    fun cancelFoodEdit(): Boolean {
        val returnToMeal = mealEntryBeingEditedFood != null
        mealEntryBeingEditedFood = null
        return returnToMeal
    }

    fun clearPrompt() {
        foodItemRefreshCandidate = null
        mealRefreshCandidate = null
    }
}