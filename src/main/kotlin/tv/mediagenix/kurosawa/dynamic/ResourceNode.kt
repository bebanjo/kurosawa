package tv.mediagenix.kurosawa.dynamic

import tv.mediagenix.kurosawa.internal.HttpExchange
import tv.mediagenix.kurosawa.internal.ServiceTransport
import tv.mediagenix.kurosawa.internal.parseJsonResponse
import tv.mediagenix.kurosawa.json.ValueConverter
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** An immutable resource path. Navigation never performs HTTP. */
public open class ResourceNode internal constructor(
    private val transport: ServiceTransport,
    private val converter: ValueConverter,
    private val segments: List<String>,
) {
    /** Shares the immutable path, converter and service session with a navigation facade. */
    internal constructor(resource: ResourceNode) : this(resource.transport, resource.converter, resource.segments)

    /** Varargs let brackets navigate while get(id: String) remains a suspend HTTP operation. */
    public operator fun get(vararg pathSegments: String): ResourceNode {
        require(pathSegments.isNotEmpty()) { "At least one resource segment is required" }
        pathSegments.forEach { segment ->
            require(segment.isNotEmpty() && segment != "." && segment != ".." && '\\' !in segment) {
                "Resource segments must not be empty or contain traversal segments or backslashes"
            }
        }
        return ResourceNode(transport, converter, segments + pathSegments)
    }

    public suspend fun get(): ResourceDocument = document(request().body)

    public suspend fun get(id: String): ResourceDocument = this[id].get()

    public suspend fun list(
        vararg filters: Pair<String, Any?>,
        configure: QueryOptions.() -> Unit = {},
    ): List<ResourceDocument> {
        val query = QueryOptions().apply(configure).build(filters, converter)
        val response = request(parameters = query)
        val array = response.body as? JsonArray
            ?: throw UnexpectedResponseException("Expected a JSON array; use request() to inspect other response shapes")
        return array.map { document(it) }
    }

    public suspend fun create(configure: PayloadBuilder.() -> Unit): MutationResult =
        mutate("POST", configure)

    public suspend fun update(id: String, configure: PayloadBuilder.() -> Unit): MutationResult =
        this[id].mutate("PUT", configure)

    public suspend fun delete(id: String): MutationResult = this[id].delete()

    public suspend fun delete(): MutationResult = mutation(request("DELETE"))

    /** Explicit access to arbitrary JSON, response metadata, query dialects, and HTTP methods. */
    public suspend fun request(
        method: String = "GET",
        parameters: Map<String, String> = emptyMap(),
        body: JsonElement? = null,
    ): ResourceResponse {
        require(method in setOf("GET", "POST", "PUT", "DELETE", "PATCH", "HEAD", "OPTIONS")) {
            "Unsupported HTTP method"
        }
        val path = segments.joinToString("/") { URLEncoder.encode(it, StandardCharsets.UTF_8).replace("+", "%20") }
        return response(transport.request(method, path, parameters.toMap(), body?.toString()))
    }

    private suspend fun mutate(method: String, configure: PayloadBuilder.() -> Unit): MutationResult {
        val body = PayloadBuilder().apply(configure).build(converter)
        return mutation(request(method, body = body))
    }

    private fun mutation(response: ResourceResponse): MutationResult = MutationResult(
        response,
        (response.body as? JsonObject)?.let { ResourceDocument(it, converter) },
    )

    private fun document(body: JsonElement?): ResourceDocument = ResourceDocument(
        body as? JsonObject ?: throw UnexpectedResponseException("Expected a JSON object"), converter,
    )

    private fun response(exchange: HttpExchange): ResourceResponse {
        val body = if (exchange.body.isBlank()) null else parseJsonResponse(exchange.body)
        return ResourceResponse(exchange.status, exchange.headers, body)
    }
}
