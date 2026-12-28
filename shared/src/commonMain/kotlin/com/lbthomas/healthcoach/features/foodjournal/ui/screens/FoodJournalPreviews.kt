package com.lbthomas.healthcoach.features.foodjournal.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.lbthomas.healthcoach.core.enums.MealTime
import com.lbthomas.healthcoach.features.foodjournal.data.FoodItemData
import com.lbthomas.healthcoach.features.foodjournal.data.FoodPortionData
import com.lbthomas.healthcoach.features.foodjournal.data.MealEntryData
import com.lbthomas.healthcoach.features.foodjournal.data.NutrientTypeData
import com.lbthomas.healthcoach.features.foodjournal.ui.components.*
import com.lbthomas.healthcoach.features.foodjournal.ui.foodeditor.*
import com.lbthomas.healthcoach.features.foodjournal.ui.mealentry.*
import kotlinx.datetime.LocalDate

@Preview(name = "Portion Selection")
@Composable
private fun PortionSelectionRowPreview() {
    MaterialTheme {
        PortionSelectionRow(
            options = listOf(
                PortionSelectionOption("portion-serving", "Serving · 1 cup"),
                PortionSelectionOption("portion-gram", "100 g"),
                PortionSelectionOption("portion-tablespoon", "Tablespoon")
            ),
            selectedPortionId = "portion-gram",
            defaultPortionId = "portion-serving",
            onSelected = {},
            trailingContent = {
                IconButton(onClick = {}) {
                    Icon(Icons.Default.Add, contentDescription = "Add portion")
                }
            }
        )
    }
}

@Preview(name = "Meal Food Information")
@Composable
private fun MealFoodInfoCardPreview() {
    MaterialTheme {
        MealFoodInfoCard(
            foodName = "Old fashioned rolled oats",
            brand = "Quaker",
            description = "100% whole grain",
            selectedPortionDescription = "Serving · 0.5 cup"
        )
    }
}

@Preview(name = "Meal Date and Slot Controls")
@Composable
private fun MealScheduleControlsPreview() {
    MaterialTheme {
        Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MealDateControl(selectedDate = LocalDate(2026, 12, 26), onDateSelected = {})
            MealTimeControl(
                selectedMealTime = MealTime.BREAKFAST,
                dropdownExpanded = false,
                onDropdownExpandedChange = {},
                onMealTimeSelected = {}
            )
        }
    }
}

@Preview(name = "Meal Slot Control - Expanded")
@Composable
private fun MealTimeControlExpandedPreview() {
    MaterialTheme {
        MealTimeControl(
            selectedMealTime = MealTime.BREAKFAST,
            dropdownExpanded = true,
            onDropdownExpandedChange = {},
            onMealTimeSelected = {}
        )
    }
}

@Preview(name = "Delete Food Portion", widthDp = 480, heightDp = 480, showBackground = true)
@Composable
private fun DeleteFoodPortionDialogPreview() {
    MaterialTheme {
        DeleteFoodPortionDialog(
            portionLabel = "Serving · 1 cup",
            onConfirm = {},
            onDismiss = {}
        )
    }
}

@Preview(name = "Meal Refresh Confirmation", widthDp = 480, heightDp = 480, showBackground = true)
@Composable
private fun MealRefreshConfirmationDialogPreview() {
    MaterialTheme {
        MealRefreshConfirmationDialog(
            foodItem = previewFoodItem(),
            existingMealEntry = previewMealEntry(),
            replacement = previewMealEntry().copy(
                foodName = "Updated rolled oats",
                totalCaloriesSnapshot = 240.0
            ),
            onReplace = {},
            onDismiss = {}
        )
    }
}

@Preview(name = "Nutrient Amount Field", widthDp = 480, heightDp = 480, showBackground = true)
@Composable
private fun NutrientAmountFieldPreview() {
    MaterialTheme {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            NutrientAmountField(
                type = NutrientTypeData(
                    id = "nutrient-protein",
                    code = "PROTEIN",
                    name = "Protein",
                    displayOrder = 50,
                    displayGroup = "CORE",
                    parentTypeId = null,
                    defaultUnitId = "unit-g",
                    defaultUnitAbbreviation = "g"
                ),
                value = "5.2",
                imeAction = ImeAction.Done,
                focusRequester = remember { FocusRequester() },
                onNext = {},
                onDone = {},
                keyboardNavigationPending = remember { mutableStateOf(false) },
                onKeyboardFocusConsumed = {},
                onValueChange = {}
            )
        }
    }
}

@Preview(name = "Nutrient Values Table", widthDp = 480, heightDp = 480, showBackground = true)
@Composable
private fun NutrientValuesTablePreview() {
    MaterialTheme {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            NutrientValuesTable(
                rows = listOf(
                    NutrientDisplayRow(
                        nutrientTypeId = "nutrient-energy",
                        label = "Energy",
                        value = 225.0,
                        unitAbbreviation = "kcal",
                        indentation = 0,
                        isPrimary = true,
                        percentDailyValue = null
                    ),
                    NutrientDisplayRow(
                        nutrientTypeId = "nutrient-protein",
                        label = "Protein",
                        value = 12.5,
                        unitAbbreviation = "g",
                        indentation = 0,
                        isPrimary = true,
                        percentDailyValue = 25
                    ),
                    NutrientDisplayRow(
                        nutrientTypeId = "nutrient-total-fat",
                        label = "Total fat",
                        value = 8.0,
                        unitAbbreviation = "g",
                        indentation = 0,
                        isPrimary = true,
                        percentDailyValue = 10
                    ),
                    NutrientDisplayRow(
                        nutrientTypeId = "nutrient-saturated-fat",
                        label = "Saturated fat",
                        value = 2.5,
                        unitAbbreviation = "g",
                        indentation = 1,
                        isPrimary = false,
                        percentDailyValue = 13
                    )
                )
            )
        }
    }
}

private fun previewFoodItem() = FoodItemData(
    id = "food-oats",
    name = "Updated rolled oats",
    brand = "Quaker",
    description = "Whole grain oats",
    unitName = "Cup",
    unitQuantity = 0.5,
    caloriesPerUnit = 160.0,
    updatedAt = 0L,
    defaultPortionId = "portion-oats",
    portions = listOf(
        FoodPortionData(
            id = "portion-oats",
            foodItemId = "food-oats",
            label = "Serving",
            quantity = 0.5,
            foodUnitId = "unit-cup",
            basisPortionId = null,
            multiplier = null,
            updatedAt = 0L,
            foodUnitName = "Cup",
            foodUnitAbbreviation = "cup"
        )
    )
)

private fun previewMealEntry() = MealEntryData(
    id = "meal-oats",
    date = LocalDate(2026, 12, 26),
    mealTime = MealTime.BREAKFAST,
    foodId = "food-oats",
    foodPortionId = "portion-oats",
    foodName = "Old fashioned rolled oats",
    brand = "Quaker",
    portionLabelSnapshot = "Serving",
    portionQuantitySnapshot = 0.5,
    portionMeasureUnitIdSnapshot = "unit-cup",
    portionMeasureUnitNameSnapshot = "Cup",
    portionMeasureUnitAbbreviationSnapshot = "cup",
    portionMultiplier = 1.0,
    updatedAt = 0L,
    totalCaloriesSnapshot = 150.0
)