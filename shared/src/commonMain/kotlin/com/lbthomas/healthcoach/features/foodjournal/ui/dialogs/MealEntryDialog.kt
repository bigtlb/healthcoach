package com.lbthomas.healthcoach.features.foodjournal.ui.dialogs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.lbthomas.healthcoach.core.enums.MealTime
import com.lbthomas.healthcoach.core.theme.HealthCoachTheme
import com.lbthomas.healthcoach.core.ui.Tooltip
import com.lbthomas.healthcoach.core.ui.VerticalScrollbarBox
import com.lbthomas.healthcoach.core.ui.onDialogKeyEvents
import com.lbthomas.healthcoach.core.utils.today
import com.lbthomas.healthcoach.features.foodjournal.data.DefaultNutrientData
import com.lbthomas.healthcoach.features.foodjournal.data.FoodItemData
import com.lbthomas.healthcoach.features.foodjournal.data.FoodNutrientData
import com.lbthomas.healthcoach.features.foodjournal.data.FoodPortionData
import com.lbthomas.healthcoach.features.foodjournal.data.MealEntryData
import com.lbthomas.healthcoach.features.foodjournal.data.NutrientTypeData
import com.lbthomas.healthcoach.features.foodjournal.data.NutrientValueData
import com.lbthomas.healthcoach.features.foodjournal.ui.components.NutrientValuesTable
import com.lbthomas.healthcoach.features.foodjournal.ui.components.PortionSelectionOption
import com.lbthomas.healthcoach.features.foodjournal.ui.components.PortionSelectionRow
import com.lbthomas.healthcoach.features.foodjournal.ui.components.buildNutrientDisplayRows
import com.lbthomas.healthcoach.features.foodjournal.ui.components.disambiguatePortionSelectionOptions
import com.lbthomas.healthcoach.features.foodjournal.ui.components.existingMealEntryNutrientPreviewAmounts
import com.lbthomas.healthcoach.features.foodjournal.ui.components.foodItemNutrientPreviewAmounts
import com.lbthomas.healthcoach.features.foodjournal.ui.components.foodPortionNutrientPreviewAmounts
import com.lbthomas.healthcoach.features.foodjournal.ui.formatCalories
import com.lbthomas.healthcoach.features.foodjournal.ui.mealentry.MealDateControl
import com.lbthomas.healthcoach.features.foodjournal.ui.mealentry.MealFoodInfoCard
import com.lbthomas.healthcoach.features.foodjournal.ui.mealentry.MealRefreshConfirmationDialog
import com.lbthomas.healthcoach.features.foodjournal.ui.mealentry.MealTimeControl
import com.lbthomas.healthcoach.features.foodjournal.ui.mealentry.formatPortionDescription
import kotlinx.coroutines.yield
import kotlinx.datetime.LocalDate

internal fun orderSelectableFoodPortions(portions: List<FoodPortionData>): List<FoodPortionData> =
    portions.filter { it.nutrients.isNotEmpty() }
        .sortedWith(
            compareBy<FoodPortionData> { it.label.lowercase() }
                .thenBy { it.foodUnitName.orEmpty().lowercase() }
                .thenBy { it.id }
        )

