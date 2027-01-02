package com.lbthomas.healthcoach.features.foodjournal.ui.foodeditor

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import com.lbthomas.healthcoach.features.foodjournal.data.DefaultNutrientData
import com.lbthomas.healthcoach.features.foodjournal.data.FoodCodeData
import com.lbthomas.healthcoach.features.foodjournal.data.FoodItemData
import com.lbthomas.healthcoach.features.foodjournal.data.FoodNutrientData
import com.lbthomas.healthcoach.features.foodjournal.data.FoodPortionData
import com.lbthomas.healthcoach.features.foodjournal.data.FoodUnitData
import com.lbthomas.healthcoach.features.foodjournal.data.NutrientTypeData
import com.lbthomas.healthcoach.features.foodjournal.data.roundCaloriesUp
import kotlin.math.round

internal fun selectAllText(value: TextFieldValue): TextFieldValue =
    value.copy(selection = TextRange(0, value.text.length))

internal fun requestFocusFromKeyboard(
    setKeyboardNavigationPending: () -> Unit,
    requestFocus: () -> Unit
) {
    setKeyboardNavigationPending()
    requestFocus()
}

internal data class NutrientFieldKeyboardNavigation(
    val imeAction: ImeAction,
    val nextFieldIndex: Int?
)

internal fun nutrientFieldKeyboardNavigation(fieldCount: Int): List<NutrientFieldKeyboardNavigation> =
    List(fieldCount) { index ->
        val nextFieldIndex = (index + 1).takeIf { it < fieldCount }
        NutrientFieldKeyboardNavigation(
            imeAction = if (nextFieldIndex == null) ImeAction.Done else ImeAction.Next,
            nextFieldIndex = nextFieldIndex
        )
    }

internal fun newFoodItemDraft(name: String): FoodItemData = FoodItemData(
    id = "",
    name = name,
    unitName = "Serving",
    unitQuantity = null,
    caloriesPerUnit = 0.0,
    updatedAt = 0L,
    portionLabel = "Serving"
)

internal data class FoodPortionDraft(
    val id: String,
    val label: String,
    val quantityText: String,
    val foodUnitId: String?,
    val foodUnitName: String,
    val basisPortionId: String?,
    val multiplierText: String,
    val nutrientInputs: Map<String, String>
)

internal fun initialFoodPortionDrafts(foodItem: FoodItemData): List<FoodPortionDraft> =
    foodItem.portions.map { portion ->
        FoodPortionDraft(
            id = portion.id,
            label = portion.label,
            quantityText = portion.quantity?.toFoodQuantityText().orEmpty(),
            foodUnitId = portion.foodUnitId,
            foodUnitName = portion.foodUnitName.orEmpty(),
            basisPortionId = portion.basisPortionId,
            multiplierText = portion.multiplier?.toFoodQuantityText().orEmpty(),
            nutrientInputs = if (portion.basisPortionId == null) {
                portion.nutrients.associate { nutrient ->
                    nutrient.nutrientTypeId to (if (nutrient.nutrientTypeId == DefaultNutrientData.ENERGY_TYPE_ID) {
                        roundCaloriesUp(nutrient.value)
                    } else {
                        nutrient.value
                    }).toFoodQuantityText()
                }
            } else {
                emptyMap()
            }
        )
    }.ifEmpty {
        listOf(
            FoodPortionDraft(
                id = foodItem.defaultPortionId.orEmpty(),
                label = initialFoodPortionLabel(foodItem, foodItem.id.isBlank() || foodItem.id == "0"),
                quantityText = foodItem.unitQuantity?.toFoodQuantityText().orEmpty(),
                foodUnitId = null,
                foodUnitName = foodItem.foodUnitName.orEmpty(),
                basisPortionId = null,
                multiplierText = "",
                nutrientInputs = foodItem.nutrients.let { values ->
                    val withEnergy = if (
                        (foodItem.id.isNotBlank() && foodItem.id != "0") || foodItem.caloriesPerUnit > 0.0
                    ) {
                        values + (com.lbthomas.healthcoach.features.foodjournal.data.DefaultNutrientData.ENERGY_TYPE_ID to foodItem.caloriesPerUnit)
                    } else {
                        values
                    }
                    withEnergy.mapValues { (typeId, value) ->
                        (if (typeId == DefaultNutrientData.ENERGY_TYPE_ID) roundCaloriesUp(value) else value)
                            .toFoodQuantityText()
                    }
                }
            )
        )
    }

