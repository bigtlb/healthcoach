package com.lbthomas.healthcoach.features.foodjournal.ui.foodeditor

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import com.lbthomas.healthcoach.features.foodjournal.data.FoodCodeData
import com.lbthomas.healthcoach.features.foodjournal.data.DefaultNutrientData
import com.lbthomas.healthcoach.features.foodjournal.data.FoodItemData
import com.lbthomas.healthcoach.features.foodjournal.ui.components.portionChipAccessibilityLabel
import com.lbthomas.healthcoach.features.foodjournal.ui.dialogs.initialSelectedPortionId
import com.lbthomas.healthcoach.features.foodjournal.ui.dialogs.orderSelectableFoodPortions
import com.lbthomas.healthcoach.features.foodjournal.data.FoodNutrientData
import com.lbthomas.healthcoach.features.foodjournal.data.FoodPortionData
import com.lbthomas.healthcoach.features.foodjournal.data.FoodUnitData
import com.lbthomas.healthcoach.features.foodjournal.data.NutrientTypeData
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FoodEditorInputTest {
    @Test
    fun keyboardFocusSelectionCoversAllExistingText() {
        val value = TextFieldValue("125.5", selection = TextRange(2))

        val selected = selectAllText(value)

        assertEquals("125.5", selected.text)
        assertEquals(TextRange(0, 5), selected.selection)
    }

    @Test
    fun imeNextMarksKeyboardNavigationBeforeMovingFocus() {
        var navigationPending = false
        var navigationWasPendingWhenFocusMoved = false

        requestFocusFromKeyboard(
            setKeyboardNavigationPending = { navigationPending = true },
            requestFocus = { navigationWasPendingWhenFocusMoved = navigationPending }
        )

        assertTrue(navigationWasPendingWhenFocusMoved)
    }

    @Test
    fun nutrientKeyboardNavigationEndsAtEachSectionBoundary() {
        assertEquals(
            listOf(
                NutrientFieldKeyboardNavigation(ImeAction.Next, 1),
                NutrientFieldKeyboardNavigation(ImeAction.Next, 2),
                NutrientFieldKeyboardNavigation(ImeAction.Done, null)
            ),
            nutrientFieldKeyboardNavigation(3)
        )
        assertEquals(
            listOf(
                NutrientFieldKeyboardNavigation(ImeAction.Next, 1),
                NutrientFieldKeyboardNavigation(ImeAction.Done, null)
            ),
            nutrientFieldKeyboardNavigation(2)
        )
        assertEquals(emptyList(), nutrientFieldKeyboardNavigation(0))
    }

    @Test
    fun optionalMeasureRequiresEitherNoFieldsOrAValidPositiveQuantityAndUnit() {
        assertTrue(isOptionalFoodMeasurementValid("", ""))
        assertTrue(isOptionalFoodMeasurementValid("2.5", "Cup"))
        assertFalse(isOptionalFoodMeasurementValid("1", ""))
        assertFalse(isOptionalFoodMeasurementValid("", "Cup"))

        listOf("0", "-1", "NaN", "Infinity", "not a number").forEach { quantity ->
            assertFalse(isOptionalFoodMeasurementValid(quantity, "Cup"))
        }
    }

    @Test
    fun newFoodDraftDefaultsToServingAndExistingFoodLabelIsPreserved() {
        val draft = newFoodItemDraft("Apple")
        assertEquals("Serving", initialFoodPortionLabel(draft, isNew = true))
        assertNull(draft.unitQuantity)
        assertNull(draft.foodUnitName)

        assertEquals(
            "Slice",
            initialFoodPortionLabel(draft.copy(id = "food-1", portionLabel = "Slice"), isNew = false)
        )
    }

    @Test
    fun blankNutrientsAreOmittedAndExplicitZeroIsRetained() {
        val amounts = parseNutrientAmounts(
            mapOf(
                "nutrient-total-fat" to "",
                "nutrient-total-carbohydrate" to "0",
                "nutrient-protein" to "8.5"
            )
        )

        assertEquals(
            mapOf("nutrient-total-carbohydrate" to 0.0, "nutrient-protein" to 8.5),
            amounts
        )
    }

    @Test
    fun invalidNegativeAndNonFiniteNutrientAmountsAreRejected() {
        assertNull(parseNutrientAmounts(mapOf("nutrient-protein" to "not a number")))
        assertNull(parseNutrientAmounts(mapOf("nutrient-protein" to "-1")))
        assertNull(parseNutrientAmounts(mapOf("nutrient-protein" to "NaN")))
        assertNull(parseNutrientAmounts(mapOf("nutrient-protein" to "Infinity")))
    }


    @Test
    fun derivedPortionDefaultsToOneAndUsesSelectedBasisValues() {
        val basis = FoodPortionDraft(
            id = "basis",
            label = "100 g",
            quantityText = "100",
            foodUnitId = "grams",
            foodUnitName = "grams",
            basisPortionId = null,
            multiplierText = "",
            nutrientInputs = mapOf("nutrient-energy" to "200", "nutrient-protein" to "10")
        )
        val derived = newFoodPortionDraft("derived", basisPortionId = basis.id)
        val portions = listOf(basis, derived)

        assertEquals("1", derived.multiplierText)
        assertTrue(isFoodPortionDraftValid(derived, portions))
        assertEquals(
            mapOf("nutrient-energy" to 200.0, "nutrient-protein" to 10.0),
            foodPortionDraftNutrients(derived, portions)
        )
        assertFalse(isFoodPortionDeletable(basis.id, portions))
        assertTrue(isFoodPortionDeletable(derived.id, portions))

        val secondBasis = basis.copy(id = "other-basis", nutrientInputs = mapOf("nutrient-energy" to "120"))
        val changedBasis = derived.copy(basisPortionId = secondBasis.id)
        assertEquals(
            mapOf("nutrient-energy" to 120.0),
            foodPortionDraftNutrients(changedBasis, listOf(basis, secondBasis, changedBasis))
        )
        assertFalse(isFoodPortionDraftValid(changedBasis.copy(multiplierText = "0"), listOf(basis, secondBasis)))
        assertNull(foodPortionDraftNutrients(derived.copy(multiplierText = "1e308"), portions))
    }

    @Test
    fun makeReferenceCreatesHundredGramBasisAndPreservesCurrentPortionNutrition() {
        val current = FoodPortionDraft(
            id = "portion-current",
            label = "Serving",
            quantityText = "50",
            foodUnitId = "unit-grams",
            foodUnitName = "grams",
            basisPortionId = null,
            multiplierText = "",
            nutrientInputs = mapOf("nutrient-energy" to "120", "nutrient-protein" to "6")
        )

        assertTrue(canMakeFoodPortionReference(current, listOf(current)))
        val updatedPortions = makeFoodPortionReference(current, listOf(current), "portion-reference")!!
        val updatedCurrent = updatedPortions.first { it.id == current.id }
        val reference = updatedPortions.first { it.id == "portion-reference" }

        assertEquals("100 g", reference.label)
        assertEquals("100", reference.quantityText)
        assertEquals(mapOf("nutrient-energy" to "240", "nutrient-protein" to "12"), reference.nutrientInputs)
        assertEquals(reference.id, updatedCurrent.basisPortionId)
        assertEquals("0.5", updatedCurrent.multiplierText)
        assertTrue(updatedCurrent.nutrientInputs.isEmpty())
        assertEquals(
            mapOf("nutrient-energy" to 120.0, "nutrient-protein" to 6.0),
            foodPortionDraftNutrients(updatedCurrent, updatedPortions)
        )
    }

    @Test
    fun makeReferenceRoundsProjectedNutrientsToTwoDecimalPlaces() {
        val current = FoodPortionDraft(
            id = "portion-current",
            label = "Serving",
            quantityText = "3",
            foodUnitId = "unit-grams",
            foodUnitName = "grams",
            basisPortionId = null,
            multiplierText = "",
            nutrientInputs = mapOf("nutrient-energy" to "10", "nutrient-protein" to "1")
        )

        val reference = makeFoodPortionReference(current, listOf(current), "portion-reference")!!
            .first { it.id == "portion-reference" }

        assertEquals(
            mapOf("nutrient-energy" to "333.33", "nutrient-protein" to "33.33"),
            reference.nutrientInputs
        )
    }

    @Test
    fun makeReferenceRequiresGramQuantityAndNoExistingReferenceOrDependents() {
        val current = FoodPortionDraft(
            id = "portion-current",
            label = "Serving",
            quantityText = "50",
            foodUnitId = "unit-grams",
            foodUnitName = "grams",
            basisPortionId = null,
            multiplierText = "",
            nutrientInputs = mapOf("nutrient-energy" to "120")
        )

        assertFalse(canMakeFoodPortionReference(current.copy(foodUnitName = "Cup"), listOf(current)))
        assertFalse(canMakeFoodPortionReference(current.copy(quantityText = "0"), listOf(current)))
        assertFalse(
            canMakeFoodPortionReference(
                current,
                listOf(current, current.copy(id = "existing-reference", quantityText = "100"))
            )
        )
        assertFalse(
            canMakeFoodPortionReference(
                current,
                listOf(current, newFoodPortionDraft("dependent", basisPortionId = current.id))
            )
        )
    }

    @Test
    fun duplicateCodesAreRejectedOnlyWhenOwnedByAnotherFood() {
        val existingCodes = listOf(
            FoodCodeData("code-a", "food-a", "000123", 100L),
            FoodCodeData("code-b", "food-b", "market-alias", 100L)
        )

        assertEquals(setOf("000123"), findDuplicateFoodCodes(listOf("000123", "new-code"), existingCodes, "food-b"))
        assertEquals(emptySet(), findDuplicateFoodCodes(listOf("market-alias"), existingCodes, "food-b"))
    }

    @Test
    fun foodEditorBuildsValidatedSaveModelOutsideTheComposable() {
        val foodItem = newFoodItemDraft("Original").copy(id = "food-a", updatedAt = 42L)
        val portion = FoodPortionDraft(
            id = "portion-a",
            label = "Cup",
            quantityText = "1",
            foodUnitId = "unit-cup",
            foodUnitName = "Cup",
            basisPortionId = null,
            multiplierText = "",
            nutrientInputs = mapOf("nutrient-energy" to "120.2", "nutrient-protein" to "7.5")
        )
        val nutrients = listOf(
            NutrientTypeData("nutrient-energy", "energy", "Calories", 0, "CORE", null, "unit-kcal", "kcal"),
            NutrientTypeData("nutrient-protein", "protein", "Protein", 50, "CORE", null, "unit-g", "g")
        )

        val saved = buildFoodItemDraft(
            foodItem = foodItem,
            name = " New Food ",
            brand = " Brand ",
            description = " ",
            foodCodes = listOf(" 12345 ", ""),
            availableFoodCodes = emptyList(),
            portionDrafts = listOf(portion),
            defaultPortionId = portion.id,
            availableUnits = listOf(FoodUnitData("unit-cup", "Cup", "cup", false, 1L)),
            availableNutrients = nutrients
        )

        assertEquals("New Food", saved?.name)
        assertEquals("Brand", saved?.brand)
        assertNull(saved?.description)
        assertEquals("12345", saved?.upc)
        assertEquals(121.0, saved?.caloriesPerUnit)
        assertEquals(mapOf("nutrient-protein" to 7.5), saved?.nutrients)
        assertEquals("unit-cup", saved?.portions?.single()?.foodUnitId)
        assertEquals(121.0, saved?.portions?.single()?.nutrients?.first { it.nutrientTypeId == "nutrient-energy" }?.value)
    }

    @Test
    fun foodEditorPreservesImportedNutrientProvenanceUntilValueChanges() {
        val foodItem = FoodItemData(
            id = "online-food",
            name = "Oats",
            unitName = "100 g",
            unitQuantity = 100.0,
            caloriesPerUnit = 389.0,
            updatedAt = 42L,
            defaultPortionId = "portion-a",
            portionLabel = "100 g",
            foodUnitName = "g",
            nutrients = mapOf("nutrient-protein" to 16.9),
            portions = listOf(
                FoodPortionData(
                    id = "portion-a",
                    foodItemId = "online-food",
                    label = "100 g",
                    quantity = 100.0,
                    foodUnitId = "unit-g",
                    basisPortionId = null,
                    multiplier = null,
                    updatedAt = 42L,
                    foodUnitName = "g",
                    nutrients = listOf(
                        FoodNutrientData(
                            "energy-source",
                            "portion-a",
                            "nutrient-energy",
                            "unit-kcal",
                            389.0,
                            DefaultNutrientData.OPEN_FOOD_FACTS_PROVENANCE_ID,
                            42L
                        ),
                        FoodNutrientData(
                            "protein-source",
                            "portion-a",
                            "nutrient-protein",
                            "unit-g",
                            16.9,
                            DefaultNutrientData.OPEN_FOOD_FACTS_PROVENANCE_ID,
                            42L
                        )
                    )
                )
            )
        )
        val portionDraft = FoodPortionDraft(
            id = "portion-a",
            label = "100 g",
            quantityText = "100",
            foodUnitId = "unit-g",
            foodUnitName = "g",
            basisPortionId = null,
            multiplierText = "",
            nutrientInputs = mapOf("nutrient-energy" to "389", "nutrient-protein" to "16.9")
        )
        val nutrientTypes = listOf(
            NutrientTypeData("nutrient-energy", "energy", "Calories", 0, "CORE", null, "unit-kcal", "kcal"),
            NutrientTypeData("nutrient-protein", "protein", "Protein", 50, "CORE", null, "unit-g", "g")
        )
        val saved = buildFoodItemDraft(
            foodItem = foodItem,
            name = "Oats",
            brand = "",
            description = "",
            foodCodes = emptyList(),
            availableFoodCodes = emptyList(),
            portionDrafts = listOf(portionDraft),
            defaultPortionId = portionDraft.id,
            availableUnits = listOf(FoodUnitData("unit-g", "g", "g", false, 1L)),
            availableNutrients = nutrientTypes
        )
        val edited = buildFoodItemDraft(
            foodItem = foodItem,
            name = "Oats",
            brand = "",
            description = "",
            foodCodes = emptyList(),
            availableFoodCodes = emptyList(),
            portionDrafts = listOf(portionDraft.copy(nutrientInputs = portionDraft.nutrientInputs + ("nutrient-protein" to "17"))),
            defaultPortionId = portionDraft.id,
            availableUnits = listOf(FoodUnitData("unit-g", "g", "g", false, 1L)),
            availableNutrients = nutrientTypes
        )

        assertEquals(
            DefaultNutrientData.OPEN_FOOD_FACTS_PROVENANCE_ID,
            saved?.portions?.single()?.nutrients?.first { it.nutrientTypeId == "nutrient-protein" }?.provenanceId
        )
        assertEquals(
            DefaultNutrientData.USER_PROVENANCE_ID,
            edited?.portions?.single()?.nutrients?.first { it.nutrientTypeId == "nutrient-protein" }?.provenanceId
        )
    }

    @Test
    fun foodEditorDoesNotBuildSaveModelForDuplicateCodesOrInvalidNutrients() {
        val foodItem = newFoodItemDraft("Food").copy(id = "food-a")
        val validPortion = FoodPortionDraft(
            id = "portion-a",
            label = "Serving",
            quantityText = "",
            foodUnitId = null,
            foodUnitName = "",
            basisPortionId = null,
            multiplierText = "",
            nutrientInputs = mapOf("nutrient-energy" to "100")
        )

        assertNull(buildFoodItemDraft(
            foodItem = foodItem,
            name = "Food",
            brand = "",
            description = "",
            foodCodes = listOf("12345"),
            availableFoodCodes = listOf(FoodCodeData("code", "food-b", "12345", 1L)),
            portionDrafts = listOf(validPortion),
            defaultPortionId = validPortion.id,
            availableUnits = emptyList(),
            availableNutrients = emptyList()
        ))

        val invalidPortion = validPortion.copy(nutrientInputs = mapOf("nutrient-energy" to "not a number"))
        assertNull(buildFoodItemDraft(
            foodItem = foodItem,
            name = "Food",
            brand = "",
            description = "",
            foodCodes = emptyList(),
            availableFoodCodes = emptyList(),
            portionDrafts = listOf(invalidPortion),
            defaultPortionId = invalidPortion.id,
            availableUnits = emptyList(),
            availableNutrients = listOf(NutrientTypeData("nutrient-energy", "energy", "Calories", 0, "CORE", null, "unit-kcal", "kcal"))
        ))
    }

    @Test
    fun scannedCodeFillsEmptyFieldOrAppendsWithoutDuplicating() {
        assertEquals(listOf("12345", "67890"), appendScannedFoodCode(listOf("", "67890"), " 12345 "))
        assertEquals(listOf("12345"), appendScannedFoodCode(listOf("12345"), "12345"))
        assertEquals(listOf("12345", "67890"), appendScannedFoodCode(listOf("12345"), "67890"))
        assertEquals(listOf("12345"), appendScannedFoodCode(listOf("12345"), "  "))
    }

    @Test
    fun selectablePortionsAreOrderedByLabelThenMeasureUnit() {
        val portions = listOf(
            foodPortion("b-cup", "Serving", "Cup"),
            foodPortion("a-ounce", "Serving", "Ounce"),
            foodPortion("a-gram", "Serving", "Gram"),
            foodPortion("z-each", "Snack", "Each"),
            foodPortion("no-nutrients", "Serving", "Each", hasNutrients = false)
        )

        assertEquals(
            listOf("b-cup", "a-gram", "a-ounce", "z-each"),
            orderSelectableFoodPortions(portions).map { it.id }
        )
    }

    @Test
    fun editingWithoutALinkDoesNotSelectCatalogPortion() {
        val portions = listOf(
            foodPortion("first", "Serving", "Cup"),
            foodPortion("second", "Serving", "Gram"),
            foodPortion("third", "Serving", "Ounce")
        )

        assertNull(
            initialSelectedPortionId(
                existingMealPortionId = null,
                defaultPortionId = "first",
                selectablePortions = portions,
                lastUsedPortionId = "second",
                isEditingExistingMeal = true
            )
        )
    }

    @Test
    fun lastUsedPortionPrecedesDefaultAndInvalidIdsFallBackSafely() {
        val portions = orderSelectableFoodPortions(
            listOf(foodPortion("cup", "Serving", "Cup"), foodPortion("gram", "Serving", "Gram"))
        )

        assertEquals("gram", initialSelectedPortionId(null, "cup", portions, lastUsedPortionId = "gram"))
        assertEquals("cup", initialSelectedPortionId(null, "cup", portions, lastUsedPortionId = "missing"))
        assertEquals("cup", initialSelectedPortionId(null, "missing", portions))
        assertEquals("gram", initialSelectedPortionId(null, "gram", portions))
    }

    @Test
    fun portionAccessibilityLabelMarksDefaultIndependentlyOfSelection() {
        val selectedPortionId = "last-used"
        val defaultPortionId = "default"

        assertEquals("Last used", portionChipAccessibilityLabel("Last used", selectedPortionId, defaultPortionId))
        assertEquals("Standard, default portion", portionChipAccessibilityLabel("Standard", defaultPortionId, defaultPortionId))
    }

    private fun foodPortion(
        id: String,
        label: String,
        foodUnitName: String,
        hasNutrients: Boolean = true
    ) = FoodPortionData(
        id = id,
        foodItemId = "food",
        label = label,
        quantity = 1.0,
        foodUnitId = "unit-$foodUnitName",
        basisPortionId = null,
        multiplier = null,
        updatedAt = 0L,
        foodUnitName = foodUnitName,
        nutrients = if (hasNutrients) listOf(
            FoodNutrientData(
                id = "nutrient-$id",
                foodPortionId = id,
                nutrientTypeId = "energy",
                nutrientUnitId = "kcal",
                value = 10.0,
                provenanceId = "user",
                updatedAt = 0L
            )
        ) else emptyList()
    )


}
