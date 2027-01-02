package com.lbthomas.healthcoach.features.foodjournal.data

import io.ktor.client.HttpClient
import io.ktor.client.request.parameter
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject

const val USDA_DEMO_KEY = "DEMO_KEY"

fun resolveUsdaApiKey(storedValue: String): String =
    storedValue.trim().takeIf(String::isNotEmpty) ?: USDA_DEMO_KEY

class UsdaFoodDataAdapter(
    private val client: HttpClient,
    private val apiKeyProvider: () -> String = { USDA_DEMO_KEY },
    private val detailedSearchLoggingEnabled: () -> Boolean = { false }
) : OnlineFoodSourceAdapter {
    override val provider = PROVIDER
    override val host = "api.nal.usda.gov"

    override suspend fun search(query: String): OnlineFoodSourceSearchResponse {
        val apiKey = apiKeyProvider()
        val response = client.requestLoggedOnlineFoodResponse(
            provider = provider,
            action = "search",
            url = "https://$host/fdc/v1/foods/search",
            requestPayload = "api_key=$apiKey, query=${query.trim()}, pageSize=$MAX_SEARCH_RESULTS",
            includeResponsePayload = detailedSearchLoggingEnabled(),
            secrets = listOf(apiKey, USDA_DEMO_KEY)
        ) {
            parameter("api_key", apiKey)
            parameter("query", query.trim())
            parameter("pageSize", MAX_SEARCH_RESULTS)
        }
        val body = response.body
        val root = body.toJsonObject()
        val foods = root?.get("foods")?.asJsonArray()
        return OnlineFoodSourceSearchResponse(
            statusCode = response.statusCode,
            items = if (response.statusCode in 200..299) {
                foods.orEmpty().mapNotNull { it.asJsonObject()?.let(::toSearchItem) }
            } else {
                emptyList()
            },
            errorReason = errorReason(response.statusCode, root, body)
        )
    }

    override suspend fun loadDetails(item: OnlineFoodSearchItem): OnlineFoodSourceDetailResponse {
        val apiKey = apiKeyProvider()
        val response = client.requestLoggedOnlineFoodResponse(
            provider = provider,
            action = "detail",
            url = "https://$host/fdc/v1/food/${item.sourceItemId}",
            requestPayload = "api_key=$apiKey",
            includeResponsePayload = detailedSearchLoggingEnabled(),
            secrets = listOf(apiKey, USDA_DEMO_KEY)
        ) {
            parameter("api_key", apiKey)
        }
        val body = response.body
        val root = body.toJsonObject()
        return OnlineFoodSourceDetailResponse(
            statusCode = response.statusCode,
            details = root?.takeIf { response.statusCode in 200..299 }?.let(::toDetails),
            errorReason = errorReason(response.statusCode, root, body)
        )
    }

    private fun toSearchItem(food: JsonObject): OnlineFoodSearchItem? {
        val fdcId = food.stringValue("fdcId")?.takeIf(String::isNotBlank) ?: return null
        val name = food.stringValue("description")?.takeIf(String::isNotBlank) ?: return null
        return OnlineFoodSearchItem(
            provider = provider,
            sourceItemId = fdcId,
            name = name,
            brand = food.stringValue("brandOwner") ?: food.stringValue("brandName"),
            description = food.stringValue("ingredients"),
            barcode = food.stringValue("gtinUpc"),
            details = toDetails(food)
        )
    }

    private fun toDetails(food: JsonObject): OnlineFoodDetails {
        val values = linkedMapOf<String, Double>()
        food["foodNutrients"]?.asJsonArray().orEmpty().forEach { element ->
            val nutrient = element.asJsonObject() ?: return@forEach
            val nestedNutrient = nutrient["nutrient"]?.asJsonObject()
            val nutrientId = nutrient.stringValue("nutrientId")
                ?: nutrient.stringValue("number")
                ?: nestedNutrient?.stringValue("id")
            val nutrientName = nutrient.stringValue("nutrientName")
                ?: nutrient.stringValue("name")
                ?: nestedNutrient?.stringValue("name")
            val typeId = nutrientTypeId(nutrientId, nutrientName) ?: return@forEach
            val value = nutrient.numberValue("value") ?: nutrient.numberValue("amount") ?: return@forEach
            if (value.isFinite() && value >= 0.0) values[typeId] = value
        }
        val portions = if (values.isEmpty()) {
            emptyList()
        } else {
            listOf(OnlineFoodPortion(label = "100 g", quantity = 100.0, unitName = "g", nutrients = values))
        }
        return OnlineFoodDetails(
            name = food.stringValue("description"),
            brand = food.stringValue("brandOwner") ?: food.stringValue("brandName"),
            description = food.stringValue("ingredients"),
            barcodes = listOfNotNull(food.stringValue("gtinUpc")),
            portions = portions
        )
    }

    private fun nutrientTypeId(nutrientId: String?, nutrientName: String?): String? {
        val byId = when (nutrientId?.toIntOrNull()) {
            1003, 203 -> "nutrient-protein"
            1004, 204 -> "nutrient-total-fat"
            1005, 205 -> "nutrient-total-carbohydrate"
            1008, 2047, 2048, 208 -> "nutrient-energy"
            1079, 291 -> "nutrient-dietary-fiber"
            1087, 301 -> "nutrient-calcium"
            1089, 303 -> "nutrient-iron"
            1092, 306 -> "nutrient-potassium"
            1093, 307 -> "nutrient-sodium"
            1104, 318 -> "nutrient-vitamin-a"
            1114, 324 -> "nutrient-vitamin-d"
            1162, 401 -> "nutrient-vitamin-c"
            1253, 601 -> "nutrient-cholesterol"
            1257, 605 -> "nutrient-trans-fat"
            1258, 606 -> "nutrient-saturated-fat"
            2000, 269 -> "nutrient-total-sugars"
            1235, 539 -> "nutrient-added-sugars"
            else -> null
        }
        if (byId != null) return byId
        val name = nutrientName?.lowercase().orEmpty()
        return when {
            name == "energy" || name.contains("energy (kcal)") -> "nutrient-energy"
            name == "protein" -> "nutrient-protein"
            name == "total lipid (fat)" || name == "total fat" -> "nutrient-total-fat"
            name.contains("saturated fatty acids") -> "nutrient-saturated-fat"
            name.contains("fatty acids, total saturated") -> "nutrient-saturated-fat"
            name.contains("trans fatty acids") -> "nutrient-trans-fat"
            name.contains("fatty acids, total trans") -> "nutrient-trans-fat"
            name.contains("cholesterol") -> "nutrient-cholesterol"
            name == "sodium, na" || name == "sodium" -> "nutrient-sodium"
            name.contains("carbohydrate, by difference") || name == "carbohydrate" -> "nutrient-total-carbohydrate"
            name.contains("fiber, total dietary") || name == "fiber" -> "nutrient-dietary-fiber"
            name.contains("sugars, total") || name == "total sugars" -> "nutrient-total-sugars"
            name.contains("calcium") -> "nutrient-calcium"
            name.contains("iron") -> "nutrient-iron"
            name.contains("potassium") -> "nutrient-potassium"
            name.contains("vitamin a") -> "nutrient-vitamin-a"
            name.contains("vitamin d") -> "nutrient-vitamin-d"
            name.contains("vitamin c") -> "nutrient-vitamin-c"
            else -> null
        }
    }

    private fun String.toJsonObject(): JsonObject? = runCatching { Json.parseToJsonElement(this).jsonObject }.getOrNull()

    private fun JsonElement.asJsonObject(): JsonObject? = this as? JsonObject

    private fun JsonElement.asJsonArray(): JsonArray? = this as? JsonArray

    private fun JsonObject.stringValue(key: String): String? =
        (get(key) as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotEmpty)

    private fun JsonObject.numberValue(key: String): Double? = (get(key) as? JsonPrimitive)?.doubleOrNull

    private fun errorReason(statusCode: Int, root: JsonObject?, body: String): String? {
        if (statusCode in 200..299) return null
        return root?.let { json ->
            val error = json["error"]
            val errorMessage = when (error) {
                is JsonObject -> error.stringValue("message") ?: error.stringValue("description")
                is JsonPrimitive -> error.contentOrNull
                else -> null
            }
            errorMessage ?: listOf("message", "status_verbose").firstNotNullOfOrNull { key -> json.stringValue(key) }
        } ?: body.trim().takeIf(String::isNotEmpty)
    }

    private companion object {
        const val PROVIDER = "usda"
        const val MAX_SEARCH_RESULTS = 20
    }
}