internal fun newFoodPortionDraft(
    id: String,
    basisPortionId: String? = null,
    multiplier: String = "1"
): FoodPortionDraft = FoodPortionDraft(
    id = id,
    label = "Serving",
    quantityText = "",
    foodUnitId = null,
    foodUnitName = "",
    basisPortionId = basisPortionId,
    multiplierText = if (basisPortionId == null) "" else multiplier,
    nutrientInputs = emptyMap()
)

internal fun foodPortionDraftNutrients(
    portion: FoodPortionDraft,
    portions: List<FoodPortionDraft>
): Map<String, Double>? {
    if (portion.basisPortionId == null) return parseNutrientAmounts(portion.nutrientInputs)
    val multiplier = portion.multiplierText.toDoubleOrNull()
        ?.takeIf { it.isFinite() && it > 0.0 } ?: return null
    val basis = portions.firstOrNull { it.id == portion.basisPortionId } ?: return null
    if (basis.basisPortionId != null) return null
    val values = parseNutrientAmounts(basis.nutrientInputs) ?: return null
    if (values.isEmpty()) return null
    val scaled = values.mapValues { (_, value) -> value * multiplier }
    return scaled.takeIf { result -> result.values.all { it.isFinite() && it >= 0.0 } }
}

internal fun canMakeFoodPortionReference(
    portion: FoodPortionDraft,
    portions: List<FoodPortionDraft>
): Boolean = foodPortionReferenceNutrientInputs(portion, portions) != null

internal fun makeFoodPortionReference(
    portion: FoodPortionDraft,
    portions: List<FoodPortionDraft>,
    referencePortionId: String
): List<FoodPortionDraft>? {
    if (referencePortionId.isBlank() || portions.any { it.id == referencePortionId }) return null
    val referenceNutrients = foodPortionReferenceNutrientInputs(portion, portions) ?: return null
    val quantity = portion.quantityText.toDoubleOrNull() ?: return null
    val reference = FoodPortionDraft(
        id = referencePortionId,
        label = "100 g",
        quantityText = "100",
        foodUnitId = portion.foodUnitId,
        foodUnitName = portion.foodUnitName,
        basisPortionId = null,
        multiplierText = "",
        nutrientInputs = referenceNutrients
    )
    val derivedPortion = portion.copy(
        basisPortionId = referencePortionId,
        multiplierText = (quantity / 100.0).toFoodQuantityText(),
        nutrientInputs = emptyMap()
    )
    return portions.map { if (it.id == portion.id) derivedPortion else it } + reference
}

private fun foodPortionReferenceNutrientInputs(
    portion: FoodPortionDraft,
    portions: List<FoodPortionDraft>
): Map<String, String>? {
    if (portions.none { it.id == portion.id } || !isGramFoodUnit(portion.foodUnitName)) return null
    if (portions.any(::isHundredGramBasis) || portions.any { it.id != portion.id && it.basisPortionId == portion.id }) {
        return null
    }
    val quantity = portion.quantityText.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 } ?: return null
    val scale = 100.0 / quantity
    val multiplier = quantity / 100.0
    if (!scale.isFinite() || scale <= 0.0 || !multiplier.isFinite() || multiplier <= 0.0) return null
    val nutrients = foodPortionDraftNutrients(portion, portions)?.takeIf { it.isNotEmpty() } ?: return null
    val referenceNutrients = nutrients.mapValues { (_, value) -> round(value * scale * 100.0) / 100.0 }
    if (referenceNutrients.values.any { !it.isFinite() || it < 0.0 }) return null
    return referenceNutrients.mapValues { (_, value) -> value.toFoodQuantityText() }
}

private fun isHundredGramBasis(portion: FoodPortionDraft): Boolean =
    portion.basisPortionId == null &&
        portion.quantityText.toDoubleOrNull() == 100.0 &&
        isGramFoodUnit(portion.foodUnitName)

