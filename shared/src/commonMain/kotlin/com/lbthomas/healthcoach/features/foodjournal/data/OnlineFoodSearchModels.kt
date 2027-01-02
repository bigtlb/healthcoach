package com.lbthomas.healthcoach.features.foodjournal.data

data class OnlineFoodSearchItem(
    val provider: String,
    val sourceItemId: String,
    val name: String,
    val brand: String? = null,
    val description: String? = null,
    val barcode: String? = null,
    val details: OnlineFoodDetails? = null
)

data class OnlineFoodSearchOutcome(
    val items: List<OnlineFoodSearchItem>,
    val rateLimitedProviders: Set<String> = emptySet()
)

data class OnlineFoodDetails(
    val name: String? = null,
    val brand: String? = null,
    val description: String? = null,
    val barcodes: List<String> = emptyList(),
    val portions: List<OnlineFoodPortion> = emptyList()
)

fun OnlineFoodDetails.hasEditorNutrition(): Boolean =
    portions.any { DefaultNutrientData.ENERGY_TYPE_ID in it.nutrients }

data class OnlineFoodPortion(
    val label: String,
    val quantity: Double? = null,
    val unitName: String? = null,
    val nutrients: Map<String, Double> = emptyMap()
)

data class OnlineFoodSourceSearchResponse(
    val statusCode: Int?,
    val items: List<OnlineFoodSearchItem> = emptyList(),
    val errorReason: String? = null
)

data class OnlineFoodSourceDetailResponse(
    val statusCode: Int?,
    val details: OnlineFoodDetails? = null,
    val errorReason: String? = null
)

interface OnlineFoodSourceAdapter {
    val provider: String
    val host: String

    fun hostForSearch(query: String): String = host

    fun hostForDetails(item: OnlineFoodSearchItem): String = host

    suspend fun search(query: String): OnlineFoodSourceSearchResponse

    suspend fun loadDetails(item: OnlineFoodSearchItem): OnlineFoodSourceDetailResponse
}