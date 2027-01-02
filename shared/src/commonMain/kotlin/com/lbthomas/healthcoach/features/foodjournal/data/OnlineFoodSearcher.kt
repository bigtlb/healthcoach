package com.lbthomas.healthcoach.features.foodjournal.data

import com.lbthomas.healthcoach.core.utils.currentEpochMillis
import com.lbthomas.healthcoach.features.settings.data.OnlineSearchAuditEntry
import com.lbthomas.healthcoach.features.settings.data.SettingsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class OnlineFoodSearcher(
    private val settingsStore: SettingsStore,
    private val adapters: List<OnlineFoodSourceAdapter> = emptyList(),
    private val cache: OnlineFoodSearchCache = InMemoryOnlineFoodSearchCache(),
    private val nowMillis: () -> Long = ::currentEpochMillis
) {
    val settings = settingsStore.settings
    private val searchMutex = Mutex()
    private val _sessionRequestCounts = MutableStateFlow<Map<String, Int>>(emptyMap())
    val sessionRequestCounts: StateFlow<Map<String, Int>> = _sessionRequestCounts.asStateFlow()

    suspend fun search(query: String): List<OnlineFoodSearchItem> = searchWithStatus(query).items

    suspend fun searchWithStatus(query: String): OnlineFoodSearchOutcome {
        val trimmedQuery = query.trim()
        if (trimmedQuery.isEmpty() || !settingsStore.settings.value.onlineSearch.enabled) {
            return OnlineFoodSearchOutcome(emptyList())
        }
        val normalizedQuery = trimmedQuery.lowercase()
        val onlineSettings = settingsStore.settings.value.onlineSearch

        return searchMutex.withLock {
            val rateLimitedProviders = mutableSetOf<String>()
            val enabledAdapters = adapters.filter { adapter ->
                when (adapter.provider) {
                    "openfoodfacts" -> onlineSettings.openFoodFactsEnabled
                    "usda" -> onlineSettings.usdaEnabled
                    else -> true
                }
            }
            val items = enabledAdapters.flatMap { adapter ->
                val response = cache.getSearch(adapter.provider, normalizedQuery) ?: run {
                    val host = adapter.hostForSearch(trimmedQuery)
                    val requestTimestamp = nowMillis()
                    incrementSessionCount(host)
                    val searchResponse = try {
                        adapter.search(trimmedQuery)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        OnlineFoodSourceSearchResponse(statusCode = null, errorReason = e.message)
                    }
                    recordRequest(
                        action = "search",
                        query = trimmedQuery,
                        host = host,
                        statusCode = searchResponse.statusCode,
                        itemCount = searchResponse.items.size,
                        errorReason = searchResponse.errorReason,
                        timestampMillis = requestTimestamp
                    )
                    if (
                        searchResponse.statusCode == 429 ||
                        (adapter.provider == "openfoodfacts" && searchResponse.statusCode == 503)
                    ) {
                        rateLimitedProviders += adapter.provider
                    }
                    if (searchResponse.statusCode in 200..299) {
                        cache.putSearch(adapter.provider, normalizedQuery, searchResponse)
                        searchResponse.items.forEach { item ->
                            item.details?.takeIf(OnlineFoodDetails::hasEditorNutrition)?.let { details ->
                                cache.putDetails(
                                    item.provider,
                                    item.sourceItemId,
                                    OnlineFoodSourceDetailResponse(200, details)
                                )
                            }
                        }
                    }
                    searchResponse
                }
                if (response.statusCode in 200..299) response.items else emptyList()
            }
            OnlineFoodSearchOutcome(items, rateLimitedProviders)
        }
    }

    suspend fun loadDetails(item: OnlineFoodSearchItem, query: String = item.name): OnlineFoodDetails? {
        item.details?.takeIf(OnlineFoodDetails::hasEditorNutrition)?.let { return it }
        val adapter = adapters.firstOrNull { it.provider == item.provider } ?: return null

        return searchMutex.withLock {
            cache.getDetails(item.provider, item.sourceItemId)?.let { response ->
                return@withLock response.details.takeIf { response.statusCode in 200..299 }
            }

            val host = adapter.hostForDetails(item)
            val requestTimestamp = nowMillis()
            incrementSessionCount(host)
            val response = try {
                adapter.loadDetails(item)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                OnlineFoodSourceDetailResponse(statusCode = null, errorReason = e.message)
            }
            recordRequest(
                action = "detail",
                query = query.trim(),
                host = host,
                statusCode = response.statusCode,
                itemCount = if (response.details == null) 0 else 1,
                errorReason = response.errorReason,
                timestampMillis = requestTimestamp
            )
            if (response.statusCode in 200..299 && response.details != null) {
                cache.putDetails(item.provider, item.sourceItemId, response)
            }
            response.details.takeIf { response.statusCode in 200..299 }
        }
    }

    private fun incrementSessionCount(host: String) {
        _sessionRequestCounts.update { counts -> counts + (host to ((counts[host] ?: 0) + 1)) }
    }

    private fun recordRequest(
        action: String,
        query: String,
        host: String,
        statusCode: Int?,
        itemCount: Int,
        errorReason: String?,
        timestampMillis: Long
    ) {
        val day = (timestampMillis / MILLIS_PER_DAY).toString()
        settingsStore.recordOnlineSearchRequest(
            entry = OnlineSearchAuditEntry(
                timestampMillis = timestampMillis,
                action = action,
                query = query.take(MAX_AUDIT_QUERY_LENGTH),
                host = host,
                responseStatus = statusCode,
                itemCount = itemCount,
                responseReason = errorReason?.let(::redactCredentials)?.take(MAX_AUDIT_REASON_LENGTH)
            ),
            day = day
        )
    }

    private fun redactCredentials(value: String): String = value.replace(
        Regex("(?i)(api[_-]?key\\s*[=:]\\s*)[^&\\s,;]+"),
        "$1[REDACTED]"
    ).let { reason ->
        listOf(settingsStore.settings.value.onlineSearch.usdaApiKey, USDA_DEMO_KEY)
            .filter(String::isNotBlank)
            .fold(reason) { sanitized, key -> sanitized.replace(key, "[REDACTED]") }
    }

    private companion object {
        const val MILLIS_PER_DAY = 86_400_000L
        const val MAX_AUDIT_QUERY_LENGTH = 200
        const val MAX_AUDIT_REASON_LENGTH = 500
    }
}