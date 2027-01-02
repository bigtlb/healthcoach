package com.lbthomas.healthcoach.features.foodjournal

import com.lbthomas.healthcoach.features.foodjournal.data.InMemoryOnlineFoodSearchCache
import com.lbthomas.healthcoach.features.foodjournal.data.OnlineFoodDetails
import com.lbthomas.healthcoach.features.foodjournal.data.OnlineFoodSourceDetailResponse
import com.lbthomas.healthcoach.features.foodjournal.data.OnlineFoodSourceSearchResponse
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OnlineFoodSearchCacheTest {

    @Test
    fun searchCacheEvictsLeastRecentlyUsedEntryAtCapacity() {
        val events = mutableListOf<String>()
        val cache = InMemoryOnlineFoodSearchCache(logEvent = { events.add(it) })
        repeat(32) { index -> cache.putSearch("provider", "query-$index", searchResponse("query-$index")) }

        assertNotNull(cache.getSearch("provider", "query-0"))
        cache.putSearch("provider", "query-32", searchResponse("query-32"))

        assertNotNull(cache.getSearch("provider", "query-0"))
        assertNull(cache.getSearch("provider", "query-1"))
        assertNotNull(cache.getSearch("provider", "query-32"))
        assertTrue(events.contains("Online food cache hit type=search provider=provider"))
        assertTrue(
            events.contains(
                "Online food cache eviction type=search provider=provider reason=capacity capacity=32"
            )
        )
    }

    @Test
    fun detailCacheHasItsOwnBoundAndDoesNotEvictSearchEntries() {
        val events = mutableListOf<String>()
        val cache = InMemoryOnlineFoodSearchCache(logEvent = { events.add(it) })
        cache.putSearch("provider", "oats", searchResponse("oats"))
        repeat(128) { index -> cache.putDetails("provider", "item-$index", detailResponse("item-$index")) }
        cache.putDetails("provider", "item-128", detailResponse("item-128"))

        assertNotNull(cache.getSearch("provider", "oats"))
        assertNull(cache.getDetails("provider", "item-0"))
        assertEquals("item-128", cache.getDetails("provider", "item-128")?.details?.name)
        assertTrue(
            events.contains(
                "Online food cache eviction type=detail provider=provider reason=capacity capacity=128"
            )
        )
    }

    @Test
    fun searchAndDetailEntriesExpireAfterTheirTimeToLive() {
        var now = 1_000L
        val events = mutableListOf<String>()
        val cache = InMemoryOnlineFoodSearchCache(
            timeToLiveMillis = 100L,
            nowMillis = { now },
            logEvent = { events.add(it) }
        )
        cache.putSearch("provider", "oats", searchResponse("oats"))
        cache.putDetails("provider", "item-1", detailResponse("Rolled oats"))

        now += 100L

        assertNull(cache.getSearch("provider", "oats"))
        assertNull(cache.getDetails("provider", "item-1"))
        assertEquals(2, events.count { "reason=ttl" in it })
    }

    private fun searchResponse(query: String) = OnlineFoodSourceSearchResponse(statusCode = 200, errorReason = query)

    private fun detailResponse(name: String) = OnlineFoodSourceDetailResponse(
        statusCode = 200,
        details = OnlineFoodDetails(name = name)
    )
}