package com.lbthomas.healthcoach.features.foodjournal.ui.foodeditor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.lbthomas.healthcoach.features.foodjournal.data.DefaultNutrientData
import com.lbthomas.healthcoach.features.foodjournal.data.NutrientTypeData
import com.lbthomas.healthcoach.features.foodjournal.ui.components.NutrientValuesTable
import com.lbthomas.healthcoach.features.foodjournal.ui.components.buildNutrientDisplayRows
import com.lbthomas.healthcoach.features.foodjournal.ui.components.foodItemNutrientPreviewAmounts
import com.lbthomas.healthcoach.features.foodjournal.ui.formatCalories

@Composable
internal fun FoodPortionDefinitionSection(
    selectedPortion: FoodPortionDraft,
    basisPortions: List<FoodPortionDraft>,
    unitMenuOptions: List<String>,
    portionLabelOptions: List<String>,
    availableNutrients: List<NutrientTypeData>,
    imeAction: ImeAction,
    keyboardActions: KeyboardActions,
    unitDropdownExpanded: Boolean,
    onUnitDropdownExpandedChange: (Boolean) -> Unit,
    portionLabelDropdownExpanded: Boolean,
    onPortionLabelDropdownExpandedChange: (Boolean) -> Unit,
    basisSelectorExpanded: Boolean,
    onBasisSelectorExpandedChange: (Boolean) -> Unit,
    onPortionChange: (FoodPortionDraft) -> Unit,
    onSelectUnit: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val suggestionsBringIntoViewRequester = remember { BringIntoViewRequester() }
    LaunchedEffect(portionLabelDropdownExpanded, portionLabelOptions.size) {
        if (portionLabelDropdownExpanded && portionLabelOptions.isNotEmpty()) {
            suggestionsBringIntoViewRequester.bringIntoView()
        }
    }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = selectedPortion.label,
            onValueChange = { onPortionChange(selectedPortion.copy(label = it)) },
            label = { Text("Portion label *") },
            placeholder = { Text("Serving, slice, package") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Words,
                imeAction = imeAction
            ),
            keyboardActions = keyboardActions,
            trailingIcon = {
                IconButton(onClick = {
                    onPortionLabelDropdownExpandedChange(!portionLabelDropdownExpanded)
                }) {
                    ExposedDropdownMenuDefaults.TrailingIcon(expanded = portionLabelDropdownExpanded)
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { focusState ->
                    if (focusState.isFocused) onPortionLabelDropdownExpandedChange(true)
                }
                .onPreviewKeyEvent { keyEvent ->
                    if (keyEvent.type == KeyEventType.KeyDown &&
                        keyEvent.key == Key.DirectionDown && !portionLabelDropdownExpanded
                    ) {
                        onPortionLabelDropdownExpandedChange(true)
                        true
                    } else {
                        false
                    }
                }
        )
        if (portionLabelDropdownExpanded && portionLabelOptions.isNotEmpty()) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .bringIntoViewRequester(suggestionsBringIntoViewRequester),
                shape = MaterialTheme.shapes.extraSmall,
                tonalElevation = 2.dp
            ) {
                LazyColumn(modifier = Modifier.heightIn(max = 240.dp)) {
                    items(portionLabelOptions) { label ->
                        DropdownMenuItem(
                            text = { Text(label) },
                            onClick = {
                                onPortionChange(selectedPortion.copy(label = label))
                                onPortionLabelDropdownExpandedChange(false)
                            }
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val parsedQuantity = selectedPortion.quantityText.toDoubleOrNull()
            val isQuantityValid = parsedQuantity != null && parsedQuantity.isFinite() && parsedQuantity > 0.0
            OutlinedTextField(
                value = selectedPortion.quantityText,
                onValueChange = { onPortionChange(selectedPortion.copy(quantityText = it)) },
                label = { Text("Qty") },
                placeholder = { Text("Optional") },
                singleLine = true,
                isError = selectedPortion.quantityText.isNotEmpty() &&
                    (!isQuantityValid || selectedPortion.foodUnitName.isBlank()),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = imeAction),
                keyboardActions = keyboardActions,
                modifier = Modifier.weight(1f)
            )
            ExposedDropdownMenuBox(
                expanded = unitDropdownExpanded,
                onExpandedChange = onUnitDropdownExpandedChange,
                modifier = Modifier.weight(1.5f)
            ) {
                OutlinedTextField(
                    value = selectedPortion.foodUnitName,
                    onValueChange = {},
                    label = { Text("Unit") },
                    placeholder = {
                        Text(if (selectedPortion.quantityText.isBlank()) "No measure" else "Select unit")
                    },
                    readOnly = true,
                    singleLine = true,
                    isError = if (selectedPortion.quantityText.isBlank()) {
                        selectedPortion.foodUnitName.isNotBlank()
                    } else {
                        isQuantityValid && selectedPortion.foodUnitName.isBlank()
                    },
                    trailingIcon = {
                        ExposedDropdownMenuDefaults.TrailingIcon(expanded = unitDropdownExpanded)
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Text,
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = imeAction
                    ),
                    keyboardActions = keyboardActions,
                    modifier = Modifier
                        .fillMaxWidth()
                        .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                )
                ExposedDropdownMenu(
                    expanded = unitDropdownExpanded,
                    onDismissRequest = { onUnitDropdownExpandedChange(false) }
                ) {
                    unitMenuOptions.forEach { unit ->
                        DropdownMenuItem(text = { Text(unit) }, onClick = { onSelectUnit(unit) })
                    }
                }
            }
        }

        if (selectedPortion.basisPortionId != null) {
            val basis = basisPortions.firstOrNull { it.id == selectedPortion.basisPortionId }
            if (basisPortions.size > 1) {
                ExposedDropdownMenuBox(
                    expanded = basisSelectorExpanded,
                    onExpandedChange = onBasisSelectorExpandedChange,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = basis?.let(::foodPortionOptionTitle).orEmpty(),
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Derived from basis") },
                        trailingIcon = {
                            ExposedDropdownMenuDefaults.TrailingIcon(expanded = basisSelectorExpanded)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                    )
                    ExposedDropdownMenu(
                        expanded = basisSelectorExpanded,
                        onDismissRequest = { onBasisSelectorExpandedChange(false) }
                    ) {
                        basisPortions.forEach { basisOption ->
                            DropdownMenuItem(
                                text = { Text(foodPortionOptionTitle(basisOption)) },
                                onClick = {
                                    onPortionChange(selectedPortion.copy(basisPortionId = basisOption.id))
                                    onBasisSelectorExpandedChange(false)
                                }
                            )
                        }
                    }
                }
            } else {
                Text(
                    "Derived from ${basis?.let(::foodPortionOptionTitle) ?: "missing basis"}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            OutlinedTextField(
                value = selectedPortion.multiplierText,
                onValueChange = { onPortionChange(selectedPortion.copy(multiplierText = it)) },
                label = { Text("Multiplier from basis *") },
                singleLine = true,
                isError = selectedPortion.multiplierText.isNotBlank() &&
                    (selectedPortion.multiplierText.toDoubleOrNull()?.let { !it.isFinite() || it <= 0.0 } != false),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = imeAction),
                keyboardActions = keyboardActions,
                modifier = Modifier.fillMaxWidth()
            )
            val previewAmounts = foodPortionDraftNutrients(selectedPortion, basisPortions + selectedPortion)
                ?.let { foodItemNutrientPreviewAmounts(it, availableNutrients, 1.0) }
                .orEmpty()
            val calories = previewAmounts[DefaultNutrientData.ENERGY_TYPE_ID]?.value
            Row(
                modifier = Modifier.fillMaxWidth().testTag("derived_portion_calories"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "Calories (kcal)",
                    modifier = Modifier.weight(1.2f),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                )
                Text(
                    calories?.let(::formatCalories) ?: "—",
                    modifier = Modifier.weight(0.75f),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                )
                Spacer(Modifier.width(44.dp))
            }
            FoodEditorNutritionRule()
            NutrientValuesTable(rows = buildNutrientDisplayRows(availableNutrients, previewAmounts))
        }
    }
}

@Preview(name = "Food Portion Definition", widthDp = 600, heightDp = 600, showBackground = true)
@Composable
private fun FoodPortionDefinitionSectionPreview() {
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
        NutrientTypeData("protein", "PROCNT", "Protein", 1, "CORE", null, "g", "g")
    )
    val basis = FoodPortionDraft(
        id = "basis",
        label = "100 g",
        quantityText = "100",
        foodUnitId = "gram",
        foodUnitName = "grams",
        basisPortionId = null,
        multiplierText = "",
        nutrientInputs = mapOf(DefaultNutrientData.ENERGY_TYPE_ID to "120", "protein" to "4.5")
    )
    MaterialTheme {
        Surface {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                FoodPortionDefinitionSection(
                    selectedPortion = FoodPortionDraft(
                        id = "serving",
                        label = "Serving",
                        quantityText = "30",
                        foodUnitId = "gram",
                        foodUnitName = "grams",
                        basisPortionId = basis.id,
                        multiplierText = "0.3",
                        nutrientInputs = emptyMap()
                    ),
                    basisPortions = listOf(basis),
                    unitMenuOptions = listOf("No measure", "grams", "cup"),
                    portionLabelOptions = listOf("Serving", "Cup", "Slice"),
                    availableNutrients = nutrients,
                    imeAction = ImeAction.Next,
                    keyboardActions = KeyboardActions.Default,
                    unitDropdownExpanded = false,
                    onUnitDropdownExpandedChange = {},
                    portionLabelDropdownExpanded = false,
                    onPortionLabelDropdownExpandedChange = {},
                    basisSelectorExpanded = false,
                    onBasisSelectorExpandedChange = {},
                    onPortionChange = {},
                    onSelectUnit = {}
                )
            }
        }
    }
}