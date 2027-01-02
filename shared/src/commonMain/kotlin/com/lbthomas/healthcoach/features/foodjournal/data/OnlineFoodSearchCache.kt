package com.lbthomas.healthcoach.features.foodjournal.data

import com.lbthomas.healthcoach.core.logging.LoggingConfig
import com.lbthomas.healthcoach.core.utils.currentEpochMillis

interface OnlineFoodSearchCache {
    fun getSearch(provider: String, normalizedQuery: String): OnlineFoodSourceSearchResponse?
    fun putSearch(provider: String, normalizedQuery: String, response: OnlineFoodSourceSearchResponse)
    fun getDetails(provider: String, sourceItemId: String): OnlineFoodSourceDetailResponse?
    fun putDetails(provider: String, sourceItemId: String, response: OnlineFoodSourceDetailResponse)
}

class InMemoryOnlineFoodSearchCache(
    searchCapacity: Int = DEFAULT_SEARCH_CAPACITY,
    detailCapacity: Int = DEFAULT_DETAIL_CAPACITY,
    timeToLiveMillis: Long = DEFAULT_TIME_TO_LIVE_MILLIS,
    nowMillis: () -> Long = ::currentEpochMillis,
    private val logEvent: (String) -> Unit = { LoggingConfig.onlineFoodLogger.d(it) }
) : OnlineFoodSearchCache {
    private val searchResponses = BoundedLruCache<Pair<String, String>, OnlineFoodSourceSearchResponse>(
        cacheType = "search",
        capacity = searchCapacity,
        timeToLiveMillis = timeToLiveMillis,
        nowMillis = nowMillis,
        logEvent = logEvent
    )
    private val detailResponses = BoundedLruCache<Pair<String, String>, OnlineFoodSourceDetailResponse>(
        cacheType = "detail",
        capacity = detailCapacity,
        timeToLiveMillis = timeToLiveMillis,
        nowMillis = nowMillis,
        logEvent = logEvent
    )

    override fun getSearch(provider: String, normalizedQuery: String): OnlineFoodSourceSearchResponse? =
        searchResponses.get(provider to normalizedQuery, provider)

    override fun putSearch(
        provider: String,
        normalizedQuery: String,
        response: OnlineFoodSourceSearchResponse
    ) {
        searchResponses.put(provider to normalizedQuery, response, provider)
    }

    override fun getDetails(provider: String, sourceItemId: String): OnlineFoodSourceDetailResponse? =
        detailResponses.get(provider to sourceItemId, provider)

    override fun putDetails(
        provider: String,
        sourceItemId: String,
        response: OnlineFoodSourceDetailResponse
    ) {
        detailResponses.put(provider to sourceItemId, response, provider)
    }

    private companion object {
        const val DEFAULT_SEARCH_CAPACITY = 32
        const val DEFAULT_DETAIL_CAPACITY = 128
        const val DEFAULT_TIME_TO_LIVE_MILLIS = 6 * 60 * 60 * 1000L
    }
}

private class BoundedLruCache<K, V>(
    private val cacheType: String,
    private val capacity: Int,
    private val timeToLiveMillis: Long,
    private val nowMillis: () -> Long,
    private val logEvent: (String) -> Unit
) {
    private val entries = linkedMapOf<K, CacheEntry<V>>()

    init {
        require(capacity > 0) { "Cache capacity must be positive" }
        require(timeToLiveMillis > 0) { "Cache time-to-live must be positive" }
    }

    fun get(key: K, provider: String): V? {
        val entry = entries[key] ?: return null
        val now = nowMillis()
        if (now >= entry.createdAtMillis && now - entry.createdAtMillis >= timeToLiveMillis) {
            entries.remove(key)
            logEvent("Online food cache eviction type=$cacheType provider=$provider reason=ttl")
            return null
        }

        entries.remove(key)
        entries[key] = entry
        logEvent("Online food cache hit type=$cacheType provider=$provider")
        return entry.value
    }

    fun put(key: K, value: V, provider: String) {
        entries.remove(key)
        entries[key] = CacheEntry(value, nowMillis(), provider)
        while (entries.size > capacity) {
            val eldestKey = entries.keys.firstOrNull() ?: break
            val eldestEntry = entries.remove(eldestKey) ?: continue
            logEvent(
                "Online food cache eviction type=$cacheType provider=${eldestEntry.provider} " +
                    "reason=capacity capacity=$capacity"
            )
        }
    }

    private data class CacheEntry<V>(
        val value: V,
        val createdAtMillis: Long,
        val provider: String
    )
}