package com.lbthomas.healthcoach.features.foodjournal.ui.dialogs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.lbthomas.healthcoach.core.ui.VerticalScrollbarBox
import com.lbthomas.healthcoach.core.ui.onDialogKeyEvents
import com.lbthomas.healthcoach.core.utils.generateUuid
import com.lbthomas.healthcoach.features.foodjournal.data.DefaultFoodData
import com.lbthomas.healthcoach.features.foodjournal.data.DefaultNutrientData
import com.lbthomas.healthcoach.features.foodjournal.data.FoodCodeData
import com.lbthomas.healthcoach.features.foodjournal.data.FoodItemData
import com.lbthomas.healthcoach.features.foodjournal.data.FoodUnitData
import com.lbthomas.healthcoach.features.foodjournal.data.NutrientTypeData
import com.lbthomas.healthcoach.features.foodjournal.ui.foodeditor.AddFoodPortionDialog
import com.lbthomas.healthcoach.features.foodjournal.ui.foodeditor.DeleteFoodPortionDialog
import com.lbthomas.healthcoach.features.foodjournal.ui.foodeditor.FoodCodesSection
import com.lbthomas.healthcoach.features.foodjournal.ui.foodeditor.FoodDetailsSection
import com.lbthomas.healthcoach.features.foodjournal.ui.foodeditor.FoodPortionDefinitionSection
import com.lbthomas.healthcoach.features.foodjournal.ui.foodeditor.FoodPortionDraft
import com.lbthomas.healthcoach.features.foodjournal.ui.foodeditor.FoodPortionNutrientSection
import com.lbthomas.healthcoach.features.foodjournal.ui.foodeditor.FoodPortionSelectionSection
import com.lbthomas.healthcoach.features.foodjournal.ui.foodeditor.appendScannedFoodCode
import com.lbthomas.healthcoach.features.foodjournal.ui.foodeditor.buildFoodItemDraft
import com.lbthomas.healthcoach.features.foodjournal.ui.foodeditor.makeFoodPortionReference
import com.lbthomas.healthcoach.features.foodjournal.ui.foodeditor.findDuplicateFoodCodes
import com.lbthomas.healthcoach.features.foodjournal.ui.foodeditor.foodPortionDraftNutrients
import com.lbthomas.healthcoach.features.foodjournal.ui.foodeditor.foodPortionOptionTitle
import com.lbthomas.healthcoach.features.foodjournal.ui.foodeditor.initialFoodPortionDrafts
import com.lbthomas.healthcoach.features.foodjournal.ui.foodeditor.isFoodPortionDraftValid
import com.lbthomas.healthcoach.features.foodjournal.ui.foodeditor.newFoodPortionDraft
import com.lbthomas.healthcoach.features.foodjournal.ui.foodeditor.requestFocusFromKeyboard
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield

private val PORTION_LABEL_ONLY_UNITS = setOf(
    "piece", "slice", "package", "bar", "scoop", "can", "bottle", "serving", "container",
    "whole", "box", "jar", "packet", "stick", "clove"
)