private fun isGramFoodUnit(unitName: String): Boolean =
    unitName.trim().equals("g", ignoreCase = true) ||
        unitName.trim().equals("gram", ignoreCase = true) ||
        unitName.trim().equals("grams", ignoreCase = true)

internal fun isFoodPortionDraftValid(
    portion: FoodPortionDraft,
    portions: List<FoodPortionDraft>
): Boolean {
    if (portion.label.isBlank() || !isOptionalFoodMeasurementValid(portion.quantityText, portion.foodUnitName)) {
        return false
    }
    if (portion.basisPortionId == null) {
        val nutrients = parseNutrientAmounts(portion.nutrientInputs) ?: return false
        return nutrients.isNotEmpty()
    }
    val multiplier = portion.multiplierText.toDoubleOrNull() ?: return false
    return multiplier.isFinite() && multiplier > 0.0 && foodPortionDraftNutrients(portion, portions) != null
}

internal fun isFoodPortionDeletable(portionId: String, portions: List<FoodPortionDraft>): Boolean =
    portions.size > 1 && portions.none { it.basisPortionId == portionId }

internal fun buildFoodItemDraft(
    foodItem: FoodItemData,
    name: String,
    brand: String,
    description: String,
    foodCodes: List<String>,
    availableFoodCodes: List<FoodCodeData>,
    portionDrafts: List<FoodPortionDraft>,
    defaultPortionId: String,
    availableUnits: List<FoodUnitData>,
    availableNutrients: List<NutrientTypeData>
): FoodItemData? {
    if (name.isBlank() || portionDrafts.isEmpty()) return null
    val duplicateCodes = findDuplicateFoodCodes(foodCodes, availableFoodCodes, foodItem.id)
    if (foodCodes.any { it.trim() in duplicateCodes }) return null
    if (!portionDrafts.all { isFoodPortionDraftValid(it, portionDrafts) }) return null

    val defaultPortion = portionDrafts.firstOrNull { it.id == defaultPortionId } ?: return null
    val defaultNutrients = foodPortionDraftNutrients(defaultPortion, portionDrafts) ?: return null
    val calories = defaultNutrients[DefaultNutrientData.ENERGY_TYPE_ID]
        ?.takeIf { it.isFinite() && it >= 0.0 }
        ?.let(::roundCaloriesUp)
        ?: return null
    val nutrientTypeIds = availableNutrients.mapTo(hashSetOf(), NutrientTypeData::id)
    val savedPortions = portionDrafts.map { portion ->
        val unitName = portion.foodUnitName.trim().takeIf(String::isNotEmpty)
        val unitId = unitName?.let { name ->
            availableUnits.firstOrNull { it.name.equals(name, ignoreCase = true) }?.id ?: portion.foodUnitId
        }
        val nutrientValues = if (portion.basisPortionId == null) {
            parseNutrientAmounts(portion.nutrientInputs).orEmpty().mapValues { (typeId, value) ->
                if (typeId == DefaultNutrientData.ENERGY_TYPE_ID) roundCaloriesUp(value) else value
            }
        } else {
            emptyMap()
        }
        FoodPortionData(
            id = portion.id,
            foodItemId = foodItem.id,
            label = portion.label.trim(),
            quantity = portion.quantityText.toDoubleOrNull(),
            foodUnitId = unitId,
            basisPortionId = portion.basisPortionId,
            multiplier = portion.basisPortionId?.let { portion.multiplierText.toDoubleOrNull() },
            updatedAt = foodItem.portions.firstOrNull { it.id == portion.id }?.updatedAt ?: foodItem.updatedAt,
            foodUnitName = unitName,
            nutrients = nutrientValues.map { (typeId, value) ->
                val existingNutrient = foodItem.portions
                    .firstOrNull { it.id == portion.id }
                    ?.nutrients
                    ?.firstOrNull { it.nutrientTypeId == typeId }
                val existingValue = existingNutrient?.value?.let {
                    if (typeId == DefaultNutrientData.ENERGY_TYPE_ID) roundCaloriesUp(it) else it
                }
                FoodNutrientData(
                    id = "",
                    foodPortionId = portion.id,
                    nutrientTypeId = typeId,
                    nutrientUnitId = availableNutrients.firstOrNull { it.id == typeId }?.defaultUnitId.orEmpty(),
                    value = value,
                    provenanceId = if (existingValue == value) {
                        existingNutrient?.provenanceId ?: DefaultNutrientData.USER_PROVENANCE_ID
                    } else {
                        DefaultNutrientData.USER_PROVENANCE_ID
                    },
                    updatedAt = foodItem.updatedAt
                )
            }
        )
    }
    val defaultValuesForFood = defaultNutrients.filterKeys { it in nutrientTypeIds }

    return foodItem.copy(
        name = name.trim(),
        brand = brand.trim().ifEmpty { null },
        description = description.trim().ifEmpty { null },
        upc = foodCodes.map(String::trim).firstOrNull(String::isNotEmpty),
        foodCodes = foodCodes.map(String::trim).filter(String::isNotEmpty).distinct(),
        nutrients = defaultValuesForFood.filterKeys { it != DefaultNutrientData.ENERGY_TYPE_ID },
        unitName = defaultPortion.label.trim(),
        portionLabel = defaultPortion.label.trim(),
        foodUnitName = defaultPortion.foodUnitName.trim().ifEmpty { null },
        unitQuantity = defaultPortion.quantityText.toDoubleOrNull(),
        caloriesPerUnit = calories,
        defaultPortionId = defaultPortionId,
        portions = savedPortions
    )
}

