package com.lbthomas.healthcoach.features.foodjournal.ui.search

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FoodSearchQueryHistoryTest {
    @Test
    fun previousAndNextNavigateHistoryAndRestoreDraft() {
        val history = FoodSearchQueryHistory()
        history.record("  oatmeal ")
        history.record("Double Backyard")

        assertEquals("Double Backyard", history.previous("current draft"))
        assertEquals("oatmeal", history.previous("ignored draft"))
        assertEquals("oatmeal", history.previous("ignored draft"))
        assertEquals("Double Backyard", history.next())
        assertEquals("current draft", history.next())
        assertNull(history.next())
    }

    @Test
    fun historyMovesDuplicateToNewestAndRemainsBounded() {
        val history = FoodSearchQueryHistory(maxEntries = 2)
        history.record("first")
        history.record("second")
        history.record(" first ")
        history.record("third")

        assertEquals("third", history.previous(""))
        assertEquals("first", history.previous(""))
        assertEquals("first", history.previous(""))
    }

    @Test
    fun onlineResultsHeaderIncludesQueryForEmptyResults() {
        assertEquals("Online results (0) - Double Backyard", onlineFoodResultsHeaderText(0, " Double Backyard "))
    }
}