internal fun initialSelectedPortionId(
    existingMealPortionId: String?,
    defaultPortionId: String?,
    selectablePortions: List<FoodPortionData>,
    lastUsedPortionId: String? = null,
    isEditingExistingMeal: Boolean = existingMealPortionId != null
): String? {
    if (isEditingExistingMeal) return existingMealPortionId
    return lastUsedPortionId?.takeIf { lastUsedId -> selectablePortions.any { it.id == lastUsedId } }
        ?: defaultPortionId?.takeIf { defaultId -> selectablePortions.any { it.id == defaultId } }
        ?: selectablePortions.firstOrNull()?.id
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun MealEntryDialog(
    initialDate: LocalDate = today,
    initialMealTime: MealTime = MealTime.BREAKFAST,
    foodItem: FoodItemData? = null,
    foodCodes: List<String> = foodItem?.foodCodes.orEmpty(),
    existingMealEntry: MealEntryData? = null,
    availableNutrients: List<NutrientTypeData> = emptyList(),
    isWide: Boolean = false,
    onConfirm: (MealEntryData) -> Unit,
    onDismiss: () -> Unit,
    onEditFoodItemClick: (String?) -> Unit = {},
    foodItemRefreshCandidate: FoodItemData? = null,
    mealRefreshCandidate: MealEntryData? = null,
    onRefreshMealFromFood: (MealEntryData) -> Unit = {},
    onDismissFoodRefresh: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isEdit = existingMealEntry != null
    val title = if (isEdit) "Edit Meal Entry" else "Log Food Entry"

    val foodName = existingMealEntry?.foodName ?: foodItem?.name ?: ""
    val brand = existingMealEntry?.brand ?: foodItem?.brand
    val description = existingMealEntry?.foodDescription ?: foodItem?.description
    val foodId = existingMealEntry?.foodId ?: foodItem?.id
    val selectablePortions = orderSelectableFoodPortions(foodItem?.portions.orEmpty())
    var selectedPortionId by remember(foodItem?.id, existingMealEntry?.id) {
        mutableStateOf(
            initialSelectedPortionId(
                existingMealPortionId = existingMealEntry?.foodPortionId,
                defaultPortionId = foodItem?.defaultPortionId,
                selectablePortions = selectablePortions,
                lastUsedPortionId = foodItem?.lastUsedPortionId,
                isEditingExistingMeal = existingMealEntry != null
            )
        )
    }
    val selectedPortion = selectablePortions.firstOrNull { it.id == selectedPortionId }
    val sameExistingPortion = existingMealEntry != null && selectedPortionId == existingMealEntry.foodPortionId
    val useExistingPortionSnapshot = existingMealEntry != null && (sameExistingPortion || selectedPortion == null)
    val portionLabel = existingMealEntry?.portionLabelSnapshot?.takeIf { useExistingPortionSnapshot } ?: selectedPortion?.label
        ?: foodItem?.portionLabel ?: foodItem?.unitName ?: "serving"
    val portionQuantity = when {
        useExistingPortionSnapshot -> existingMealEntry.portionQuantitySnapshot
        selectedPortion != null -> selectedPortion.quantity ?: 1.0
        else -> foodItem?.unitQuantity ?: 1.0
    }
    val measureUnitId = when {
        useExistingPortionSnapshot -> existingMealEntry.portionMeasureUnitIdSnapshot
        selectedPortion != null -> selectedPortion.foodUnitId
        else -> null
    }
    val measureUnitName = when {
        useExistingPortionSnapshot -> existingMealEntry.portionMeasureUnitNameSnapshot
        selectedPortion != null -> selectedPortion.foodUnitName
        else -> foodItem?.foodUnitName
    }
    val measureUnitAbbreviation = when {
        useExistingPortionSnapshot -> existingMealEntry.portionMeasureUnitAbbreviationSnapshot
        selectedPortion != null -> selectedPortion.foodUnitAbbreviation
        else -> null
    }
    val canChangePortion = selectablePortions.size > 1 &&
        (!isEdit || selectablePortions.any { it.id == existingMealEntry.foodPortionId })

    var selectedDate by remember { mutableStateOf(existingMealEntry?.date ?: initialDate) }
    var selectedMealTime by remember { mutableStateOf(existingMealEntry?.mealTime ?: initialMealTime) }
    var mealTimeDropdownExpanded by remember { mutableStateOf(false) }

    val initialMultiplierStr = if (existingMealEntry != null) {
        if (existingMealEntry.portionMultiplier % 1.0 == 0.0) existingMealEntry.portionMultiplier.toLong().toString()
        else existingMealEntry.portionMultiplier.toString()
    } else "1.0"

    var portionText by remember {
        mutableStateOf(
            TextFieldValue(text = initialMultiplierStr, selection = TextRange(initialMultiplierStr.length))
        )
    }

    val parsedMultiplier = portionText.text.toDoubleOrNull()
    val isMultiplierValid = parsedMultiplier != null && parsedMultiplier.isFinite() && parsedMultiplier > 0.0
    val caloriesPerPortion = when {
        sameExistingPortion -> existingMealEntry.totalCalories / existingMealEntry.portionMultiplier
        selectedPortion != null -> selectedPortion.nutrients
            .firstOrNull { it.nutrientTypeId == DefaultNutrientData.ENERGY_TYPE_ID }?.value ?: 0.0
        existingMealEntry != null -> existingMealEntry.totalCalories / existingMealEntry.portionMultiplier
        else -> foodItem?.caloriesPerUnit ?: 0.0
    }
    val totalCalories = if (parsedMultiplier != null && parsedMultiplier > 0.0) {
        val total = if (sameExistingPortion) {
            existingMealEntry.totalCalories * parsedMultiplier / existingMealEntry.portionMultiplier
        } else parsedMultiplier * caloriesPerPortion
        total
    } else 0.0
    val previewMultiplier = parsedMultiplier ?: 0.0
    val nutrientPreviewAmounts = if (!isMultiplierValid) emptyMap() else when {
        existingMealEntry != null && (sameExistingPortion || selectedPortion == null) -> existingMealEntryNutrientPreviewAmounts(
            nutrients = existingMealEntry.nutrients,
            nutrientTypes = availableNutrients,
            originalMultiplier = existingMealEntry.portionMultiplier,
            previewMultiplier = previewMultiplier
        )
        selectedPortion != null -> foodPortionNutrientPreviewAmounts(
            nutrients = selectedPortion.nutrients,
            nutrientTypes = availableNutrients,
            multiplier = previewMultiplier
        )
        else -> foodItemNutrientPreviewAmounts(
            nutrients = foodItem?.nutrients.orEmpty(),
            nutrientTypes = availableNutrients,
            multiplier = previewMultiplier
        )
    }
    val nutrientPreviewRows = buildNutrientDisplayRows(availableNutrients, nutrientPreviewAmounts)

    val focusRequester = remember { FocusRequester() }
    val contentScrollState = rememberScrollState()

    fun confirmIfValid() {
        val multiplier = parsedMultiplier
        if (multiplier != null && multiplier.isFinite() && multiplier > 0.0) {
            val entry = MealEntryData(
                id = existingMealEntry?.id ?: "",
                date = selectedDate,
                mealTime = selectedMealTime,
                foodId = foodId,
                foodPortionId = selectedPortion?.id ?: existingMealEntry?.foodPortionId,
                foodName = foodName,
                foodDescription = description,
                brand = brand,
                portionLabelSnapshot = portionLabel,
                portionQuantitySnapshot = portionQuantity,
                portionMeasureUnitIdSnapshot = measureUnitId,
                portionMeasureUnitNameSnapshot = measureUnitName,
                portionMeasureUnitAbbreviationSnapshot = measureUnitAbbreviation,
                portionMultiplier = multiplier,
                updatedAt = existingMealEntry?.updatedAt ?: 0L,
                totalCaloriesSnapshot = totalCalories
            )
            onConfirm(entry)
        }
    }

    if (!LocalInspectionMode.current) {
        LaunchedEffect(Unit) {
            yield()
            focusRequester.requestFocus()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = (
            if (isWide) {
                Modifier
                    .fillMaxWidth(0.9f)
                    .widthIn(max = 1120.dp)
            } else {
                Modifier.fillMaxSize()
            }
        )
            .then(modifier)
            .testTag("portion_entry_dialog")
            .onDialogKeyEvents(
                onConfirm = { confirmIfValid() },
                onDismiss = onDismiss,
                onDismissDropdown = {
                    if (mealTimeDropdownExpanded) {
                        mealTimeDropdownExpanded = false
                        true
                    } else {
                        false
                    }
                }
            ),
        title = {
            Text(
                text = title,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            VerticalScrollbarBox(
                state = contentScrollState,
                modifier = if (isWide) Modifier.fillMaxWidth() else Modifier.fillMaxSize()
            ) {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .widthIn(max = if (isWide) 1040.dp else 600.dp)
                        .fillMaxWidth()
                        .verticalScroll(contentScrollState)
                        .padding(8.dp)
                        .imePadding(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                MealFoodInfoCard(
                    foodName = foodName,
                    brand = brand,
                    description = description,
                    selectedPortionDescription = if (canChangePortion) {
                        null
                    } else {
                        formatPortionDescription(
                            portionLabel,
                            portionQuantity,
                            measureUnitName,
                            measureUnitAbbreviation
                        )
                    }
                )

                if (canChangePortion) {
                    PortionSelectionRow(
                        options = disambiguatePortionSelectionOptions(
                            selectablePortions.map { portion ->
                                PortionSelectionOption(
                                    id = portion.id,
                                    label = formatPortionDescription(
                                        portion.label,
                                        portion.quantity,
                                        portion.foodUnitName,
                                        portion.foodUnitAbbreviation
                                    )
                                )
                            }
                        ),
                        selectedPortionId = selectedPortionId,
                        defaultPortionId = foodItem?.defaultPortionId,
                        onSelected = { selectedPortionId = it },
                        trailingContent = if (foodId != null) {
                            {
                                Tooltip(tooltip = "Edit food item") {
                                    IconButton(
                                        onClick = { onEditFoodItemClick(selectedPortionId) },
                                        modifier = Modifier.testTag("edit_food_item_from_meal")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Edit,
                                            contentDescription = "Edit food item"
                                        )
                                    }
                                }
                            }
                        } else null
                    )
                } else if (!isEdit && selectablePortions.size == 1) {
                    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("Portion", style = MaterialTheme.typography.labelMedium)
                                Text(
                                    selectedPortion?.let {
                                        formatPortionDescription(it.label, it.quantity, it.foodUnitName, it.foodUnitAbbreviation)
                                    } ?: "Choose a portion",
                                    style = MaterialTheme.typography.bodyLarge
                                )
                            }
                        }
                    }
                }

                if (foodId != null && !canChangePortion) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        Tooltip(tooltip = "Edit food item") {
                            IconButton(
                                onClick = { onEditFoodItemClick(selectedPortionId) },
                                modifier = Modifier.testTag("edit_food_item_from_meal")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Edit,
                                    contentDescription = "Edit food item"
                                )
                            }
                        }
                    }
                }

                MealDateControl(
                    selectedDate = selectedDate,
                    onDateSelected = { selectedDate = it }
                )

                MealTimeControl(
                    selectedMealTime = selectedMealTime,
                    dropdownExpanded = mealTimeDropdownExpanded,
                    onDropdownExpandedChange = { mealTimeDropdownExpanded = it },
                    onMealTimeSelected = { selectedMealTime = it }
                )

                // Total Calories Banner Card
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Calculated Intake:",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = "${formatCalories(totalCalories)} kcal",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }

                // Portion Multiplier Input
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {

                    // Quick portion preset chips
                    SingleChoiceSegmentedButtonRow(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                    ) {
//                    Row(
//                        modifier = Modifier.fillMaxWidth(),
//                        horizontalArrangement = Arrangement.spacedBy(8.dp)
//                    ) {
                        val multiplierOptions = listOf(0.5, 1.0, 1.5, 2.0, 2.5, 3.0)
                        val optionCount = multiplierOptions.size

                        multiplierOptions.forEachIndexed { idx, preset ->
                            val presetText = if (preset % 1.0 == 0.0) "${preset.toLong()}x" else "${preset}x"
                            val isSelected = parsedMultiplier == preset
                            SegmentedButton(
                                onClick = {
                                    portionText = TextFieldValue(
                                        text = preset.toString(),
                                        selection = TextRange(preset.toString().length)
                                    )
                                },
                                selected = isSelected,
                                shape = SegmentedButtonDefaults.itemShape(index = idx, count = optionCount)
                            ){ Text(presetText) }
                        }
                    }

                    OutlinedTextField(
                        value = portionText,
                        onValueChange = { portionText = it },
                        label = { Text("Amount (number of portions)") },
                        placeholder = { Text("1.0") },
                        singleLine = true,
                        isError = portionText.text.isNotEmpty() && !isMultiplierValid,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Decimal,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = { confirmIfValid() }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester)
                    )

                }

                if (nutrientPreviewRows.isEmpty()) {
                    Text(
                        text = "No nutrition information is available for this portion.",
                        modifier = Modifier.fillMaxWidth(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    NutrientValuesTable(
                        rows = nutrientPreviewRows,
                        title = "Nutrition preview",
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (foodCodes.isNotEmpty()) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Product codes",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = foodCodes.joinToString(" · "),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

            }
        }
        },
        confirmButton = {
            TextButton(
                onClick = { confirmIfValid() },
                enabled = isMultiplierValid
            ) {
                Text(if (isEdit) "Save" else "Log Meal")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )

    val refreshReplacement = mealRefreshCandidate
    if (foodItemRefreshCandidate != null && refreshReplacement != null && existingMealEntry != null) {
        MealRefreshConfirmationDialog(
            foodItem = foodItemRefreshCandidate,
            existingMealEntry = existingMealEntry,
            replacement = refreshReplacement,
            onReplace = onRefreshMealFromFood,
            onDismiss = onDismissFoodRefresh
        )
    }

}

private val portionEntryPreviewNutrientTypes = DefaultNutrientData.Types.map { type ->
    val unit = DefaultNutrientData.Units.first { it.id == type.defaultUnitId }
    NutrientTypeData(
        id = type.id,
        code = type.code,
        name = type.name,
        displayOrder = type.displayOrder,
        displayGroup = type.displayGroup,
        parentTypeId = type.parentTypeId,
        defaultUnitId = type.defaultUnitId,
        defaultUnitAbbreviation = unit.abbreviation
    )
}

private fun previewFoodNutrients(portionId: String, scale: Double = 1.0) = listOf(
    FoodNutrientData(
        id = "$portionId-energy",
        foodPortionId = portionId,
        nutrientTypeId = DefaultNutrientData.ENERGY_TYPE_ID,
        nutrientUnitId = DefaultNutrientData.ENERGY_UNIT_ID,
        value = 150.0 * scale,
        provenanceId = DefaultNutrientData.BUILT_IN_PROVENANCE_ID,
        updatedAt = 0L,
        nutrientUnitAbbreviation = "kcal"
    ),
    FoodNutrientData(
        id = "$portionId-fat",
        foodPortionId = portionId,
        nutrientTypeId = "nutrient-total-fat",
        nutrientUnitId = "nutrient-unit-g",
        value = 3.0 * scale,
        provenanceId = DefaultNutrientData.BUILT_IN_PROVENANCE_ID,
        updatedAt = 0L,
        nutrientUnitAbbreviation = "g"
    ),
    FoodNutrientData(
        id = "$portionId-carbohydrates",
        foodPortionId = portionId,
        nutrientTypeId = "nutrient-total-carbohydrate",
        nutrientUnitId = "nutrient-unit-g",
        value = 27.0 * scale,
        provenanceId = DefaultNutrientData.BUILT_IN_PROVENANCE_ID,
        updatedAt = 0L,
        nutrientUnitAbbreviation = "g"
    ),
    FoodNutrientData(
        id = "$portionId-protein",
        foodPortionId = portionId,
        nutrientTypeId = "nutrient-protein",
        nutrientUnitId = "nutrient-unit-g",
        value = 5.0 * scale,
        provenanceId = DefaultNutrientData.BUILT_IN_PROVENANCE_ID,
        updatedAt = 0L,
        nutrientUnitAbbreviation = "g"
    )
)

private fun portionEntryPreviewFood(id: String, name: String, brand: String?, description: String?) = FoodItemData(
    id = id,
    name = name,
    brand = brand,
    description = description,
    unitName = "Serving",
    unitQuantity = 0.5,
    caloriesPerUnit = 150.0,
    updatedAt = 0L,
    defaultPortionId = "$id-half-cup",
    foodUnitName = "Cup",
    nutrients = mapOf(DefaultNutrientData.ENERGY_TYPE_ID to 150.0),
    portions = listOf(
        FoodPortionData(
            id = "$id-half-cup",
            foodItemId = id,
            label = "Serving",
            quantity = 0.5,
            foodUnitId = "unit-cup",
            basisPortionId = null,
            multiplier = null,
            updatedAt = 0L,
            foodUnitName = "Cup",
            foodUnitAbbreviation = "cup",
            nutrients = previewFoodNutrients("$id-half-cup")
        ),
        FoodPortionData(
            id = "$id-cup",
            foodItemId = id,
            label = "Serving",
            quantity = 1.0,
            foodUnitId = "unit-cup",
            basisPortionId = "$id-half-cup",
            multiplier = 2.0,
            updatedAt = 0L,
            foodUnitName = "Cup",
            foodUnitAbbreviation = "cup",
            nutrients = previewFoodNutrients("$id-cup", scale = 2.0)
        )
    )
)

@Preview(name = "Log Food Entry - Brand & Description", widthDp = 800, heightDp = 900)
@Composable
fun MealEntryDialogLogFoodPreview() {
    HealthCoachTheme {
        MealEntryDialog(
            initialDate = LocalDate(2023, 1, 5),
            initialMealTime = MealTime.BREAKFAST,
            foodItem = portionEntryPreviewFood(
                id = "item_1",
                name = "Rolled Oats",
                brand = "Quaker",
                description = "Old fashioned whole grain oats"
            ),
            availableNutrients = portionEntryPreviewNutrientTypes,
            isWide = true,
            onConfirm = {},
            onDismiss = {}
        )
    }
}

@Preview(name = "Edit Meal Entry - Custom Portion", widthDp = 800, heightDp = 900)
@Composable
fun MealEntryDialogEditEntryPreview() {
    HealthCoachTheme {
        MealEntryDialog(
            existingMealEntry = MealEntryData(
                id = "entry_1",
                date = LocalDate(2023, 1, 5),
                mealTime = MealTime.LUNCH,
                foodId = "item_2",
                foodName = "Greek Yogurt Plain",
                foodDescription = "Non-fat plain Greek yogurt",
                brand = "Kirkland",
                portionLabelSnapshot = "Serving",
                portionQuantitySnapshot = 0.75,
                portionMeasureUnitIdSnapshot = "unit-cup",
                portionMeasureUnitNameSnapshot = "Cup",
                portionMeasureUnitAbbreviationSnapshot = "cup",
                portionMultiplier = 1.5,
                updatedAt = 0L,
                totalCaloriesSnapshot = 225.0,
                nutrients = listOf(
                    NutrientValueData(
                        nutrientTypeId = "nutrient-total-fat",
                        nutrientUnitId = "nutrient-unit-g",
                        consumedValue = 4.5
                    ),
                    NutrientValueData(
                        nutrientTypeId = "nutrient-total-carbohydrate",
                        nutrientUnitId = "nutrient-unit-g",
                        consumedValue = 40.5
                    ),
                    NutrientValueData(
                        nutrientTypeId = "nutrient-protein",
                        nutrientUnitId = "nutrient-unit-g",
                        consumedValue = 7.5
                    )
                )
            ),
            foodItem = portionEntryPreviewFood(
                id = "item_2",
                name = "Greek Yogurt Plain",
                brand = "Kirkland",
                description = "Non-fat plain Greek yogurt"
            ),
            availableNutrients = portionEntryPreviewNutrientTypes,
            isWide = true,
            onConfirm = {},
            onDismiss = {},
            onEditFoodItemClick = { _ -> }
        )
    }
}

@Preview(name = "Log Food Entry - Minimal Metadata", widthDp = 800, heightDp = 900)
@Composable
fun MealEntryDialogMinimalFoodPreview() {
    HealthCoachTheme {
        MealEntryDialog(
            initialDate = LocalDate(2023, 1, 5),
            initialMealTime = MealTime.MIDDAY_SNACK,
            foodItem = portionEntryPreviewFood(
                id = "item_3",
                name = "Banana",
                brand = null,
                description = null
            ),
            availableNutrients = portionEntryPreviewNutrientTypes,
            isWide = true,
            onConfirm = {},
            onDismiss = {}
        )
    }
}
