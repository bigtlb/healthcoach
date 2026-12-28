package com.lbthomas.healthcoach.features.foodjournal.data

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import com.lbthomas.healthcoach.Database
import com.lbthomas.healthcoach.foodjournal.data.MealEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

internal class MealNutritionProjection(private val database: Database) {
    fun observeSources(): Flow<LiveFoodNutritionSources> = combine(
        database.foodItemQueries.selectAll().asFlow().mapToList(Dispatchers.IO),
        database.foodPortionQueries.selectAll().asFlow().mapToList(Dispatchers.IO),
        database.foodNutrientQueries.selectAll().asFlow().mapToList(Dispatchers.IO),
        database.nutrientTypeQueries.selectAll().asFlow().mapToList(Dispatchers.IO),
        database.nutrientUnitQueries.selectAll().asFlow().mapToList(Dispatchers.IO)
    ) { foods, portions, nutrients, nutrientTypes, nutrientUnits ->
        LiveFoodNutritionSources(
            foodItemIds = foods.mapTo(hashSetOf()) { it.id },
            portionsById = portions.associate { portion ->
                portion.id to LiveFoodPortion(
                    foodItemId = portion.foodItemId,
                    basisPortionId = portion.basisPortionId,
                    multiplier = portion.multiplier
                )
            },
            nutrientsByPortionId = nutrients.groupBy { it.foodPortionId }.mapValues { (_, rows) ->
                rows.map { nutrient ->
                    LiveFoodNutrient(
                        nutrientTypeId = nutrient.nutrientTypeId,
                        nutrientUnitId = nutrient.nutrientUnitId,
                        value = nutrient.value_
                    )
                }
            },
            defaultUnitsByNutrientTypeId = nutrientTypes.associate { it.id to it.defaultUnitId },
            unitCodesById = nutrientUnits.associate { it.id to it.code }
        )
    }

    fun project(entry: MealEntry, sources: LiveFoodNutritionSources): List<NutrientValueData> {
        val foodId = entry.foodId ?: return emptyList()
        if (foodId !in sources.foodItemIds) return emptyList()
        val selectedPortionId = entry.foodPortionId ?: return emptyList()
        val selectedPortion = sources.portionsById[selectedPortionId]
            ?.takeIf { it.foodItemId == foodId }
            ?: return emptyList()
        val basisPortionId = selectedPortion.basisPortionId ?: selectedPortionId
        if (sources.portionsById[basisPortionId]
                ?.let { it.foodItemId == foodId && it.basisPortionId == null } != true
        ) return emptyList()
        val portionMultiplier = if (selectedPortion.basisPortionId == null) {
            1.0
        } else {
            selectedPortion.multiplier?.takeIf { it.isFinite() && it > 0.0 } ?: return emptyList()
        }
        val mealMultiplier = entry.portionMultiplier.takeIf { it.isFinite() && it > 0.0 } ?: return emptyList()

        return sources.nutrientsByPortionId[basisPortionId].orEmpty().mapNotNull { nutrient ->
            if (nutrient.nutrientTypeId == DefaultNutrientData.ENERGY_TYPE_ID) return@mapNotNull null
            val defaultUnitId = sources.defaultUnitsByNutrientTypeId[nutrient.nutrientTypeId]
                ?: return@mapNotNull null
            val sourceUnitCode = sources.unitCodesById[nutrient.nutrientUnitId] ?: return@mapNotNull null
            val defaultUnitCode = sources.unitCodesById[defaultUnitId] ?: return@mapNotNull null
            val normalizedValue = try {
                convertNutrientValueByCode(nutrient.value, sourceUnitCode, defaultUnitCode)
            } catch (_: IllegalArgumentException) {
                return@mapNotNull null
            }
            val consumedValue = normalizedValue * portionMultiplier * mealMultiplier
            if (!consumedValue.isFinite()) return@mapNotNull null
            NutrientValueData(
                nutrientTypeId = nutrient.nutrientTypeId,
                nutrientUnitId = defaultUnitId,
                consumedValue = consumedValue
            )
        }
    }
}

internal data class LiveFoodPortion(
    val foodItemId: String,
    val basisPortionId: String?,
    val multiplier: Double?
)

internal data class LiveFoodNutrient(
    val nutrientTypeId: String,
    val nutrientUnitId: String,
    val value: Double
)

internal data class LiveFoodNutritionSources(
    val foodItemIds: Set<String>,
    val portionsById: Map<String, LiveFoodPortion>,
    val nutrientsByPortionId: Map<String, List<LiveFoodNutrient>>,
    val defaultUnitsByNutrientTypeId: Map<String, String>,
    val unitCodesById: Map<String, String>
)

internal fun convertNutrientValueByCode(value: Double, fromCode: String, toCode: String): Double {
    if (fromCode == toCode) return value
    val fromMassScale = when (fromCode) {
        "g" -> 1.0
        "mg" -> 0.001
        "mcg" -> 0.000001
        else -> null
    }
    val toMassScale = when (toCode) {
        "g" -> 1.0
        "mg" -> 0.001
        "mcg" -> 0.000001
        else -> null
    }
    if (fromMassScale != null && toMassScale != null) return value * fromMassScale / toMassScale
    if (fromCode == "kcal" && toCode == "kJ") return value * 4.184
    if (fromCode == "kJ" && toCode == "kcal") return value / 4.184
    throw IllegalArgumentException("Cannot convert nutrient unit '$fromCode' to '$toCode'.")
}