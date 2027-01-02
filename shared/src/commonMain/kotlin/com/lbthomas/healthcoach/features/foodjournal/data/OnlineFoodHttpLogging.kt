package com.lbthomas.healthcoach.features.foodjournal.data

import com.lbthomas.healthcoach.core.logging.LoggingConfig
import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.request
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpMethod
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlin.time.TimeSource

internal data class LoggedOnlineFoodResponse(
    val statusCode: Int,
    val body: String
)

internal suspend fun HttpClient.requestLoggedOnlineFoodResponse(
    provider: String,
    action: String,
    url: String,
    requestPayload: String,
    method: HttpMethod = HttpMethod.Get,
    secrets: List<String> = emptyList(),
    includeResponsePayload: Boolean = false,
    configureRequest: HttpRequestBuilder.() -> Unit = {}
): LoggedOnlineFoodResponse {
    val startedAt = TimeSource.Monotonic.markNow()
    var requestUrl = url
    var statusCode: Int? = null
    try {
        val response = request(url) {
            this.method = method
            configureRequest()
        }
        requestUrl = response.call.request.url.toString()
        statusCode = response.status.value
        val body = response.bodyAsText()
        logOnlineFoodHttpExchange(
            provider = provider,
            action = action,
            method = method.value,
            url = requestUrl,
            requestPayload = requestPayload,
            statusCode = statusCode,
            elapsedMillis = startedAt.elapsedNow().inWholeMilliseconds,
            responsePayload = body,
            includeResponsePayload = includeResponsePayload,
            secrets = secrets
        )
        return LoggedOnlineFoodResponse(statusCode, body)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        logOnlineFoodHttpExchange(
            provider = provider,
            action = action,
            method = method.value,
            url = requestUrl,
            requestPayload = requestPayload,
            statusCode = statusCode,
            elapsedMillis = startedAt.elapsedNow().inWholeMilliseconds,
            responsePayload = "Request failed: ${e.message ?: "unknown error"}",
            includeResponsePayload = includeResponsePayload,
            secrets = secrets
        )
        throw e
    }
}

internal fun logOnlineFoodHttpExchange(
    provider: String,
    action: String,
    url: String,
    requestPayload: String,
    statusCode: Int?,
    elapsedMillis: Long,
    responsePayload: String,
    method: String = "GET",
    includeResponsePayload: Boolean = false,
    secrets: List<String> = emptyList()
) {
    val message = formatOnlineFoodHttpLogMessage(
        provider = provider,
        action = action,
        method = method,
        url = url,
        requestPayload = requestPayload,
        statusCode = statusCode,
        elapsedMillis = elapsedMillis,
        responsePayload = responsePayload,
        includeResponsePayload = includeResponsePayload,
        secrets = secrets
    )
    if (statusCode != null && statusCode in 200..299) {
        LoggingConfig.onlineFoodLogger.i(message)
    } else {
        LoggingConfig.onlineFoodLogger.w(message)
    }
}

internal fun formatOnlineFoodHttpLogMessage(
    provider: String,
    action: String,
    url: String,
    requestPayload: String,
    statusCode: Int?,
    elapsedMillis: Long,
    responsePayload: String,
    method: String = "GET",
    includeResponsePayload: Boolean = false,
    secrets: List<String> = emptyList()
): String {
    val responseSummary = responsePayloadSummary(responsePayload)
    val requestFailure = responsePayload.startsWith("Request failed: ")
    val messageLines = mutableListOf(
        "Online food HTTP exchange provider=$provider action=$action",
        "method=$method",
        "url=${redactOnlineFoodLogValue(url, secrets)}",
        "requestPayload=${redactOnlineFoodLogValue(requestPayload, secrets)}",
        "responseStatus=${statusCode ?: "no response"}",
        "elapsedMs=$elapsedMillis"
    )
    if (statusCode != null && !requestFailure) {
        messageLines += "responseSizeBytes=${responsePayload.encodeToByteArray().size}"
        messageLines += "resultCount=${responseSummary.resultCount ?: "unavailable"}"
        val reason = responseSummary.reason
            ?: responsePayload.takeIf { statusCode !in 200..299 }
        reason?.let {
            val safeReason = redactOnlineFoodLogValue(it, secrets)
                .replace('\n', ' ')
                .take(MAX_LOGGED_RESPONSE_REASON_LENGTH)
            messageLines += "responseReason=$safeReason"
        }
        if (includeResponsePayload) {
            messageLines += "responsePayload=${redactOnlineFoodLogValue(responsePayload, secrets)}"
        }
    } else {
        if (statusCode != null) {
            messageLines += "responseSizeBytes=unavailable"
            messageLines += "resultCount=unavailable"
        }
        val safeError = redactOnlineFoodLogValue(responsePayload, secrets)
            .replace('\n', ' ')
            .take(MAX_LOGGED_RESPONSE_REASON_LENGTH)
        messageLines += "requestError=$safeError"
    }
    return messageLines.joinToString("\n")
}

private fun responsePayloadSummary(payload: String): OnlineFoodResponseLogSummary {
    val root = runCatching { Json.parseToJsonElement(payload) }.getOrNull()
    val objectValue = root as? JsonObject
    val resultCount = when {
        root is JsonArray -> root.size
        objectValue?.get("hits") is JsonArray -> (objectValue["hits"] as JsonArray).size
        objectValue?.get("foods") is JsonArray -> (objectValue["foods"] as JsonArray).size
        objectValue?.get("products") is JsonArray -> (objectValue["products"] as JsonArray).size
        objectValue?.get("count") is JsonPrimitive -> objectValue["count"]?.jsonPrimitive?.intOrNull
        objectValue?.get("product") is JsonObject -> (objectValue["status"] as? JsonPrimitive)?.contentOrNull
            ?.let { if (it == "0") 0 else 1 }
        objectValue?.containsKey("fdcId") == true || objectValue?.get("foodNutrients") is JsonArray -> 1
        else -> null
    }
    val reason = objectValue?.let { value ->
        value["errors"]?.let { errors ->
            (errors as? JsonArray)?.firstOrNull() as? JsonObject
        }?.let { error ->
            error.stringValue("description") ?: error.stringValue("title")
        } ?: value.stringValue("status_verbose")
            ?: value.stringValue("message")
            ?: value["error"]?.let { error ->
                (error as? JsonObject)?.let { it.stringValue("message") ?: it.stringValue("description") }
                    ?: (error as? JsonPrimitive)?.contentOrNull
            }
    }
    return OnlineFoodResponseLogSummary(resultCount, reason)
}

private fun JsonObject.stringValue(key: String): String? =
    (this[key] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotEmpty)

private data class OnlineFoodResponseLogSummary(val resultCount: Int?, val reason: String?)

private const val MAX_LOGGED_RESPONSE_REASON_LENGTH = 500

internal fun redactOnlineFoodLogValue(value: String, secrets: List<String> = emptyList()): String {
    var redacted = value.replace(API_KEY_ASSIGNMENT_REGEX, "$1[REDACTED]")
    secrets.filter(String::isNotBlank).forEach { secret ->
        redacted = redacted.replace(secret, "[REDACTED]")
    }
    return redacted
}

private val API_KEY_ASSIGNMENT_REGEX = Regex(
    "(?i)(api[_-]?key[\"']?\\s*[=:]\\s*[\"']?)[^\"'&\\s,;}\\]]+"
)