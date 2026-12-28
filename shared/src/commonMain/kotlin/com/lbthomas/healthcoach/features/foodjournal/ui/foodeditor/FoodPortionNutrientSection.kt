package com.lbthomas.healthcoach.features.foodjournal.ui.foodeditor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.lbthomas.healthcoach.features.foodjournal.data.DefaultNutrientData
import com.lbthomas.healthcoach.features.foodjournal.data.NutrientTypeData

@Composable
internal fun FoodPortionNutrientSection(
    selectedPortion: FoodPortionDraft,
    availableNutrients: List<NutrientTypeData>,
    imeAction: ImeAction,
    keyboardActions: KeyboardActions,
    keyboardNavigationPending: State<Boolean>,
    onKeyboardFocusRequested: () -> Unit,
    onKeyboardFocusConsumed: () -> Unit,
    onPortionChange: (FoodPortionDraft) -> Unit,
    modifier: Modifier = Modifier
) {
    if (selectedPortion.basisPortionId != null) return

    val coreNutrients = remember(availableNutrients) {
        availableNutrients
            .filter { it.displayGroup == "CORE" && it.id != DefaultNutrientData.ENERGY_TYPE_ID }
            .sortedBy { it.displayOrder }
    }
    val vitaminsAndMinerals = remember(availableNutrients) {
        availableNutrients
            .filter { it.displayGroup == "VITAMIN_MINERAL" }
            .sortedBy { it.displayOrder }
    }
    val coreNavigation = remember(coreNutrients) { nutrientFieldKeyboardNavigation(coreNutrients.size) }
    val vitaminNavigation = remember(vitaminsAndMinerals) {
        nutrientFieldKeyboardNavigation(vitaminsAndMinerals.size)
    }
    val coreFocusRequesters = remember(coreNutrients) { List(coreNutrients.size) { FocusRequester() } }
    val vitaminFocusRequesters = remember(vitaminsAndMinerals) {
        List(vitaminsAndMinerals.size) { FocusRequester() }
    }
    val keyboardController = LocalSoftwareKeyboardController.current
    val quantity = selectedPortion.quantityText.toDoubleOrNull()
    val isUnitQuantityValid = quantity != null && quantity.isFinite() && quantity > 0.0

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FoodEditorNutritionHeader()
        val energyText = selectedPortion.nutrientInputs[DefaultNutrientData.ENERGY_TYPE_ID].orEmpty()
        val energyFieldValue = rememberNutrientAmountFieldValue(energyText)
        val energyIsInvalid = energyText.isNotBlank() &&
            (energyText.toDoubleOrNull()?.let { !it.isFinite() || it < 0.0 } != false)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Calories (kcal)", modifier = Modifier.weight(1.2f), fontWeight = FontWeight.Bold)
            OutlinedTextField(
                value = energyFieldValue.value,
                onValueChange = { fieldValue ->
                    energyFieldValue.value = fieldValue
                    onPortionChange(
                        selectedPortion.copy(
                            nutrientInputs = selectedPortion.nutrientInputs +
                                (DefaultNutrientData.ENERGY_TYPE_ID to fieldValue.text)
                        )
                    )
                },
                placeholder = { Text("0") },
                singleLine = true,
                isError = energyIsInvalid,
                supportingText = {
                    if (energyIsInvalid) Text("Enter a non-negative number.")
                },
                textStyle = androidx.compose.material3.LocalTextStyle.current.copy(fontWeight = FontWeight.Bold),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = imeAction),
                keyboardActions = keyboardActions,
                modifier = Modifier
                    .weight(0.75f)
                    .testTag("nutrient_energy")
                    .onFocusChanged { focusState ->
                        if (focusState.isFocused && keyboardNavigationPending.value) {
                            energyFieldValue.value = selectAllText(energyFieldValue.value)
                            onKeyboardFocusConsumed()
                        }
                    }
            )
            Spacer(Modifier.width(44.dp))
        }
        FoodEditorNutritionRule()
        Text(
            when {
                isUnitQuantityValid && selectedPortion.foodUnitName.isNotBlank() ->
                    "${selectedPortion.quantityText} ${selectedPortion.foodUnitName} (${selectedPortion.label})"
                selectedPortion.quantityText.isBlank() && selectedPortion.foodUnitName.isBlank() ->
                    "${selectedPortion.label} with no measurement conversion"
                else -> "Enter both a positive quantity and measure unit, or leave both blank"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Text("Additional nutrition", style = MaterialTheme.typography.titleSmall)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Nutrition for ${foodPortionOptionTitle(selectedPortion)}", style = MaterialTheme.typography.titleSmall)
            FoodEditorNutritionHeader()
            coreNutrients.forEachIndexed { index, type ->
                val navigation = coreNavigation[index]
                NutrientAmountField(
                    type = type,
                    value = selectedPortion.nutrientInputs[type.id].orEmpty(),
                    imeAction = navigation.imeAction,
                    focusRequester = coreFocusRequesters[index],
                    onNext = {
                        requestFocusFromKeyboard(
                            setKeyboardNavigationPending = onKeyboardFocusRequested,
                            requestFocus = {
                                navigation.nextFieldIndex?.let { coreFocusRequesters[it].requestFocus() }
                            }
                        )
                    },
                    onDone = { keyboardController?.hide() },
                    keyboardNavigationPending = keyboardNavigationPending,
                    onKeyboardFocusConsumed = onKeyboardFocusConsumed,
                    onValueChange = { value ->
                        onPortionChange(
                            selectedPortion.copy(nutrientInputs = selectedPortion.nutrientInputs + (type.id to value))
                        )
                    }
                )
            }
        }

        FoodEditorNutritionRule()
        Text("Vitamins and minerals", style = MaterialTheme.typography.titleSmall)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            FoodEditorNutritionHeader()
            vitaminsAndMinerals.forEachIndexed { index, type ->
                val navigation = vitaminNavigation[index]
                NutrientAmountField(
                    type = type,
                    value = selectedPortion.nutrientInputs[type.id].orEmpty(),
                    imeAction = navigation.imeAction,
                    focusRequester = vitaminFocusRequesters[index],
                    onNext = {
                        requestFocusFromKeyboard(
                            setKeyboardNavigationPending = onKeyboardFocusRequested,
                            requestFocus = {
                                navigation.nextFieldIndex?.let { vitaminFocusRequesters[it].requestFocus() }
                            }
                        )
                    },
                    onDone = { keyboardController?.hide() },
                    keyboardNavigationPending = keyboardNavigationPending,
                    onKeyboardFocusConsumed = onKeyboardFocusConsumed,
                    onValueChange = { value ->
                        onPortionChange(
                            selectedPortion.copy(nutrientInputs = selectedPortion.nutrientInputs + (type.id to value))
                        )
                    }
                )
            }
        }
    }
}

