package com.lbthomas.healthcoach.features.foodjournal.ui.search

import com.lbthomas.healthcoach.features.foodjournal.data.OnlineFoodSearchItem
import kotlin.test.Test
import kotlin.test.assertEquals

class OnlineFoodSearchPresentationTest {

    @Test
    fun providerTabsKeepStableOrderAndShowZeroResultCounts() {
        val tabs = onlineFoodProviderTabs(
            listOf(
                onlineItem("usda", "usda-1"),
                onlineItem(OPEN_FOOD_FACTS_PROVIDER, "off-1"),
                onlineItem("usda", "usda-2")
            )
        )

        assertEquals(
            listOf("Open Food Facts (1)", "USDA (2)"),
            tabs.map { "${it.label} (${it.resultCount})" }
        )
        val emptyTabs = onlineFoodProviderTabs(emptyList())
        assertEquals("Open Food Facts", emptyTabs.first().label)
        assertEquals(0, emptyTabs.first().resultCount)
    }

    @Test
    fun filteringShowsOnlyTheSelectedProvidersItems() {
        val offItem = onlineItem(OPEN_FOOD_FACTS_PROVIDER, "off-1")
        val usdaItem = onlineItem("usda", "usda-1")
        val results = listOf(offItem, usdaItem)

        assertEquals(listOf(offItem), filterOnlineFoodResults(results, OPEN_FOOD_FACTS_PROVIDER))
        assertEquals(listOf(usdaItem), filterOnlineFoodResults(results, "usda"))
        assertEquals(emptyList(), filterOnlineFoodResults(results, "unknown"))
    }

    private fun onlineItem(provider: String, sourceItemId: String) = OnlineFoodSearchItem(
        provider = provider,
        sourceItemId = sourceItemId,
        name = sourceItemId
    )
}