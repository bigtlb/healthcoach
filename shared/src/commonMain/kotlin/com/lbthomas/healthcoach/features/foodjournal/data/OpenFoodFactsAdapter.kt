package com.lbthomas.healthcoach.features.foodjournal.data

import com.lbthomas.healthcoach.core.AppInfo
import com.lbthomas.healthcoach.core.getPlatform
import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.add
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

class OpenFoodFactsAdapter(
    private val client: HttpClient,
    private val userAgent: String = openFoodFactsUserAgent(
        platform = if (getPlatform().name == "Android") "Android" else "Desktop",
        version = AppInfo.APP_VERSION
    ),
    private val detailedSearchLoggingEnabled: () -> Boolean = { false }
) : OnlineFoodSourceAdapter {
    override val provider = PROVIDER
    override val host = "world.openfoodfacts.org"

    override fun hostForSearch(query: String): String =
        if (query.trim().isBarcodeQuery()) host else SEARCH_HOST

    override suspend fun search(query: String): OnlineFoodSourceSearchResponse {
        val trimmedQuery = query.trim()
        return if (trimmedQuery.isBarcodeQuery()) {
            requestProductByCode(trimmedQuery)
        } else {
            val searchPayload = buildJsonObject {
                put("q", trimmedQuery)
                put("page", 1)
                put("page_size", MAX_SEARCH_RESULTS)
                put("fields", buildJsonArray {
                    PRODUCT_FIELDS.split(',').forEach { add(it) }
                })
                put("langs", buildJsonArray { add("en") })
            }.toString()
            val response = client.requestLoggedOnlineFoodResponse(
                provider = provider,
                action = "search",
                url = "https://$SEARCH_HOST/search",
                requestPayload = searchPayload,
                method = HttpMethod.Post,
                includeResponsePayload = detailedSearchLoggingEnabled()
            ) {
                header(HttpHeaders.UserAgent, userAgent)
                contentType(ContentType.Application.Json)
                setBody(searchPayload)
            }
            val body = response.body
            val root = body.toJsonObject()
            OnlineFoodSourceSearchResponse(
                statusCode = response.statusCode,
                items = if (response.statusCode in 200..299) {
                    root?.get("hits")?.asJsonArray().orEmpty().mapNotNull { it.asProductObject()?.let(::toSearchItem) }
                } else {
                    emptyList()
                },
                errorReason = errorReason(response.statusCode, root, body)
            )
        }
    }

    override suspend fun loadDetails(item: OnlineFoodSearchItem): OnlineFoodSourceDetailResponse {
        val code = item.barcode?.takeIf(String::isNotBlank) ?: item.sourceItemId
        val response = client.requestLoggedOnlineFoodResponse(
            provider = provider,
            action = "detail",
            url = "https://$host/api/v2/product/${code}.json",
            requestPayload = "fields=$PRODUCT_FIELDS",
            includeResponsePayload = detailedSearchLoggingEnabled()
        ) {
            header(HttpHeaders.UserAgent, userAgent)
            parameter("fields", PRODUCT_FIELDS)
        }
        val body = response.body
        val root = body.toJsonObject()
        val product = root?.get("product")?.asJsonObject()
        val details = product?.let(::toDetails)
        val providerStatus = root?.get("status")?.jsonPrimitive?.content
        return OnlineFoodSourceDetailResponse(
            statusCode = response.statusCode,
            details = details.takeIf { response.statusCode in 200..299 && providerStatus != "0" },
            errorReason = errorReason(response.statusCode, root, body)
                ?: if (providerStatus == "0") root?.get("status_verbose")?.jsonPrimitive?.content else null
        )
    }

    private suspend fun requestProductByCode(code: String): OnlineFoodSourceSearchResponse {
        val response = client.requestLoggedOnlineFoodResponse(
            provider = provider,
            action = "barcode-search",
            url = "https://$host/api/v2/product/${code}.json",
            requestPayload = "fields=$PRODUCT_FIELDS",
            includeResponsePayload = detailedSearchLoggingEnabled()
        ) {
            header(HttpHeaders.UserAgent, userAgent)
            parameter("fields", PRODUCT_FIELDS)
        }
        val body = response.body
        val root = body.toJsonObject()
        val product = root?.get("product")?.asJsonObject()
        val providerStatus = root?.get("status")?.jsonPrimitive?.content
        val item = product?.takeIf { providerStatus != "0" }?.let(::toSearchItem)
        return OnlineFoodSourceSearchResponse(
            statusCode = response.statusCode,
            items = listOfNotNull(item),
            errorReason = errorReason(response.statusCode, root, body)
                ?: if (providerStatus == "0") root?.get("status_verbose")?.jsonPrimitive?.content else null
        )
    }

    private fun toSearchItem(product: JsonObject): OnlineFoodSearchItem? {
        val code = product.stringValue("code")?.takeIf(String::isNotBlank) ?: return null
        val name = product.stringValue("product_name")
            ?: product.stringValue("product_name_en")
            ?: product.stringValue("generic_name")
            ?: return null
        val details = toDetails(product)
        return OnlineFoodSearchItem(
            provider = provider,
            sourceItemId = code,
            name = name,
            brand = product.brandValue(),
            description = product.stringValue("generic_name") ?: product.stringValue("ingredients_text"),
            barcode = code,
            details = details
        )
    }

    private fun toDetails(product: JsonObject): OnlineFoodDetails {
        val code = product.stringValue("code")
        val nutriments = product["nutriments"]?.asJsonObject()
        val perHundredGrams = nutrientValues(nutriments, "_100g")
        val servingMeasure = parseServingMeasure(
            servingSize = product.stringValue("serving_size"),
            servingQuantity = product.numberOrStringValue("serving_quantity")
        )
        val explicitServingValues = nutrientValues(nutriments, "_serving")
        val servingScale = servingMeasure?.grams?.div(100.0)
        val servingValues = servingScale?.let { scaleNutrients(perHundredGrams, it) }.orEmpty() + explicitServingValues
        val packageGrams = product.stringValue("quantity")?.let(::parsePackageMassGrams)
        val packageValues = packageGrams?.let { scaleNutrients(perHundredGrams, it / 100.0) }.orEmpty()

        val portions = buildList {
            if (servingValues.isNotEmpty()) {
                add(
                    OnlineFoodPortion(
                        label = "Serving",
                        quantity = servingMeasure?.quantity,
                        unitName = servingMeasure?.unitName,
                        nutrients = servingValues
                    )
                )
            }
            if (packageValues.isNotEmpty()) {
                add(
                    OnlineFoodPortion(
                        label = "Package",
                        quantity = 1.0,
                        unitName = "package",
                        nutrients = packageValues
                    )
                )
            }
            if (perHundredGrams.isNotEmpty()) {
                add(
                    OnlineFoodPortion(
                        label = "100 g",
                        quantity = 100.0,
                        unitName = "g",
                        nutrients = perHundredGrams
                    )
                )
            }
        }
        return OnlineFoodDetails(
            name = product.stringValue("product_name") ?: product.stringValue("product_name_en"),
            brand = product.brandValue(),
            description = product.stringValue("generic_name") ?: product.stringValue("ingredients_text"),
            barcodes = listOfNotNull(code),
            portions = portions
        )
    }

    private fun JsonObject.brandValue(): String? = stringValue("brands")
        ?.split(',')
        ?.map { brand ->
            val trimmedBrand = brand.trim()
            if (trimmedBrand.startsWith("xx:", ignoreCase = true)) trimmedBrand.drop(3).trim() else trimmedBrand
        }
        ?.filter(String::isNotEmpty)
        ?.joinToString(", ")
        ?.takeIf(String::isNotEmpty)

    private fun nutrientValues(nutriments: JsonObject?, suffix: String): Map<String, Double> =
        OPEN_FOOD_NUTRIENT_FIELDS.mapNotNull { field ->
            val sourceValue = nutriments?.numberValue("${field.key}$suffix")
                ?: if (suffix == "_100g" && field.key == "energy-kcal") {
                    nutriments?.numberValue("energy-kcal_value")
                } else {
                    null
                }
            sourceValue?.takeIf { it.isFinite() && it >= 0.0 }
                ?.let { field.typeId to (it * field.multiplier) }
        }.toMap()

    private fun scaleNutrients(values: Map<String, Double>, scale: Double): Map<String, Double> =
        values.mapValues { (_, value) -> value * scale }
            .filterValues { it.isFinite() && it >= 0.0 }

    private fun parseServingMeasure(servingSize: String?, servingQuantity: Double?): ProductMeasure? {
        val fromServingSize = servingSize?.let(::parseProductMeasure)
        if (fromServingSize != null) return fromServingSize
        return servingQuantity?.takeIf { it.isFinite() && it > 0.0 }
            ?.let { ProductMeasure(quantity = it, unitName = "g", grams = it) }
    }

    private fun parseProductMeasure(value: String): ProductMeasure? {
        val match = PRODUCT_MEASURE_REGEX.find(value) ?: return null
        val quantity = match.groupValues[1].toDecimalOrNull()?.takeIf { it.isFinite() && it > 0.0 } ?: return null
        val unit = match.groupValues[2].lowercase().replace(Regex("\\s+"), " ").trim()
        val normalizedUnit = when (unit) {
            "lb", "lbs", "pound", "pounds" -> "lb"
            "fl oz", "floz" -> "fl oz"
            else -> unit
        }
        val grams = quantity.toGrams(unit)
        return ProductMeasure(quantity = quantity, unitName = normalizedUnit, grams = grams)
    }

    private fun parsePackageMassGrams(value: String): Double? {
        val multipack = MULTIPACK_MASS_REGEX.find(value)
        if (multipack != null) {
            val count = multipack.groupValues[1].toDecimalOrNull() ?: return null
            val amount = multipack.groupValues[2].toDecimalOrNull() ?: return null
            val gramsPerUnit = amount.toGrams(multipack.groupValues[3]) ?: return null
            return (count * gramsPerUnit).takeIf { it.isFinite() && it > 0.0 }
        }
        val measure = PRODUCT_MEASURE_REGEX.find(value) ?: return null
        val quantity = measure.groupValues[1].toDecimalOrNull() ?: return null
        val grams = quantity.toGrams(measure.groupValues[2])
        return grams?.takeIf { it.isFinite() && it > 0.0 }
    }

    private fun Double.toGrams(unit: String): Double? = when (unit.lowercase().replace(" ", "")) {
        "mg" -> this / 1000.0
        "g" -> this
        "kg" -> this * 1000.0
        "oz", "ounce", "ounces" -> this * 28.349523125
        "lb", "lbs", "pound", "pounds" -> this * 453.59237
        else -> null
    }

    private fun String.toDecimalOrNull(): Double? = replace(',', '.').toDoubleOrNull()

    private fun JsonObject.numberOrStringValue(key: String): Double? =
        numberValue(key) ?: stringValue(key)?.toDecimalOrNull()

    private fun String.isBarcodeQuery(): Boolean = length in 8..14 && all(Char::isDigit)

    private fun String.toJsonObject(): JsonObject? = runCatching { Json.parseToJsonElement(this).jsonObject }.getOrNull()

    private fun JsonObject.stringValue(key: String): String? {
        val value = get(key) ?: return null
        val content = when (value) {
            is JsonArray -> value.mapNotNull { element ->
                (element as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotEmpty)
            }.joinToString(", ")
            is JsonPrimitive -> value.contentOrNull?.trim().orEmpty()
            else -> ""
        }
        return content.takeIf(String::isNotEmpty)
    }

    private fun JsonObject.numberValue(key: String): Double? = get(key)?.jsonPrimitive?.doubleOrNull

    private fun JsonElement.asJsonObject(): JsonObject? = this as? JsonObject

    private fun JsonElement.asJsonArray(): JsonArray? = this as? JsonArray

    private fun JsonElement.asProductObject(): JsonObject? {
        val hit = asJsonObject() ?: return null
        return hit["_source"]?.asJsonObject()
            ?: hit["source"]?.asJsonObject()
            ?: hit
    }

    private fun errorReason(statusCode: Int, root: JsonObject?, body: String): String? {
        if (statusCode in 200..299) return null
        val searchError = root?.get("errors")?.asJsonArray()?.firstNotNullOfOrNull { element ->
            element.asJsonObject()?.let { error ->
                error.stringValue("description") ?: error.stringValue("title") ?: error.stringValue("message")
            }
        }
        return root?.let { json ->
            searchError ?: listOf("status_verbose", "error", "message").firstNotNullOfOrNull { key -> json.stringValue(key) }
        } ?: body.trim().takeIf(String::isNotEmpty)
    }

    private companion object {
        const val PROVIDER = "openfoodfacts"
        const val MAX_SEARCH_RESULTS = 20
        const val PRODUCT_FIELDS = "code,product_name,product_name_en,brands,generic_name,ingredients_text,quantity,serving_size,serving_quantity,nutriments"
        const val SEARCH_HOST = "search.openfoodfacts.org"
    }
}