internal fun foodPortionOptionTitle(portion: FoodPortionDraft): String = buildString {
    append(portion.label.ifBlank { "Portion" })
    val quantity = portion.quantityText.trim()
    val unit = portion.foodUnitName.trim()
    if (quantity.isNotEmpty() || unit.isNotEmpty()) {
        append(" · ")
        if (quantity.isNotEmpty()) append(quantity)
        if (quantity.isNotEmpty() && unit.isNotEmpty()) append(' ')
        if (unit.isNotEmpty()) append(unit)
    }
}

private fun Double.toFoodQuantityText(): String =
    if (this % 1.0 == 0.0) toLong().toString() else toString()

internal fun initialFoodPortionLabel(foodItem: FoodItemData, isNew: Boolean): String =
    if (isNew) "Serving" else foodItem.portionLabel.ifBlank { foodItem.unitName }

internal fun isOptionalFoodMeasurementValid(quantityText: String, unitName: String): Boolean {
    if (quantityText.isBlank()) return unitName.isBlank()
    val quantity = quantityText.toDoubleOrNull() ?: return false
    return quantity.isFinite() && quantity > 0.0 && unitName.isNotBlank()
}

internal fun parseNutrientAmounts(fields: Map<String, String>): Map<String, Double>? {
    val amounts = mutableMapOf<String, Double>()
    fields.forEach { (nutrientTypeId, text) ->
        if (text.isBlank()) return@forEach
        val amount = text.toDoubleOrNull() ?: return null
        if (!amount.isFinite() || amount < 0.0) return null
        amounts[nutrientTypeId] = amount
    }
    return amounts
}

internal fun findDuplicateFoodCodes(
    enteredCodes: List<String>,
    existingCodes: List<FoodCodeData>,
    currentFoodItemId: String
): Set<String> {
    val codesOwnedByOtherFoods = existingCodes
        .asSequence()
        .filter { it.foodItemId != currentFoodItemId }
        .map { it.value }
        .toSet()
    return enteredCodes
        .asSequence()
        .map(String::trim)
        .filter(String::isNotEmpty)
        .filter { it in codesOwnedByOtherFoods }
        .toSet()
}

internal fun appendScannedFoodCode(foodCodes: List<String>, scannedCode: String): List<String> {
    val code = scannedCode.trim().takeIf(String::isNotEmpty) ?: return foodCodes
    if (foodCodes.any { it.trim() == code }) return foodCodes

    val emptyIndex = foodCodes.indexOfFirst(String::isBlank)
    return if (emptyIndex >= 0) {
        foodCodes.toMutableList().also { it[emptyIndex] = code }
    } else {
        foodCodes + code
    }
}