package com.lbthomas.healthcoach.features.foodjournal.data

import com.lbthomas.healthcoach.core.enums.MealTime
import kotlinx.datetime.LocalDate

data class FoodUnitData(
    val id: String,
    val name: String,
    val abbreviation: String?,
    val isDefault: Boolean,
    val updatedAt: Long
)

data class FoodItemData(
    val id: String,
    val name: String,
    val brand: String? = null,
    val upc: String? = null,
    val description: String? = null,
    val unitName: String,
    val unitQuantity: Double?,
    val caloriesPerUnit: Double,
    val updatedAt: Long,
    val defaultPortionId: String? = null,
    val portionLabel: String = unitName,
    val foodUnitName: String? = null,
    val foodCodes: List<String> = upc?.let(::listOf) ?: emptyList(),
    val nutrients: Map<String, Double> = emptyMap(),
    val legacyCodeConflicts: List<String> = emptyList(),
    val portions: List<FoodPortionData> = emptyList(),
    val lastUsedPortionId: String? = null,
    val sourceProvider: String? = null,
    val sourceItemId: String? = null
) {
    fun matchesQuery(query: String): Boolean =
        matchesFoodSearchQuery(query, name, brand, description, foodCodes)
}

data class FoodItemSummary(
    val id: String,
    val name: String,
    val brand: String?,
    val description: String?,
    val defaultPortionId: String?,
    val portionLabel: String,
    val portionQuantity: Double?,
    val foodUnitName: String?,
    val caloriesPerUnit: Double,
    val usageCount: Long,
    val lastUsedAt: Long,
    val foodCodes: List<String> = emptyList()
) {
    fun matchesQuery(query: String): Boolean =
        matchesFoodSearchQuery(query, name, brand, description, foodCodes)
}

internal fun nextFoodItemId(items: List<FoodItemSummary>, currentFoodItemId: String): String? {
    val currentIndex = items.indexOfFirst { it.id == currentFoodItemId }
    if (currentIndex == -1) return null
    return items.getOrNull(currentIndex + 1)?.id
}

private fun matchesFoodSearchQuery(
    query: String,
    name: String,
    brand: String?,
    description: String?,
    foodCodes: List<String>
): Boolean {
    if (query.isBlank()) return true
    val tokens = query.trim().lowercase().split(Regex("\\s+")).filter(String::isNotEmpty)
    val searchableFields = listOf(name, brand.orEmpty(), description.orEmpty()) + foodCodes
    val normalizedFields = searchableFields.map(String::lowercase)
    return tokens.all { token -> normalizedFields.any { field -> token in field } }
}

internal fun findUniqueFoodItemByExactCode(
    summaries: List<FoodItemSummary>,
    code: String
): FoodItemSummary? {
    val normalizedCode = code.trim()
    if (normalizedCode.isEmpty()) return null
    return summaries.filter { summary ->
        summary.foodCodes.any { it.equals(normalizedCode, ignoreCase = true) }
    }.singleOrNull()
}

data class FoodPortionData(
    val id: String,
    val foodItemId: String,
    val label: String,
    val quantity: Double?,
    val foodUnitId: String?,
    val basisPortionId: String?,
    val multiplier: Double?,
    val updatedAt: Long,
    val foodUnitName: String? = null,
    val foodUnitAbbreviation: String? = null,
    val nutrients: List<FoodNutrientData> = emptyList()
)

data class FoodCodeData(
    val id: String,
    val foodItemId: String,
    val value: String,
    val updatedAt: Long
)

data class FoodCodeConflictData(
    val id: String,
    val foodItemId: String,
    val value: String,
    val updatedAt: Long
)

data class FoodNutrientData(
    val id: String,
    val foodPortionId: String,
    val nutrientTypeId: String,
    val nutrientUnitId: String,
    val value: Double,
    val provenanceId: String,
    val updatedAt: Long,
    val nutrientUnitAbbreviation: String? = null
)

data class NutrientTypeData(
    val id: String,
    val code: String,
    val name: String,
    val displayOrder: Long,
    val displayGroup: String,
    val parentTypeId: String?,
    val defaultUnitId: String,
    val defaultUnitAbbreviation: String
)

