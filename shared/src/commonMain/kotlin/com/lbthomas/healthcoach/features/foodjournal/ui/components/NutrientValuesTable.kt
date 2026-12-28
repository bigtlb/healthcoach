package com.lbthomas.healthcoach.features.foodjournal.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.lbthomas.healthcoach.features.foodjournal.data.DefaultNutrientData
import com.lbthomas.healthcoach.features.foodjournal.data.FoodNutrientData
import com.lbthomas.healthcoach.features.foodjournal.data.NutrientValueData
import com.lbthomas.healthcoach.features.foodjournal.data.NutrientTypeData
import com.lbthomas.healthcoach.features.foodjournal.ui.formatAmountUpToOneDecimal
import com.lbthomas.healthcoach.features.foodjournal.ui.formatWholeAmountUp
import kotlin.math.roundToInt

internal data class NutrientDisplayAmount(
    val value: Double,
    val unitAbbreviation: String
)

internal data class NutrientDisplayRow(
    val nutrientTypeId: String,
    val label: String,
    val value: Double,
    val unitAbbreviation: String,
    val indentation: Int,
    val isPrimary: Boolean,
    val percentDailyValue: Int?
)

internal fun existingMealEntryNutrientPreviewAmounts(
    nutrients: List<NutrientValueData>,
    nutrientTypes: List<NutrientTypeData>,
    originalMultiplier: Double,
    previewMultiplier: Double
): Map<String, NutrientDisplayAmount> {
    if (!originalMultiplier.isFinite() || originalMultiplier <= 0.0 ||
        !previewMultiplier.isFinite() || previewMultiplier <= 0.0
    ) return emptyMap()

    val scale = previewMultiplier / originalMultiplier
    val typesById = nutrientTypes.associateBy { it.id }
    return nutrients.associate { nutrient ->
        val type = typesById[nutrient.nutrientTypeId]
        val unit = type?.defaultUnitAbbreviation
            ?: DefaultNutrientData.Units.firstOrNull { it.id == nutrient.nutrientUnitId }?.abbreviation.orEmpty()
        nutrient.nutrientTypeId to NutrientDisplayAmount(nutrient.consumedValue * scale, unit)
    }
}

internal fun foodPortionNutrientPreviewAmounts(
    nutrients: List<FoodNutrientData>,
    nutrientTypes: List<NutrientTypeData>,
    multiplier: Double
): Map<String, NutrientDisplayAmount> {
    if (!multiplier.isFinite() || multiplier <= 0.0) return emptyMap()

    val typesById = nutrientTypes.associateBy { it.id }
    return nutrients.associate { nutrient ->
        val unit = nutrient.nutrientUnitAbbreviation
            ?: typesById[nutrient.nutrientTypeId]?.defaultUnitAbbreviation.orEmpty()
        nutrient.nutrientTypeId to NutrientDisplayAmount(nutrient.value * multiplier, unit)
    }
}

internal fun foodItemNutrientPreviewAmounts(
    nutrients: Map<String, Double>,
    nutrientTypes: List<NutrientTypeData>,
    multiplier: Double
): Map<String, NutrientDisplayAmount> {
    if (!multiplier.isFinite() || multiplier <= 0.0) return emptyMap()

    val typesById = nutrientTypes.associateBy { it.id }
    return nutrients.mapValues { (typeId, value) ->
        NutrientDisplayAmount(value * multiplier, typesById[typeId]?.defaultUnitAbbreviation.orEmpty())
    }
}

internal fun dailyNutrientDisplayAmounts(
    nutrientTotals: Map<String, Double>,
    nutrientTypes: List<NutrientTypeData>
): Map<String, NutrientDisplayAmount> {
    val typesById = nutrientTypes.associateBy { it.id }
    return nutrientTotals.mapValues { (typeId, value) ->
        NutrientDisplayAmount(value, typesById[typeId]?.defaultUnitAbbreviation.orEmpty())
    }
}

internal fun buildNutrientDisplayRows(
    nutrientTypes: List<NutrientTypeData>,
    amounts: Map<String, NutrientDisplayAmount>
): List<NutrientDisplayRow> {
    val typesById = nutrientTypes.associateBy { it.id }
    return amounts.mapNotNull { (typeId, amount) ->
        if (!amount.value.isFinite()) return@mapNotNull null
        val type = typesById[typeId]
        val dailyValue = if (type != null && type.defaultUnitAbbreviation == amount.unitAbbreviation) {
            DefaultNutrientData.DailyValues.firstOrNull { it.nutrientTypeId == typeId }
        } else null
        val percentDailyValue = dailyValue?.let {
            if (it.referenceValue > 0.0 && amount.value >= 0.0) {
                (amount.value / it.referenceValue * 100.0).roundToInt()
            } else null
        }
        NutrientDisplayRow(
            nutrientTypeId = typeId,
            label = type?.name ?: typeId,
            value = amount.value,
            unitAbbreviation = amount.unitAbbreviation,
            indentation = type?.let { nutrientIndentation(it, typesById) } ?: 0,
            isPrimary = type?.displayGroup == "CORE" && type.parentTypeId == null,
            percentDailyValue = percentDailyValue
        )
    }.sortedWith(compareBy<NutrientDisplayRow> { typesById[it.nutrientTypeId]?.displayOrder ?: Long.MAX_VALUE }
        .thenBy { it.label })
}

internal fun formatNutrientAmount(value: Double, isEnergy: Boolean): String =
    if (isEnergy) formatWholeAmountUp(value) else formatAmountUpToOneDecimal(value)

private fun nutrientIndentation(
    type: NutrientTypeData,
    typesById: Map<String, NutrientTypeData>
): Int {
    var parentId = type.parentTypeId
    val visited = mutableSetOf(type.id)
    var depth = 0
    while (parentId != null && visited.add(parentId)) {
        val parent = typesById[parentId] ?: break
        depth++
        parentId = parent.parentTypeId
    }
    return depth
}

@Composable
internal fun NutrientValuesTable(
    rows: List<NutrientDisplayRow>,
    title: String = "Nutrient amounts",
    modifier: Modifier = Modifier
) {
    if (rows.isEmpty()) return

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("meal_nutrient_summary"),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Nutrient", modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelSmall)
            Text(
                "Amount",
                modifier = Modifier.widthIn(min = 88.dp),
                style = MaterialTheme.typography.labelSmall,
                textAlign = TextAlign.End
            )
            Text(
                "%DV*",
                modifier = Modifier.widthIn(min = 48.dp),
                style = MaterialTheme.typography.labelSmall,
                textAlign = TextAlign.End
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        rows.forEach { row ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("meal_nutrient_${row.nutrientTypeId}"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = row.label,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = (row.indentation * 16).dp),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = if (row.isPrimary) FontWeight.SemiBold else FontWeight.Normal
                )
                Text(
                    text = formatNutrientAmount(
                        value = row.value,
                        isEnergy = row.nutrientTypeId == DefaultNutrientData.ENERGY_TYPE_ID
                    ) +
                        row.unitAbbreviation.takeIf(String::isNotBlank)?.let { " $it" }.orEmpty(),
                    modifier = Modifier.widthIn(min = 88.dp),
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.End
                )
                Text(
                    text = row.percentDailyValue?.let { "$it%" }.orEmpty(),
                    modifier = Modifier.widthIn(min = 48.dp),
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.End
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
        Text(
            "* Percentages use fixed U.S. FDA Daily Values, not personal goals.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}