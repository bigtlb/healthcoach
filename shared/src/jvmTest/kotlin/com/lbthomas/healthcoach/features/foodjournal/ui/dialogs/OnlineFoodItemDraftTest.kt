package com.lbthomas.healthcoach.features.foodjournal.ui.dialogs

import com.lbthomas.healthcoach.features.foodjournal.data.DefaultNutrientData
import com.lbthomas.healthcoach.features.foodjournal.data.OnlineFoodDetails
import com.lbthomas.healthcoach.features.foodjournal.data.OnlineFoodPortion
import com.lbthomas.healthcoach.features.foodjournal.data.OnlineFoodSearchItem
import kotlin.test.Test
import kotlin.test.assertEquals

class OnlineFoodItemDraftTest {

    @Test
    fun onlineFoodDetailsPrefillIdentityCodesAndImportedNutrients() {
        val item = OnlineFoodSearchItem(
            provider = "openfoodfacts",
            sourceItemId = "0123456789012",
            name = "Rolled oats",
            brand = "Example Brand",
            barcode = "0123456789012"
        )
        val details = OnlineFoodDetails(
            name = "Rolled oats",
            description = "Whole-grain oats",
            barcodes = listOf("0123456789012"),
            portions = listOf(
                OnlineFoodPortion(
                    label = "100 g",
                    quantity = 100.0,
                    unitName = "g",
                    nutrients = mapOf("nutrient-energy" to 389.0, "nutrient-protein" to 16.9)
                )
            )
        )

        val draft = onlineFoodItemDraft(item, details)

        assertEquals("", draft.id)
        assertEquals("openfoodfacts", draft.sourceProvider)
        assertEquals("0123456789012", draft.sourceItemId)
        assertEquals(listOf("0123456789012"), draft.foodCodes)
        assertEquals(389.0, draft.caloriesPerUnit)
        assertEquals(
            DefaultNutrientData.OPEN_FOOD_FACTS_PROVENANCE_ID,
            draft.portions.single().nutrients.single { it.nutrientTypeId == "nutrient-protein" }.provenanceId
        )
    }

    @Test
    fun onlineFoodDraftKeepsProviderPortionsAndRoundsNutrientsToThreeDecimals() {
        val item = OnlineFoodSearchItem(
            provider = "openfoodfacts",
            sourceItemId = "0123456789012",
            name = "Frozen meal"
        )
        val details = OnlineFoodDetails(
            portions = listOf(
                OnlineFoodPortion(
                    label = "Serving",
                    quantity = 280.0,
                    unitName = "g",
                    nutrients = mapOf("nutrient-energy" to 436.8, "nutrient-total-fat" to 7.05882352941176)
                ),
                OnlineFoodPortion(
                    label = "100 g",
                    quantity = 100.0,
                    unitName = "g",
                    nutrients = mapOf("nutrient-energy" to 156.0)
                )
            )
        )

        val draft = onlineFoodItemDraft(item, details)

        assertEquals(listOf("Serving", "100 g"), draft.portions.map { it.label })
        assertEquals("Serving", draft.portionLabel)
        assertEquals(436.8, draft.caloriesPerUnit)
        assertEquals(
            7.059,
            draft.portions.first().nutrients.single { it.nutrientTypeId == "nutrient-total-fat" }.value
        )
    }
}