@Composable
fun FoodItemEditorDialog(
    foodItem: FoodItemData,
    availableUnits: List<FoodUnitData>,
    availableFoodCodes: List<FoodCodeData> = emptyList(),
    portionLabelSuggestions: List<String> = emptyList(),
    availableNutrients: List<NutrientTypeData> = emptyList(),
    isWide: Boolean = false,
    onConfirm: (FoodItemData) -> Unit,
    onDismiss: () -> Unit,
    onNext: ((FoodItemData) -> Unit)? = null,
    onResolveCodeConflict: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isNew = foodItem.id.isEmpty() || foodItem.id == "0"
    val title = if (isNew) "New Food Item" else "Edit Food Item"

    var name by remember { mutableStateOf(foodItem.name) }
    var brand by remember { mutableStateOf(foodItem.brand ?: "") }
    var description by remember { mutableStateOf(foodItem.description ?: "") }
    var foodCodes by remember { mutableStateOf(foodItem.foodCodes.ifEmpty { listOfNotNull(foodItem.upc) }) }
    var legacyCodeConflicts by remember { mutableStateOf(foodItem.legacyCodeConflicts) }
    val initialPortions = remember(foodItem.id) {
        initialFoodPortionDrafts(foodItem).map { portion ->
            if (portion.id.isBlank()) portion.copy(id = generateUuid()) else portion
        }
    }
    var portionDrafts by remember(foodItem.id) { mutableStateOf(initialPortions) }
    var selectedPortionId by remember(foodItem.id) {
        mutableStateOf(foodItem.defaultPortionId?.takeIf { id -> initialPortions.any { it.id == id } }
            ?: initialPortions.first().id)
    }
    var defaultPortionId by remember(foodItem.id) {
        mutableStateOf(foodItem.defaultPortionId?.takeIf { id -> initialPortions.any { it.id == id } }
            ?: initialPortions.first().id)
    }
    var showAddPortionDialog by remember(foodItem.id) { mutableStateOf(false) }
    var portionToDelete by remember(foodItem.id) { mutableStateOf<String?>(null) }
    var basisSelectorExpanded by remember { mutableStateOf(false) }
    val portionSelectionScope = rememberCoroutineScope()

    val selectedPortion = portionDrafts.firstOrNull { it.id == selectedPortionId } ?: portionDrafts.first()
    val unitOptions = remember(availableUnits) {
        val defaultUnits = DefaultFoodData.DefaultUnits.map { unit ->
            FoodUnitData(unit.id, unit.name, unit.abbreviation, isDefault = false, updatedAt = 0L)
        }
        (availableUnits.ifEmpty { defaultUnits })
            .filterNot { it.name.lowercase() in PORTION_LABEL_ONLY_UNITS }
            .distinctBy { it.name.lowercase() }
            .ifEmpty {
                defaultUnits.filterNot { it.name.lowercase() in PORTION_LABEL_ONLY_UNITS }
            }
    }
    val portionLabelOptions = remember(portionLabelSuggestions) {
        (portionLabelSuggestions.ifEmpty { DefaultNutrientData.PortionLabels })
            .distinct()
            .sortedBy { it.lowercase() }
    }

    fun updatePortion(portionId: String = selectedPortionId, transform: (FoodPortionDraft) -> FoodPortionDraft) {
        portionDrafts = portionDrafts.map { portion ->
            if (portion.id == portionId) transform(portion) else portion
        }
    }

    var unitDropdownExpanded by remember(selectedPortionId) { mutableStateOf(false) }
    var portionLabelDropdownExpanded by remember(selectedPortionId) { mutableStateOf(false) }
    val unitMenuOptions = buildList {
        if (selectedPortion.quantityText.isBlank()) add("No measure")
        addAll(unitOptions.map { it.name })
    }

    fun selectUnit(unitName: String) {
        if (unitName == "No measure") {
            updatePortion { it.copy(foodUnitId = null, foodUnitName = "") }
        } else {
            val unit = unitOptions.firstOrNull { it.name.equals(unitName, ignoreCase = true) }
            updatePortion { it.copy(foodUnitId = unit?.id ?: it.foodUnitId, foodUnitName = unitName) }
        }
        unitDropdownExpanded = false
    }


    val isNameValid = name.isNotBlank()
    val duplicateCodes = remember(foodCodes, availableFoodCodes, foodItem.id) {
        findDuplicateFoodCodes(foodCodes, availableFoodCodes, foodItem.id)
    }
    val isCodesValid = foodCodes.none { it.trim() in duplicateCodes }
    val defaultPortion = portionDrafts.firstOrNull { it.id == defaultPortionId }
    val defaultNutrients = defaultPortion?.let { foodPortionDraftNutrients(it, portionDrafts) }
    val focusManager = LocalFocusManager.current
    val keyboardNavigationPending = remember { mutableStateOf(false) }
    val parsedCalories = defaultNutrients?.get(DefaultNutrientData.ENERGY_TYPE_ID)
    val isCaloriesValid = parsedCalories != null && parsedCalories.isFinite() && parsedCalories >= 0.0
    val isPortionsValid = portionDrafts.all { isFoodPortionDraftValid(it, portionDrafts) }
    val isValid = isNameValid && isCaloriesValid && isPortionsValid && isCodesValid
    val imeAction = if (isValid) ImeAction.Done else ImeAction.Next

    fun buildCurrentDraft(): FoodItemData? {
        if (!isNameValid || !isCaloriesValid || !isPortionsValid || !isCodesValid) return null
        return buildFoodItemDraft(
            foodItem = foodItem,
            name = name,
            brand = brand,
            description = description,
            foodCodes = foodCodes,
            availableFoodCodes = availableFoodCodes,
            portionDrafts = portionDrafts,
            defaultPortionId = defaultPortionId,
            availableUnits = availableUnits,
            availableNutrients = availableNutrients
        )
    }

    fun confirmIfValid() {
        buildCurrentDraft()?.let(onConfirm)
    }

    val keyboardActions = KeyboardActions(
        onNext = {
            requestFocusFromKeyboard(
                setKeyboardNavigationPending = { keyboardNavigationPending.value = true },
                requestFocus = { focusManager.moveFocus(FocusDirection.Next) }
            )
        },
        onDone = { confirmIfValid() }
    )

    val nameInputFocusRequester = remember { FocusRequester() }
    val contentScrollState = rememberScrollState()

    LaunchedEffect(foodItem) {
        yield()
        nameInputFocusRequester.requestFocus()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth(if (isWide) 0.9f else 0.95f)
            .widthIn(max = if (isWide) 1280.dp else 520.dp)
            .then(modifier)
            .testTag("master_food_edit_dialog")
            .onDialogKeyEvents(
                onConfirm = { confirmIfValid() },
                onDismiss = onDismiss,
                onDismissDropdown = {
                    when {
                        unitDropdownExpanded -> {
                            unitDropdownExpanded = false
                            true
                        }
                        portionLabelDropdownExpanded -> {
                            portionLabelDropdownExpanded = false
                            true
                        }
                        basisSelectorExpanded -> {
                            basisSelectorExpanded = false
                            true
                        }
                        else -> false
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
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .widthIn(max = if (isWide) 1160.dp else 520.dp)
                        .fillMaxWidth()
                        .verticalScroll(contentScrollState)
                        .padding(8.dp)
                        .imePadding()
                        .onPreviewKeyEvent { keyEvent ->
                            if (keyEvent.type == KeyEventType.KeyDown && keyEvent.key == Key.Tab) {
                                keyboardNavigationPending.value = true
                            }
                            false
                        }
                        .pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    if (event.type == PointerEventType.Press) {
                                        keyboardNavigationPending.value = false
                                    }
                                }
                            }
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                FoodDetailsSection(
                    name = name,
                    onNameChange = { name = it },
                    brand = brand,
                    onBrandChange = { brand = it },
                    description = description,
                    onDescriptionChange = { description = it },
                    isNameValid = isNameValid,
                    imeAction = imeAction,
                    keyboardActions = keyboardActions,
                    nameInputFocusRequester = nameInputFocusRequester
                )

                FoodCodesSection(
                    foodCodes = foodCodes,
                    duplicateCodes = duplicateCodes,
                    legacyCodeConflicts = legacyCodeConflicts,
                    imeAction = imeAction,
                    keyboardActions = keyboardActions,
                    onCodeChange = { index, value ->
                        foodCodes = foodCodes.toMutableList().also { it[index] = value }
                    },
                    onRemoveCode = { index ->
                        foodCodes = foodCodes.toMutableList().also { it.removeAt(index) }
                    },
                    onAddCode = { foodCodes = foodCodes + "" },
                    onBarcodeScanned = { code -> foodCodes = appendScannedFoodCode(foodCodes, code) },
                    onResolveCodeConflict = { conflict ->
                        onResolveCodeConflict(conflict)
                        foodCodes = (foodCodes + conflict).distinct()
                        legacyCodeConflicts = legacyCodeConflicts.filterNot { it == conflict }
                    }
                )

                FoodPortionSelectionSection(
                    portionDrafts = portionDrafts,
                    selectedPortionId = selectedPortion.id,
                    defaultPortionId = defaultPortionId,
                    onSelectPortion = { selectedPortionId = it },
                    onAddPortion = { showAddPortionDialog = true },
                    onMakeDefault = { defaultPortionId = it },
                    onMakeReference = {
                        makeFoodPortionReference(selectedPortion, portionDrafts, generateUuid())?.let {
                            portionDrafts = it
                        }
                    },
                    onDeletePortion = { portionToDelete = it }
                )

                val basisPortions = portionDrafts.filter { portion ->
                    portion.basisPortionId == null &&
                        foodPortionDraftNutrients(portion, portionDrafts)?.isNotEmpty() == true
                }
                FoodPortionDefinitionSection(
                    selectedPortion = selectedPortion,
                    basisPortions = basisPortions,
                    unitMenuOptions = unitMenuOptions,
                    portionLabelOptions = portionLabelOptions,
                    availableNutrients = availableNutrients,
                    imeAction = imeAction,
                    keyboardActions = keyboardActions,
                    unitDropdownExpanded = unitDropdownExpanded,
                    onUnitDropdownExpandedChange = { unitDropdownExpanded = it },
                    portionLabelDropdownExpanded = portionLabelDropdownExpanded,
                    onPortionLabelDropdownExpandedChange = { portionLabelDropdownExpanded = it },
                    basisSelectorExpanded = basisSelectorExpanded,
                    onBasisSelectorExpandedChange = { basisSelectorExpanded = it },
                    onPortionChange = { updatedPortion ->
                        updatePortion(updatedPortion.id) { updatedPortion }
                    },
                    onSelectUnit = ::selectUnit
                )

                FoodPortionNutrientSection(
                    selectedPortion = selectedPortion,
                    availableNutrients = availableNutrients,
                    imeAction = imeAction,
                    keyboardActions = keyboardActions,
                    keyboardNavigationPending = keyboardNavigationPending,
                    onKeyboardFocusRequested = { keyboardNavigationPending.value = true },
                    onKeyboardFocusConsumed = { keyboardNavigationPending.value = false },
                    onPortionChange = { updatedPortion ->
                        updatePortion(updatedPortion.id) { updatedPortion }
                    }
                )
            }
        }
        },
        confirmButton = {
            TextButton(
                onClick = { confirmIfValid() },
                enabled = isValid
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                onNext?.let { next ->
                    TextButton(
                        onClick = { buildCurrentDraft()?.let(next) },
                        enabled = isValid,
                        modifier = Modifier.testTag("next_food_item")
                    ) {
                        Text("Next")
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
            }
        }
    )

    if (showAddPortionDialog) {
        val availableBases = portionDrafts.filter { portion ->
            portion.basisPortionId == null &&
                foodPortionDraftNutrients(portion, portionDrafts)?.isNotEmpty() == true
        }
        AddFoodPortionDialog(
            basisPortions = availableBases,
            onConfirm = { basisId, multiplier ->
                val newPortion = newFoodPortionDraft(
                    id = generateUuid(),
                    basisPortionId = basisId,
                    multiplier = multiplier
                )
                portionDrafts = portionDrafts + newPortion
                showAddPortionDialog = false
                portionSelectionScope.launch {
                    withFrameNanos { }
                    if (portionDrafts.any { it.id == newPortion.id }) {
                        selectedPortionId = newPortion.id
                    }
                }
            },
            onDismiss = { showAddPortionDialog = false }
        )
    }

    portionToDelete?.let { portionId ->
        val portion = portionDrafts.firstOrNull { it.id == portionId }
        val confirmDelete = {
            val remaining = portionDrafts.filterNot { it.id == portionId }
            portionDrafts = remaining
            if (defaultPortionId == portionId) {
                defaultPortionId = remaining.firstOrNull { it.basisPortionId == null }?.id
                    ?: remaining.first().id
            }
            if (selectedPortionId == portionId) selectedPortionId = defaultPortionId
            portionToDelete = null
        }
        DeleteFoodPortionDialog(
            portionLabel = portion?.let(::foodPortionOptionTitle) ?: "This portion",
            onConfirm = confirmDelete,
            onDismiss = { portionToDelete = null }
        )
    }
}


