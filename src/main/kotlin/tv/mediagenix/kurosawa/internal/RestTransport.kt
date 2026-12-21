package tv.mediagenix.kurosawa.internal

import tv.mediagenix.kurosawa.KurosawaConfig
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.accept
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import java.io.Closeable
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.serialization.json.Json

@PublishedApi
internal class RestTransport(config: KurosawaConfig, private val engine: HttpClientEngine) : Closeable {
    private val baseUrl = config.baseUrl.trimEnd('/') + "/"
    private val authentication = requireNotNull(config.authentication)
    private val addresses = config.serviceAddresses.toMap()
    private val scopes = ConcurrentHashMap<String, ServiceTransport>()
    private val closed = AtomicBoolean(false)
    private val legacy = ServiceTransport(this, baseUrl, authentication)
    private val client = HttpClient(engine) {
        followRedirects = false
        install(HttpTimeout) { requestTimeoutMillis = config.requestTimeout.inWholeMilliseconds }
    }

    @PublishedApi
    internal val json: Json = Json { ignoreUnknownKeys = true }

    internal fun service(name: String): ServiceTransport {
        ensureOpen()
        return scopes.computeIfAbsent(name) {
            val address = addresses[name] ?: when (name) {
                "sports" -> baseUrl + "sport/v1/"
                "trailer" -> baseUrl + "trailer/v1/"
                else -> throw IllegalArgumentException("No address configured for service '$name'")
            }
            ServiceTransport(this, address.trimEnd('/') + "/", authentication)
        }
    }

    @PublishedApi
    internal suspend fun request(
        method: String,
        path: String,
        query: Map<String, String>,
        body: String? = null,
    ): String {
        val uri = URI(path)
        require(!uri.isAbsolute && uri.rawAuthority == null && !path.startsWith('/')) {
            "Use a relative path without a leading slash"
        }
        require(uri.rawQuery == null && uri.rawFragment == null && '\\' !in path) {
            "Pass query parameters separately; fragments and backslashes are not supported"
        }
        require(uri.path.split('/').none { it == "." || it == ".." }) {
            "Path must not contain traversal segments"
        }
        return legacy.request(method, path, query, body).body
    }

    internal fun ensureOpen() {
        check(!closed.get()) { "Kurosawa client has been closed" }
    }

    internal suspend fun send(
        address: String,
        method: String,
        path: String,
        query: Map<String, String>,
        body: String?,
        authorization: String?,
    ): HttpExchange {
        ensureOpen()
        val response = client.request(address + path) {
            this.method = HttpMethod.parse(method)
            accept(ContentType.Application.Json)
            url { query.forEach { (key, value) -> parameters.append(key, value) } }
            if (authorization != null) headers.append(HttpHeaders.Authorization, authorization)
            if (body != null) {
                contentType(ContentType.Application.Json)
                setBody(body)
            }
        }
        return HttpExchange(response.status.value, response.bodyAsText(),
            response.headers.entries().associate { it.key to it.value.toList() })
    }

    @PublishedApi
    internal inline fun <reified Response> decode(body: String): Response =
        if (Response::class == Unit::class) Unit as Response else json.decodeFromString<Response>(body)

    override fun close() {
        if (closed.compareAndSet(false, true)) {
            try { client.close() } finally { engine.close() }
        }
    }
}