internal fun refreshedMealEntry(
    existingMealEntry: MealEntryData,
    updatedFoodItem: FoodItemData
): MealEntryData? {
    if (existingMealEntry.foodId != updatedFoodItem.id) return null

    val portionsById = updatedFoodItem.portions.associateBy(FoodPortionData::id)
    val portionsWithEnergy = updatedFoodItem.portions.filter { portion ->
        val energySourcePortion = if (portion.basisPortionId == null) {
            portion
        } else {
            portionsById[portion.basisPortionId]
        }
        energySourcePortion != null &&
            energySourcePortion.foodItemId == updatedFoodItem.id &&
            energySourcePortion.basisPortionId == null &&
            (portion.basisPortionId == null || portion.multiplier?.let { it.isFinite() && it > 0.0 } == true) &&
            energySourcePortion.nutrients.any { it.nutrientTypeId == DefaultNutrientData.ENERGY_TYPE_ID }
    }
    val selectedPortion = portionsWithEnergy.firstOrNull { it.id == existingMealEntry.foodPortionId }
        ?: portionsWithEnergy.firstOrNull { it.id == updatedFoodItem.defaultPortionId }
        ?: portionsWithEnergy.sortedWith(
            compareBy<FoodPortionData> { it.label.lowercase() }
                .thenBy { it.foodUnitName.orEmpty().lowercase() }
                .thenBy { it.id }
        ).firstOrNull()
        ?: return null

    return MealEntryData(
        id = "",
        date = existingMealEntry.date,
        mealTime = existingMealEntry.mealTime,
        foodId = updatedFoodItem.id,
        foodPortionId = selectedPortion.id,
        foodName = updatedFoodItem.name,
        foodDescription = updatedFoodItem.description,
        brand = updatedFoodItem.brand,
        portionLabelSnapshot = selectedPortion.label,
        portionQuantitySnapshot = selectedPortion.quantity ?: 1.0,
        portionMeasureUnitIdSnapshot = selectedPortion.foodUnitId,
        portionMeasureUnitNameSnapshot = selectedPortion.foodUnitName,
        portionMeasureUnitAbbreviationSnapshot = selectedPortion.foodUnitAbbreviation,
        portionMultiplier = existingMealEntry.portionMultiplier,
        updatedAt = 0L,
        totalCaloriesSnapshot = existingMealEntry.totalCaloriesSnapshot
    )
}

internal fun MealEntryData.hasSameSavedMealValues(other: MealEntryData): Boolean =
    date == other.date &&
        mealTime == other.mealTime &&
        foodId == other.foodId &&
        foodPortionId == other.foodPortionId &&
        foodName == other.foodName &&
        foodDescription == other.foodDescription &&
        brand == other.brand &&
        portionLabelSnapshot == other.portionLabelSnapshot &&
        portionQuantitySnapshot == other.portionQuantitySnapshot &&
        portionMeasureUnitIdSnapshot == other.portionMeasureUnitIdSnapshot &&
        portionMeasureUnitNameSnapshot == other.portionMeasureUnitNameSnapshot &&
        portionMeasureUnitAbbreviationSnapshot == other.portionMeasureUnitAbbreviationSnapshot &&
        portionMultiplier == other.portionMultiplier &&
        totalCaloriesSnapshot == other.totalCaloriesSnapshot

class DuplicateFoodCodeException(val codeValue: String) : IllegalArgumentException(
    "Food code '$codeValue' is already assigned to another food."
)

data class MealEntryData(
    val id: String,
    val date: LocalDate,
    val mealTime: MealTime,
    val foodId: String? = null,
    val foodPortionId: String? = null,
    val foodName: String,
    val foodDescription: String? = null,
    val brand: String? = null,
    val portionLabelSnapshot: String,
    val portionQuantitySnapshot: Double,
    val portionMeasureUnitIdSnapshot: String? = null,
    val portionMeasureUnitNameSnapshot: String? = null,
    val portionMeasureUnitAbbreviationSnapshot: String? = null,
    val portionMultiplier: Double,
    val updatedAt: Long,
    val totalCaloriesSnapshot: Double,
    val nutrients: List<NutrientValueData> = emptyList()
) {
    val totalCalories: Double
        get() = totalCaloriesSnapshot
}

data class NutrientValueData(
    val nutrientTypeId: String,
    val nutrientUnitId: String,
    val consumedValue: Double
)

data class FoodItemSummarySearchResult(
    val foodItem: FoodItemSummary,
    val relevanceScore: Double
)

data class MealTimeGroupData(
    val mealTime: MealTime,
    val entries: List<MealEntryData>,
    val subtotalCalories: Double
)

data class DailyMealSummaryData(
    val date: LocalDate,
    val totalCalories: Double,
    val mealGroups: List<MealTimeGroupData>,
    val nutrientTotals: Map<String, Double> = emptyMap()
)