@Preview(name = "Food Portion Nutrients", widthDp = 600, heightDp = 1000, showBackground = true)
@Composable
private fun FoodPortionNutrientSectionPreview() {
    val nutrients = listOf(
        NutrientTypeData(
            id = DefaultNutrientData.ENERGY_TYPE_ID,
            code = "ENERC_KCAL",
            name = "Energy",
            displayOrder = 0,
            displayGroup = "CORE",
            parentTypeId = null,
            defaultUnitId = "kcal",
            defaultUnitAbbreviation = "kcal"
        ),
        NutrientTypeData("protein", "PROCNT", "Protein", 1, "CORE", null, "g", "g"),
        NutrientTypeData("fiber", "FIBTG", "Dietary fiber", 2, "CORE", null, "g", "g"),
        NutrientTypeData("iron", "FE", "Iron", 3, "VITAMIN_MINERAL", null, "mg", "mg")
    )
    val portion = FoodPortionDraft(
        id = "serving",
        label = "Serving",
        quantityText = "1",
        foodUnitId = "serving",
        foodUnitName = "Serving",
        basisPortionId = null,
        multiplierText = "",
        nutrientInputs = mapOf(
            DefaultNutrientData.ENERGY_TYPE_ID to "150",
            "protein" to "6.5",
            "fiber" to "3",
            "iron" to "1.2"
        )
    )
    MaterialTheme {
        Surface {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                FoodPortionNutrientSection(
                    selectedPortion = portion,
                    availableNutrients = nutrients,
                    imeAction = ImeAction.Next,
                    keyboardActions = KeyboardActions.Default,
                    keyboardNavigationPending = remember { mutableStateOf(false) },
                    onKeyboardFocusRequested = {},
                    onKeyboardFocusConsumed = {},
                    onPortionChange = {}
                )
            }
        }
    }
}