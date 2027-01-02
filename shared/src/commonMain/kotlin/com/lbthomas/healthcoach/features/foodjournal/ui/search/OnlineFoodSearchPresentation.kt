package com.lbthomas.healthcoach.features.foodjournal.ui.search

import com.lbthomas.healthcoach.features.foodjournal.data.OnlineFoodSearchItem

internal const val OPEN_FOOD_FACTS_PROVIDER = "openfoodfacts"
private const val USDA_PROVIDER = "usda"

internal data class OnlineFoodProviderTab(
    val provider: String,
    val label: String,
    val resultCount: Int
)

internal fun onlineFoodProviderTabs(results: List<OnlineFoodSearchItem>): List<OnlineFoodProviderTab> = listOf(
    OnlineFoodProviderTab(
        provider = OPEN_FOOD_FACTS_PROVIDER,
        label = "Open Food Facts",
        resultCount = results.count { it.provider == OPEN_FOOD_FACTS_PROVIDER }
    ),
    OnlineFoodProviderTab(
        provider = USDA_PROVIDER,
        label = "USDA",
        resultCount = results.count { it.provider == USDA_PROVIDER }
    )
)

internal fun filterOnlineFoodResults(
    results: List<OnlineFoodSearchItem>,
    provider: String
): List<OnlineFoodSearchItem> = results.filter { it.provider == provider }