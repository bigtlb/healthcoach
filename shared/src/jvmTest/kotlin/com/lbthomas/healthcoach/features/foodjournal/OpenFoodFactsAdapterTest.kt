package com.lbthomas.healthcoach.features.foodjournal

import com.lbthomas.healthcoach.features.foodjournal.data.OpenFoodFactsAdapter
import com.lbthomas.healthcoach.features.foodjournal.data.formatOnlineFoodHttpLogMessage
import com.lbthomas.healthcoach.features.foodjournal.data.openFoodFactsUserAgent
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OpenFoodFactsAdapterTest {

    @Test
    fun textSearchUsesSearchALiciousPostAndMapsNutrientsAndUserAgent() = kotlinx.coroutines.runBlocking {
        var path = ""
        var host = ""
        var method = ""
        var requestPayload = ""
        var userAgent = ""
        var contentType = ""
        val client = HttpClient(MockEngine { request ->
            path = request.url.encodedPath
            host = request.url.host
            method = request.method.value
            requestPayload = (request.body as? TextContent)?.text.orEmpty()
            userAgent = request.headers[HttpHeaders.UserAgent].orEmpty()
            contentType = (request.body as? TextContent)?.contentType?.toString().orEmpty()
            respond(
                content = """{"hits":[{"code":"0031000007447","brands":["xx:banquet"],"quantity":"8 oz","serving_quantity":227.0,"serving_size":"1 Meal (227 g) (227 g)","nutriments":{"energy-kcal_100g":128.0,"fat_100g":4.85,"saturated-fat_100g":1.76,"carbohydrates_100g":15.42,"sugars_100g":5.29,"proteins_100g":5.29,"fiber_100g":1.3,"salt_100g":0.97,"sodium_100g":0.388},"product_name":"BANQUET Basic BBQ Backyard BBQ Meal, 8 OZ","product_name_en":"BANQUET Basic BBQ Backyard BBQ Meal, 8 OZ","ingredients_text":"Ingredients"}]}""",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json")
            )
        })
        val adapter = OpenFoodFactsAdapter(client, openFoodFactsUserAgent("Desktop", "1.2.3"))

        val response = adapter.search("banquet backyard")
        val item = response.items.single()

        assertEquals("/search", path)
        assertEquals("search.openfoodfacts.org", host)
        assertEquals("POST", method)
        assertEquals("application/json", contentType.substringBefore(';'))
        val requestJson = Json.parseToJsonElement(requestPayload).jsonObject
        assertEquals("banquet backyard", requestJson["q"]?.jsonPrimitive?.content)
        assertEquals("20", requestJson["page_size"]?.jsonPrimitive?.content)
        assertTrue("nutriments" in requestJson["fields"]?.toString().orEmpty())
        assertEquals("HealthCoach - Desktop - 1.2.3 - (support@thomaslbaker.com)", userAgent)
        assertEquals("search.openfoodfacts.org", adapter.hostForSearch("rolled oats"))
        assertEquals("world.openfoodfacts.org", adapter.hostForSearch("0123456789012"))
        assertEquals("openfoodfacts", item.provider)
        assertEquals("0031000007447", item.sourceItemId)
        assertEquals("BANQUET Basic BBQ Backyard BBQ Meal, 8 OZ", item.name)
        assertEquals("banquet", item.brand)
        assertEquals("banquet", item.details?.brand)
        assertEquals(listOf("Serving", "Package", "100 g"), item.details?.portions?.map { it.label })
        assertEquals(290.56, item.details?.portions?.first()?.nutrients?.get("nutrient-energy"))
        client.close()
    }

    @Test
    fun barcodeSearchUsesProductLookupAndMapsNotFoundReason() = kotlinx.coroutines.runBlocking {
        var path = ""
        var host = ""
        val client = HttpClient(MockEngine { request ->
            path = request.url.encodedPath
            host = request.url.host
            respond(
                content = """{"status":0,"status_verbose":"product not found"}""",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json")
            )
        })
        val adapter = OpenFoodFactsAdapter(client, openFoodFactsUserAgent("Android", "1.2.3"))

        val response = adapter.search("0123456789012")

        assertEquals("/api/v2/product/0123456789012.json", path)
        assertEquals("world.openfoodfacts.org", host)
        assertEquals(HttpStatusCode.OK.value, response.statusCode)
        assertEquals(emptyList(), response.items)
        assertEquals("product not found", response.errorReason)
        client.close()
    }

    @Test
    fun textSearchMapsSearchALiciousErrorDetails() = kotlinx.coroutines.runBlocking {
        val client = HttpClient(MockEngine {
            respond(
                content = """{"errors":[{"title":"Unavailable","description":"Search index is restarting","status":503}]}""",
                status = HttpStatusCode.ServiceUnavailable,
                headers = headersOf(HttpHeaders.ContentType, "application/json")
            )
        })
        val adapter = OpenFoodFactsAdapter(client, openFoodFactsUserAgent("Desktop", "1.2.3"))

        val response = adapter.search("rolled oats")

        assertEquals(HttpStatusCode.ServiceUnavailable.value, response.statusCode)
        assertEquals("Search index is restarting", response.errorReason)
        client.close()
    }

    @Test
    fun barcodeSearchPreservesProductOpener503StatusAndReason() = kotlinx.coroutines.runBlocking {
        var path = ""
        val client = HttpClient(MockEngine { request ->
            path = request.url.encodedPath
            respond(
                content = """{"error":"Product service unavailable"}""",
                status = HttpStatusCode.ServiceUnavailable,
                headers = headersOf(HttpHeaders.ContentType, "application/json")
            )
        })
        val adapter = OpenFoodFactsAdapter(client, openFoodFactsUserAgent("Android", "1.2.3"))

        val response = adapter.search("0123456789012")

        assertEquals("/api/v2/product/0123456789012.json", path)
        assertEquals(HttpStatusCode.ServiceUnavailable.value, response.statusCode)
        assertEquals("Product service unavailable", response.errorReason)
        client.close()
    }

    @Test
    fun textSearchPreservesRateLimitStatusAndReason() = kotlinx.coroutines.runBlocking {
        val client = HttpClient(MockEngine {
            respond(
                content = """{"detail":"Too many requests"}""",
                status = HttpStatusCode.TooManyRequests,
                headers = headersOf(HttpHeaders.ContentType, "application/json")
            )
        })
        val adapter = OpenFoodFactsAdapter(client, openFoodFactsUserAgent("Desktop", "1.2.3"))

        val response = adapter.search("rolled oats")

        assertEquals(HttpStatusCode.TooManyRequests.value, response.statusCode)
        assertEquals("{\"detail\":\"Too many requests\"}", response.errorReason)
        assertEquals(emptyList(), response.items)
        client.close()
    }

    @Test
    fun barcodeSearchMapsServingPackageAndPerHundredGramNutrition() = kotlinx.coroutines.runBlocking {
        val client = HttpClient(MockEngine {
            respond(
                content = """{"status":1,"product":{"code":"0031000109479","product_name":"Double Backyard BBQ","brands":"Banquet","quantity":"400 g","serving_size":"1 tray (280 g)","serving_quantity":280,"nutriments":{"energy-kcal_100g":156,"energy-kcal_serving":436.8,"fat_100g":7.05882352941176,"fat_serving":19.7647,"sodium_100g":0.382352941176471,"sodium_serving":1.07}}}""",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json")
            )
        })
        val adapter = OpenFoodFactsAdapter(client, openFoodFactsUserAgent("Desktop", "1.2.3"))

        val item = adapter.search("0031000109479").items.single()
        val portions = item.details!!.portions

        assertEquals(listOf("Serving", "Package", "100 g"), portions.map { it.label })
        assertEquals(280.0, portions[0].quantity)
        assertEquals("g", portions[0].unitName)
        assertEquals(436.8, portions[0].nutrients["nutrient-energy"])
        assertEquals(1.0, portions[1].quantity)
        assertEquals("package", portions[1].unitName)
        assertEquals(624.0, portions[1].nutrients["nutrient-energy"])
        assertEquals(156.0, portions[2].nutrients["nutrient-energy"])
        assertEquals(1070.0, portions[0].nutrients["nutrient-sodium"])
        client.close()
    }

    @Test
    fun onlineHttpDiagnosticsIncludePayloadStatusDurationAndRedactApiKeys() {
        val message = formatOnlineFoodHttpLogMessage(
            provider = "usda",
            action = "search",
            url = "https://api.nal.usda.gov/fdc/v1/foods/search?api_key=user-secret&query=beans",
            requestPayload = "api_key=user-secret, query=beans",
            statusCode = 403,
            elapsedMillis = 45,
            responsePayload = """{"error":"api_key":"user-secret access denied"} user-secret""",
            method = "POST",
            includeResponsePayload = true,
            secrets = listOf("user-secret", "DEMO_KEY")
        )

        assertTrue("method=POST" in message)

        assertTrue("url=" in message)
        assertTrue("requestPayload=" in message)
        assertTrue("responsePayload=" in message)
        assertTrue("responseStatus=403" in message)
        assertTrue("elapsedMs=45" in message)
        assertTrue("api_key=[REDACTED]" in message)
        assertFalse("user-secret" in message)
    }

    @Test
    fun onlineHttpDiagnosticsOmitDetailedResponseByDefaultButIncludeSizeAndResultCount() {
        val response = """{"hits":[{},{}],"count":2}"""
        val message = formatOnlineFoodHttpLogMessage(
            provider = "openfoodfacts",
            action = "search",
            url = "https://search.openfoodfacts.org/search",
            requestPayload = "{\"q\":\"beans\"}",
            statusCode = 200,
            elapsedMillis = 12,
            responsePayload = response
        )

        assertTrue("responseSizeBytes=${response.encodeToByteArray().size}" in message)
        assertTrue("resultCount=2" in message)
        assertFalse("responsePayload=" in message)
        assertFalse(response in message)
    }

    @Test
    fun compactHttpDiagnosticsRetainErrorReasonWithoutFullErrorBody() {
        val response = """{"error":"quota exceeded","detail":"additional response data"}"""
        val message = formatOnlineFoodHttpLogMessage(
            provider = "usda",
            action = "search",
            url = "https://api.nal.usda.gov/fdc/v1/foods/search",
            requestPayload = "query=beans",
            statusCode = 429,
            elapsedMillis = 18,
            responsePayload = response
        )

        assertTrue("responseReason=quota exceeded" in message)
        assertTrue("responseSizeBytes=${response.encodeToByteArray().size}" in message)
        assertFalse("responsePayload=" in message)
        assertFalse(response in message)
    }
}