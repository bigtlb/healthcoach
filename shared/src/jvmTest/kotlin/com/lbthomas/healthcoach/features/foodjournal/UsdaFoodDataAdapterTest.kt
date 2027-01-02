package com.lbthomas.healthcoach.features.foodjournal

import com.lbthomas.healthcoach.features.foodjournal.data.OnlineFoodSearchItem
import com.lbthomas.healthcoach.features.foodjournal.data.UsdaFoodDataAdapter
import com.lbthomas.healthcoach.features.foodjournal.data.USDA_DEMO_KEY
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertEquals

class UsdaFoodDataAdapterTest {

    @Test
    fun searchUsesDemoKeyAndMapsFoodIdentityBarcodeAndNutrients() = kotlinx.coroutines.runBlocking {
        var path = ""
        var query = ""
        var apiKey = ""
        val client = HttpClient(MockEngine { request ->
            path = request.url.encodedPath
            query = request.url.parameters["query"].orEmpty()
            apiKey = request.url.parameters["api_key"].orEmpty()
            respond(
                content = """{"foods":[{"fdcId":123,"description":"Rolled oats","brandOwner":"USDA Brand","gtinUpc":"0001234567890","foodNutrients":[{"nutrientId":1008,"nutrientName":"Energy","value":379,"unitName":"KCAL"},{"number":"203","name":"Protein","amount":16.0}]}]}""",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json")
            )
        })
        val adapter = UsdaFoodDataAdapter(client)

        val response = adapter.search("rolled oats")
        val item = response.items.single()

        assertEquals("/fdc/v1/foods/search", path)
        assertEquals("rolled oats", query)
        assertEquals(USDA_DEMO_KEY, apiKey)
        assertEquals("usda", item.provider)
        assertEquals("123", item.sourceItemId)
        assertEquals("0001234567890", item.barcode)
        assertEquals(379.0, item.details?.portions?.single()?.nutrients?.get("nutrient-energy"))
        assertEquals(16.0, item.details?.portions?.single()?.nutrients?.get("nutrient-protein"))
        client.close()
    }

    @Test
    fun selectedFoodDetailUsesFdcIdentityAndDemoKey() = kotlinx.coroutines.runBlocking {
        var path = ""
        var apiKey = ""
        val client = HttpClient(MockEngine { request ->
            path = request.url.encodedPath
            apiKey = request.url.parameters["api_key"].orEmpty()
            respond(
                content = """{"fdcId":321,"description":"Oats","foodNutrients":[{"nutrient":{"id":1008,"name":"Energy","unitName":"kcal"},"amount":390}]}""",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json")
            )
        })
        val adapter = UsdaFoodDataAdapter(client)

        val details = adapter.loadDetails(
            OnlineFoodSearchItem(provider = "usda", sourceItemId = "321", name = "Oats")
        )

        assertEquals("/fdc/v1/food/321", path)
        assertEquals(USDA_DEMO_KEY, apiKey)
        assertEquals(390.0, details.details?.portions?.single()?.nutrients?.get("nutrient-energy"))
        client.close()
    }

    @Test
    fun searchPreservesRateLimitStatusAndNestedErrorMessage() = kotlinx.coroutines.runBlocking {
        val client = HttpClient(MockEngine {
            respond(
                content = """{"error":{"code":"OVER_RATE_LIMIT","message":"You have exceeded your rate limit. Try again later."}}""",
                status = HttpStatusCode.TooManyRequests,
                headers = headersOf(HttpHeaders.ContentType, "application/json")
            )
        })
        val adapter = UsdaFoodDataAdapter(client)

        val response = adapter.search("honeycrisp apple")

        assertEquals(HttpStatusCode.TooManyRequests.value, response.statusCode)
        assertEquals("You have exceeded your rate limit. Try again later.", response.errorReason)
        assertEquals(emptyList(), response.items)
        client.close()
    }
}