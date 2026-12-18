package tv.mediagenix.kurosawa

/** An unsuccessful HTTP response. The response body is not included in the exception message. */
public class ApiException(
    public val statusCode: Int,
    public val responseBody: String,
) : RuntimeException("External API returned HTTP $statusCode") {
    /** Structured server details remain available without embedding them in the log message. */
    public val error: kotlinx.serialization.json.JsonObject? by lazy {
        runCatching {
            kotlinx.serialization.json.Json.parseToJsonElement(responseBody) as? kotlinx.serialization.json.JsonObject
        }.getOrNull()
    }
}
