package com.lbthomas.healthcoach.features.foodjournal.ui.journal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.lbthomas.healthcoach.core.enums.MealTime
import com.lbthomas.healthcoach.core.ui.VerticalScrollbarBox
import com.lbthomas.healthcoach.features.foodjournal.data.DailyMealSummaryData
import com.lbthomas.healthcoach.features.foodjournal.data.MealEntryData
import com.lbthomas.healthcoach.features.foodjournal.data.MealTimeGroupData
import kotlinx.datetime.LocalDate

@Composable
fun MealTimeCardList(
    summary: DailyMealSummaryData,
    onAddFoodClick: (MealTime) -> Unit,
    onEditEntryClick: (MealEntryData) -> Unit,
    onDeleteEntryClick: (MealEntryData) -> Unit,
    isWideLayout: Boolean = false,
    modifier: Modifier = Modifier,
    summaryContent: (@Composable () -> Unit)? = null
) {
    val groupMap = summary.mealGroups.associateBy { it.mealTime }
    val listState = rememberLazyListState()

    VerticalScrollbarBox(
        state = listState,
        modifier = modifier.fillMaxSize()
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = if (isWideLayout) 16.dp else 80.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (summaryContent != null) {
                item(key = "daily-summary") {
                    summaryContent()
                }
            }

            items(MealTime.entries.sortedBy { it.order }, key = { it.name }) { mealTime ->
                val group = groupMap[mealTime]
                val entries = group?.entries ?: emptyList()
                val subtotal = group?.subtotalCalories ?: 0.0

                MealTimeSectionCard(
                    mealTime = mealTime,
                    entries = entries,
                    subtotalCalories = subtotal,
                    onAddFoodClick = onAddFoodClick,
                    onEditEntryClick = onEditEntryClick,
                    onDeleteEntryClick = onDeleteEntryClick
                )
            }
        }
    }
}

@Preview(name = "Meal Time Card List - Day View")
@Composable
fun MealTimeCardListPreview() {
    val sampleSummary = DailyMealSummaryData(
        date = LocalDate(2023, 1, 5),
        totalCalories = 880.0,
        mealGroups = listOf(
            MealTimeGroupData(
                mealTime = MealTime.BREAKFAST,
                entries = listOf(
                    MealEntryData(
                        id = "1",
                        date = LocalDate(2023, 1, 5),
                        mealTime = MealTime.BREAKFAST,
                        foodId = "101",
                        foodName = "Rolled Oats",
                        foodDescription = null,
                        brand = "Quaker",
                        portionLabelSnapshot = "Serving",
                        portionQuantitySnapshot = 0.5,
                        portionMeasureUnitIdSnapshot = "unit-cup",
                        portionMeasureUnitNameSnapshot = "Cup",
                        portionMeasureUnitAbbreviationSnapshot = "cup",
                        portionMultiplier = 1.5,
                        updatedAt = 0L,
                        totalCaloriesSnapshot = 225.0
                    )
                ),
                subtotalCalories = 225.0
            ),
            MealTimeGroupData(
                mealTime = MealTime.LUNCH,
                entries = listOf(
                    MealEntryData(
                        id = "2",
                        date = LocalDate(2023, 1, 5),
                        mealTime = MealTime.LUNCH,
                        foodId = "102",
                        foodName = "Chicken Salad Bowl",
                        foodDescription = "Grilled chicken with mixed greens",
                        brand = "Sweetgreen",
                        portionLabelSnapshot = "Bowl",
                        portionQuantitySnapshot = 1.0,
                        portionMultiplier = 1.0,
                        updatedAt = 0L,
                        totalCaloriesSnapshot = 655.0
                    )
                ),
                subtotalCalories = 655.0
            )
        )
    )

    MaterialTheme {
        MealTimeCardList(
            summary = sampleSummary,
            onAddFoodClick = {},
            onEditEntryClick = {},
            onDeleteEntryClick = {},
            modifier = Modifier.padding(16.dp)
        )
    }
}