@Preview(name = "New Food Item Dialog", widthDp = 800, heightDp = 1000, showBackground = true)
@Composable
fun FoodItemEditorDialogNewPreview() {
    FoodItemEditorDialog(
        foodItem = FoodItemData(
            id = "",
            name = "",
            brand = null,
            description = null,
            upc = null,
            unitName = "Cup",
            unitQuantity = 1.0,
            caloriesPerUnit = 0.0,
            updatedAt = 0L
        ),
        availableUnits = listOf(
            FoodUnitData("1", "Cup", "cup", true, 0L),
            FoodUnitData("2", "oz", "oz", false, 0L),
            FoodUnitData("3", "grams", "g", false, 0L),
            FoodUnitData("4", "Tablespoon", "tbsp", false, 0L)
        ),
        onConfirm = {},
        onDismiss = {}
    )
}

@Preview(name = "Edit Food Item - Full Metadata", widthDp = 800, heightDp = 1000, showBackground = true)
@Composable
fun FoodItemEditorDialogEditFullPreview() {
    FoodItemEditorDialog(
        foodItem = FoodItemData(
            id = "1",
            name = "Rolled Oats",
            brand = "Quaker",
            description = "100% whole grain old fashioned oats",
            upc = "030000010402",
            unitName = "Cup",
            unitQuantity = 0.5,
            caloriesPerUnit = 150.0,
            updatedAt = 0L
        ),
        availableUnits = listOf(
            FoodUnitData("1", "Cup", "cup", true, 0L),
            FoodUnitData("2", "oz", "oz", false, 0L),
            FoodUnitData("3", "grams", "g", false, 0L),
            FoodUnitData("4", "Tablespoon", "tbsp", false, 0L)
        ),
        onConfirm = {},
        onDismiss = {}
    )
}

@Preview(name = "Edit Food Item - Minimal Metadata", widthDp = 800, heightDp = 1000, showBackground = true)
@Composable
fun FoodItemEditorDialogEditMinimalPreview() {
    FoodItemEditorDialog(
        foodItem = FoodItemData(
            id = "2",
            name = "Banana",
            brand = null,
            description = null,
            upc = null,
            unitName = "serving",
            unitQuantity = 1.0,
            caloriesPerUnit = 105.0,
            updatedAt = 0L
        ),
        availableUnits = listOf(
            FoodUnitData("1", "Cup", "cup", true, 0L),
            FoodUnitData("2", "oz", "oz", false, 0L),
            FoodUnitData("3", "grams", "g", false, 0L),
            FoodUnitData("4", "Tablespoon", "tbsp", false, 0L)
        ),
        onConfirm = {},
        onDismiss = {}
    )
}
