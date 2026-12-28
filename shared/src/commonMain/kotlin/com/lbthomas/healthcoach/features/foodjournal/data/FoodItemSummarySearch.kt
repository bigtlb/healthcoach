package com.lbthomas.healthcoach.features.foodjournal.data

import com.lbthomas.healthcoach.core.utils.currentEpochMillis

object FoodItemSummarySearch {
    fun recent(
        summaries: List<FoodItemSummary>,
        limit: Long = 10
    ): List<FoodItemSummary> = summaries.filter { it.usageCount > 0 }
        .sortedByDescending { it.lastUsedAt }
        .take(limit.coerceIn(0, Int.MAX_VALUE.toLong()).toInt())

    fun frequent(
        summaries: List<FoodItemSummary>,
        limit: Long = 10
    ): List<FoodItemSummary> = summaries.filter { it.usageCount > 0 }
        .sortedWith(compareByDescending<FoodItemSummary> { it.usageCount }.thenByDescending { it.lastUsedAt })
        .take(limit.coerceIn(0, Int.MAX_VALUE.toLong()).toInt())

    fun rank(
        items: List<FoodItemSummary>,
        query: String,
        nowMillis: Long = currentEpochMillis()
    ): List<FoodItemSummarySearchResult> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            return items.map { item ->
                val recencyBonus = if (item.lastUsedAt > 0L) {
                    val daysAgo = (nowMillis - item.lastUsedAt).toDouble() / (1000 * 60 * 60 * 24)
                    when {
                        daysAgo <= 7 -> 25.0
                        daysAgo <= 30 -> 15.0
                        daysAgo <= 90 -> 5.0
                        else -> 1.0
                    }
                } else 0.0
                val frequencyBonus = (item.usageCount * 5.0).coerceAtMost(50.0)
                FoodItemSummarySearchResult(item, recencyBonus + frequencyBonus)
            }.sortedWith(
                compareByDescending<FoodItemSummarySearchResult> { it.relevanceScore }
                    .thenBy { it.foodItem.name.lowercase() }
            )
        }

        val tokens = trimmed.lowercase().split(Regex("\\s+")).filter(String::isNotEmpty)
        val queryLower = trimmed.lowercase()
        return items.mapNotNull { item ->
            if (!item.matchesQuery(query)) return@mapNotNull null

            val nameLower = item.name.lowercase()
            val brandLower = item.brand?.lowercase() ?: ""
            val descriptionLower = item.description?.lowercase() ?: ""
            val codeValues = item.foodCodes.map(String::lowercase)
            var score = 0.0

            if (nameLower == queryLower) {
                score += 100.0
            } else if (nameLower.startsWith(queryLower)) {
                score += 60.0
            } else if (nameLower.contains(queryLower)) {
                score += 30.0
            }

            if (brandLower.isNotEmpty() && brandLower == queryLower) {
                score += 80.0
            } else if (brandLower.isNotEmpty() && brandLower.startsWith(queryLower)) {
                score += 40.0
            }

            if (codeValues.any { it == queryLower }) {
                score += 120.0
            } else if (codeValues.any { it.startsWith(queryLower) }) {
                score += 70.0
            } else if (codeValues.any { it.contains(queryLower) }) {
                score += 35.0
            }

            val nameWords = nameLower.split(Regex("[^a-zA-Z0-9]+"))
            val brandWords = brandLower.split(Regex("[^a-zA-Z0-9]+"))
            for (token in tokens) {
                if (nameWords.any { it.startsWith(token) }) {
                    score += 20.0
                } else if (nameLower.contains(token)) {
                    score += 10.0
                }

                if (brandWords.any { it.startsWith(token) }) {
                    score += 15.0
                } else if (brandLower.contains(token)) {
                    score += 8.0
                }

                if (descriptionLower.contains(token)) score += 4.0

                if (codeValues.any { it.startsWith(token) }) {
                    score += 20.0
                } else if (codeValues.any { it.contains(token) }) {
                    score += 10.0
                }
            }

            if (item.usageCount > 0) {
                val frequencyBonus = (item.usageCount * 5.0).coerceAtMost(50.0)
                val daysAgo = (nowMillis - item.lastUsedAt).toDouble() / (1000 * 60 * 60 * 24)
                val recencyBonus = when {
                    daysAgo <= 7 -> 25.0
                    daysAgo <= 30 -> 15.0
                    daysAgo <= 90 -> 5.0
                    else -> 1.0
                }
                score += frequencyBonus + recencyBonus
            }

            FoodItemSummarySearchResult(item, score)
        }.sortedWith(
            compareByDescending<FoodItemSummarySearchResult> { it.relevanceScore }
                .thenBy { it.foodItem.name.lowercase() }
        )
    }
}