package com.lbthomas.healthcoach.features.foodjournal.ui.search

class FoodSearchQueryHistory(private val maxEntries: Int = 20) {
    private val entries = mutableListOf<String>()
    private var selectedIndex: Int? = null
    private var draftQuery = ""

    init {
        require(maxEntries > 0)
    }

    fun record(query: String) {
        val normalizedQuery = query.trim()
        if (normalizedQuery.isEmpty()) return

        entries.remove(normalizedQuery)
        entries.add(normalizedQuery)
        if (entries.size > maxEntries) entries.removeAt(0)
        resetNavigation()
    }

    fun previous(currentQuery: String): String? {
        if (entries.isEmpty()) return null
        selectedIndex = selectedIndex?.let { (it - 1).coerceAtLeast(0) } ?: entries.lastIndex.also {
            draftQuery = currentQuery
        }
        return entries[selectedIndex!!]
    }

    fun next(): String? {
        val index = selectedIndex ?: return null
        if (index >= entries.lastIndex) {
            selectedIndex = null
            return draftQuery
        }
        selectedIndex = index + 1
        return entries[selectedIndex!!]
    }

    fun resetNavigation() {
        selectedIndex = null
        draftQuery = ""
    }
}