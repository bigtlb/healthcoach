package com.lbthomas.healthcoach.features.foodjournal.ui.mealentry

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import com.lbthomas.healthcoach.features.foodjournal.data.FoodItemData
import com.lbthomas.healthcoach.features.foodjournal.data.MealEntryData

@Composable
internal fun MealRefreshConfirmationDialog(
    foodItem: FoodItemData,
    existingMealEntry: MealEntryData,
    replacement: MealEntryData,
    onReplace: (MealEntryData) -> Unit,
    onDismiss: () -> Unit
) {
    val selectedPortion = foodItem.portions.firstOrNull { it.id == replacement.foodPortionId }
    val portionDescription = selectedPortion?.let {
        formatPortionDescription(
            it.label,
            it.quantity,
            it.foodUnitName,
            it.foodUnitAbbreviation
        )
    } ?: replacement.portionLabelSnapshot

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Update meal entry?") },
        text = {
            Text(
                "Replace the saved food and calorie details for ${existingMealEntry.foodName} with the edited food data? " +
                    "This keeps ${existingMealEntry.portionMultiplier}× of $portionDescription and the original date and meal slot."
            )
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onReplace(replacement)
                    onDismiss()
                }
            ) {
                Text("Update meal")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Keep current")
            }
        }
    )
}