private data class ProductMeasure(
    val quantity: Double,
    val unitName: String,
    val grams: Double?
)

private data class OpenFoodNutrientField(
    val typeId: String,
    val key: String,
    val multiplier: Double = 1.0
)

private val OPEN_FOOD_NUTRIENT_FIELDS = listOf(
    OpenFoodNutrientField("nutrient-energy", "energy-kcal"),
    OpenFoodNutrientField("nutrient-total-fat", "fat"),
    OpenFoodNutrientField("nutrient-saturated-fat", "saturated-fat"),
    OpenFoodNutrientField("nutrient-trans-fat", "trans-fat"),
    OpenFoodNutrientField("nutrient-cholesterol", "cholesterol"),
    OpenFoodNutrientField("nutrient-sodium", "sodium", 1000.0),
    OpenFoodNutrientField("nutrient-total-carbohydrate", "carbohydrates"),
    OpenFoodNutrientField("nutrient-dietary-fiber", "fiber"),
    OpenFoodNutrientField("nutrient-total-sugars", "sugars"),
    OpenFoodNutrientField("nutrient-protein", "proteins"),
    OpenFoodNutrientField("nutrient-calcium", "calcium"),
    OpenFoodNutrientField("nutrient-iron", "iron"),
    OpenFoodNutrientField("nutrient-potassium", "potassium")
)

private val PRODUCT_MEASURE_REGEX = Regex(
    "(?i)(\\d+(?:[.,]\\d+)?)\\s*(fl\\s?oz|kg|mg|g|ml|l|oz|lbs?|ounces?|pounds?)\\b"
)
private val MULTIPACK_MASS_REGEX = Regex(
    "(?i)(\\d+(?:[.,]\\d+)?)\\s*[x×]\\s*(\\d+(?:[.,]\\d+)?)\\s*(kg|mg|g|oz|lbs?|ounces?|pounds?)\\b"
)

fun openFoodFactsUserAgent(platform: String, version: String): String =
    "HealthCoach - $platform - $version - (support@thomaslbaker.com)"