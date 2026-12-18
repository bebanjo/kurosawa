package tv.mediagenix.kurosawa.internal

import tv.mediagenix.kurosawa.dynamic.UnexpectedResponseException
import kotlinx.serialization.json.*

private val jsonNumber = Regex("-?(0|[1-9][0-9]*)(\\.[0-9]+)?([eE][+-]?[0-9]+)?")

/** Tree parsing alone accepts some unquoted literals; require actual JSON tokens too. */
internal fun parseJsonResponse(body: String): JsonElement = try {
    Json.parseToJsonElement(body).also { validateTokens(it) }
} catch (_: Exception) {
    throw UnexpectedResponseException("API returned an invalid JSON response")
}

private fun validateTokens(value: JsonElement) {
    when (value) {
        JsonNull -> Unit
        is JsonObject -> value.values.forEach { validateTokens(it) }
        is JsonArray -> value.forEach { validateTokens(it) }
        is JsonPrimitive -> require(value.isString || value.booleanOrNull != null || jsonNumber.matches(value.content))
    }
}
