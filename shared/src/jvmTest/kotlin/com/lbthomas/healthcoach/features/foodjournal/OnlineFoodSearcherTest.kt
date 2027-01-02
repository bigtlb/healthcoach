package com.lbthomas.healthcoach.features.foodjournal

import com.lbthomas.healthcoach.features.foodjournal.data.OnlineFoodDetails
import com.lbthomas.healthcoach.features.foodjournal.data.OnlineFoodSearchItem
import com.lbthomas.healthcoach.features.foodjournal.data.OnlineFoodSearcher
import com.lbthomas.healthcoach.features.foodjournal.data.OnlineFoodSourceAdapter
import com.lbthomas.healthcoach.features.foodjournal.data.OnlineFoodSourceDetailResponse
import com.lbthomas.healthcoach.features.foodjournal.data.OnlineFoodSourceSearchResponse
import com.lbthomas.healthcoach.features.settings.data.SettingsStore
import com.lbthomas.healthcoach.features.settings.data.requestCountsForLastHour
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class OnlineFoodSearcherTest {

    @Test
    fun searchAndDetailsAreCachedAndCountedPerOutboundRequest() = runBlocking {
        val settingsFile = File.createTempFile("online_food_search", ".json")
        try {
            val settingsStore = SettingsStore(settingsFile)
            val adapter = FakeOnlineFoodSourceAdapter()
            val searcher = OnlineFoodSearcher(
                settingsStore = settingsStore,
                adapters = listOf(adapter),
                nowMillis = { 1_704_067_200_000L }
            )

            val first = searcher.search("  rolled oats ")
            val repeated = searcher.search("rolled oats")
            assertEquals(first, repeated)
            assertEquals(1, adapter.searchCalls)

            val details = searcher.loadDetails(first.single())
            assertEquals("Rolled oats", details?.name)
            assertEquals(details, searcher.loadDetails(first.single()))
            assertEquals(1, adapter.detailCalls)

            assertEquals(mapOf(adapter.host to 2), searcher.sessionRequestCounts.value)
            val onlineSearch = settingsStore.settings.value.onlineSearch
            assertEquals(2, onlineSearch.dailyRequestCounts.getValue(adapter.host).requestCount)
            assertEquals(2, onlineSearch.requestCountsForLastHour(1_704_067_200_000L).getValue(adapter.host))
            assertEquals(listOf("detail", "search"), onlineSearch.auditEntries.map { it.action })
            assertEquals(listOf(1, 1), onlineSearch.auditEntries.map { it.itemCount })
            assertTrue(onlineSearch.auditEntries.all { it.responseStatus == 200 })
        } finally {
            settingsFile.delete()
        }
    }

    @Test
    fun lastHourCountsAgeOutOldRequestsAndPersistRecentHostCounts() = runBlocking {
        val settingsFile = File.createTempFile("online_food_search_last_hour", ".json")
        try {
            val start = 1_704_067_200_000L
            var now = start
            val settingsStore = SettingsStore(settingsFile)
            val adapter = FakeOnlineFoodSourceAdapter(searchHost = "search.example.test")
            val searcher = OnlineFoodSearcher(settingsStore, listOf(adapter), nowMillis = { now })

            searcher.search("first query")
            now = start + 3_599_999L
            searcher.search("second query")
            now = start + 3_600_001L
            searcher.search("third query")

            val persistedSettings = SettingsStore(settingsFile).settings.value.onlineSearch
            assertEquals(2, persistedSettings.requestCountsForLastHour(now).getValue("search.example.test"))
            assertEquals(3, persistedSettings.dailyRequestCounts.getValue("search.example.test").requestCount)
        } finally {
            settingsFile.delete()
        }
    }

    @Test
    fun requestsAreCountedAgainstTheHostUsedByEachProviderCall() = runBlocking {
        val settingsFile = File.createTempFile("online_food_search_hosts", ".json")
        try {
            val settingsStore = SettingsStore(settingsFile)
            val adapter = FakeOnlineFoodSourceAdapter(
                searchHost = "search.openfoodfacts.org",
                detailHost = "world.openfoodfacts.org"
            )
            val searcher = OnlineFoodSearcher(settingsStore, listOf(adapter))

            val item = searcher.search("rolled oats").single()
            searcher.loadDetails(item)

            assertEquals(
                mapOf("search.openfoodfacts.org" to 1, "world.openfoodfacts.org" to 1),
                searcher.sessionRequestCounts.value
            )
            assertEquals(
                setOf("search.openfoodfacts.org", "world.openfoodfacts.org"),
                settingsStore.settings.value.onlineSearch.auditEntries.map { it.host }.toSet()
            )
        } finally {
            settingsFile.delete()
        }
    }

    @Test
    fun disabledOnlineSearchDoesNotInvokeSourceAdapters() = runBlocking {
        val settingsFile = File.createTempFile("online_food_search_disabled", ".json")
        try {
            val settingsStore = SettingsStore(settingsFile)
            settingsStore.updateSettings {
                it.copy(onlineSearch = it.onlineSearch.copy(enabled = false))
            }
            val adapter = FakeOnlineFoodSourceAdapter()
            val searcher = OnlineFoodSearcher(settingsStore, listOf(adapter))

            assertTrue(searcher.search("oats").isEmpty())
            assertEquals(0, adapter.searchCalls)
            assertTrue(searcher.sessionRequestCounts.value.isEmpty())
            assertTrue(settingsStore.settings.value.onlineSearch.auditEntries.isEmpty())
        } finally {
            settingsFile.delete()
        }
    }

    @Test
    fun errorReasonsAreAuditedWithoutCredentialValues() = runBlocking {
        val settingsFile = File.createTempFile("online_food_search_error", ".json")
        try {
            val settingsStore = SettingsStore(settingsFile)
            settingsStore.updateSettings {
                it.copy(onlineSearch = it.onlineSearch.copy(usdaApiKey = "private-value"))
            }
            val adapter = object : OnlineFoodSourceAdapter {
                override val provider = "test-provider"
                override val host = "foods.example.test"

                override suspend fun search(query: String) = OnlineFoodSourceSearchResponse(
                    statusCode = 403,
                    errorReason = "api_key=private-value access denied"
                )

                override suspend fun loadDetails(item: OnlineFoodSearchItem) =
                    OnlineFoodSourceDetailResponse(statusCode = 403, errorReason = "access denied")
            }
            val searcher = OnlineFoodSearcher(settingsStore, listOf(adapter))

            assertTrue(searcher.search("oats").isEmpty())
            val auditEntry = settingsStore.settings.value.onlineSearch.auditEntries.single()
            val reason = auditEntry.responseReason
            assertEquals("api_key=[REDACTED] access denied", reason)
            assertTrue("private-value" !in listOf(auditEntry.action, auditEntry.query, auditEntry.responseReason).joinToString())
        } finally {
            settingsFile.delete()
        }
    }

    @Test
    fun searchOutcomeReportsRateLimitedProviderAndKeepsAuditStatus() = runBlocking {
        val settingsFile = File.createTempFile("online_food_search_rate_limit", ".json")
        try {
            val settingsStore = SettingsStore(settingsFile)
            val adapter = object : OnlineFoodSourceAdapter {
                override val provider = "usda"
                override val host = "api.nal.usda.gov"

                override suspend fun search(query: String) = OnlineFoodSourceSearchResponse(
                    statusCode = 429,
                    errorReason = "You have exceeded your rate limit."
                )

                override suspend fun loadDetails(item: OnlineFoodSearchItem) =
                    OnlineFoodSourceDetailResponse(statusCode = 429)
            }
            val searcher = OnlineFoodSearcher(settingsStore, listOf(adapter))

            val outcome = searcher.searchWithStatus("honeycrisp apple")

            assertTrue(outcome.items.isEmpty())
            assertEquals(setOf("usda"), outcome.rateLimitedProviders)
            val auditEntry = settingsStore.settings.value.onlineSearch.auditEntries.single()
            assertEquals(429, auditEntry.responseStatus)
            assertEquals("You have exceeded your rate limit.", auditEntry.responseReason)
        } finally {
            settingsFile.delete()
        }
    }

    @Test
    fun openFoodFactsRateLimitIsReportedWithoutTreatingOtherErrorsAsRateLimits() = runBlocking {
        val settingsFile = File.createTempFile("online_food_search_off_rate_limit", ".json")
        try {
            val settingsStore = SettingsStore(settingsFile)
            val rateLimitedAdapter = object : OnlineFoodSourceAdapter {
                override val provider = "openfoodfacts"
                override val host = "search.openfoodfacts.org"

                override suspend fun search(query: String) = OnlineFoodSourceSearchResponse(
                    statusCode = 429,
                    errorReason = "Too many requests"
                )

                override suspend fun loadDetails(item: OnlineFoodSearchItem) =
                    OnlineFoodSourceDetailResponse(statusCode = 429)
            }
            val unavailableAdapter = object : OnlineFoodSourceAdapter {
                override val provider = "usda"
                override val host = "api.nal.usda.gov"

                override suspend fun search(query: String) = OnlineFoodSourceSearchResponse(
                    statusCode = 503,
                    errorReason = "Service unavailable"
                )

                override suspend fun loadDetails(item: OnlineFoodSearchItem) =
                    OnlineFoodSourceDetailResponse(statusCode = 503)
            }
            val searcher = OnlineFoodSearcher(settingsStore, listOf(rateLimitedAdapter, unavailableAdapter))

            val outcome = searcher.searchWithStatus("rolled oats")

            assertTrue(outcome.items.isEmpty())
            assertEquals(setOf("openfoodfacts"), outcome.rateLimitedProviders)
            assertEquals(
                listOf(503, 429),
                settingsStore.settings.value.onlineSearch.auditEntries.map { it.responseStatus }
            )
        } finally {
            settingsFile.delete()
        }
    }

    @Test
    fun openFoodFacts503IsRateLimitedButOtherProviders503IsNot() = runBlocking {
        val settingsFile = File.createTempFile("online_food_search_off_unavailable", ".json")
        try {
            val settingsStore = SettingsStore(settingsFile)
            val openFoodFactsAdapter = object : OnlineFoodSourceAdapter {
                override val provider = "openfoodfacts"
                override val host = "search.openfoodfacts.org"

                override suspend fun search(query: String) = OnlineFoodSourceSearchResponse(
                    statusCode = 503,
                    errorReason = "Search service unavailable"
                )

                override suspend fun loadDetails(item: OnlineFoodSearchItem) =
                    OnlineFoodSourceDetailResponse(statusCode = 503)
            }
            val usdaAdapter = object : OnlineFoodSourceAdapter {
                override val provider = "usda"
                override val host = "api.nal.usda.gov"

                override suspend fun search(query: String) = OnlineFoodSourceSearchResponse(
                    statusCode = 503,
                    errorReason = "Service unavailable"
                )

                override suspend fun loadDetails(item: OnlineFoodSearchItem) =
                    OnlineFoodSourceDetailResponse(statusCode = 503)
            }
            val searcher = OnlineFoodSearcher(settingsStore, listOf(openFoodFactsAdapter, usdaAdapter))

            val outcome = searcher.searchWithStatus("rolled oats")

            assertTrue(outcome.items.isEmpty())
            assertEquals(setOf("openfoodfacts"), outcome.rateLimitedProviders)
            assertEquals(2, settingsStore.settings.value.onlineSearch.auditEntries.size)
            assertTrue(settingsStore.settings.value.onlineSearch.auditEntries.all { it.responseStatus == 503 })
        } finally {
            settingsFile.delete()
        }
    }

    @Test
    fun sourceTogglesOnlyInvokeEnabledProviders() = runBlocking {
        val settingsFile = File.createTempFile("online_food_search_source_toggle", ".json")
        try {
            val settingsStore = SettingsStore(settingsFile)
            settingsStore.updateSettings {
                it.copy(
                    onlineSearch = it.onlineSearch.copy(
                        openFoodFactsEnabled = false,
                        usdaEnabled = true
                    )
                )
            }
            val offAdapter = FakeOnlineFoodSourceAdapter(provider = "openfoodfacts")
            val usdaAdapter = FakeOnlineFoodSourceAdapter(provider = "usda")
            val searcher = OnlineFoodSearcher(settingsStore, listOf(offAdapter, usdaAdapter))

            assertEquals("Rolled oats", searcher.search("oats").single().name)
            assertEquals(0, offAdapter.searchCalls)
            assertEquals(1, usdaAdapter.searchCalls)
        } finally {
            settingsFile.delete()
        }
    }

    private class FakeOnlineFoodSourceAdapter(
        override val provider: String = "test-provider",
        private val searchHost: String = "foods.example.test",
        private val detailHost: String = searchHost
    ) : OnlineFoodSourceAdapter {
        override val host = "foods.example.test"

        override fun hostForSearch(query: String): String = searchHost

        override fun hostForDetails(item: OnlineFoodSearchItem): String = detailHost

        var searchCalls = 0
        var detailCalls = 0

        override suspend fun search(query: String): OnlineFoodSourceSearchResponse {
            searchCalls++
            return OnlineFoodSourceSearchResponse(
                statusCode = 200,
                items = listOf(
                    OnlineFoodSearchItem(
                        provider = provider,
                        sourceItemId = "food-123",
                        name = "Rolled oats"
                    )
                )
            )
        }

        override suspend fun loadDetails(item: OnlineFoodSearchItem): OnlineFoodSourceDetailResponse {
            detailCalls++
            return OnlineFoodSourceDetailResponse(
                statusCode = 200,
                details = OnlineFoodDetails(name = item.name, portions = emptyList())
            )
        }
    }
}