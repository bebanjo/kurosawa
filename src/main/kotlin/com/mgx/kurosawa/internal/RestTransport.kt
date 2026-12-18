package com.mgx.kurosawa.internal

import com.mgx.kurosawa.ApiException
import com.mgx.kurosawa.KurosawaConfig
import com.mgx.kurosawa.auth.Authentication
import com.mgx.kurosawa.auth.AuthenticationException
import com.mgx.kurosawa.auth.Credentials
import com.mgx.kurosawa.auth.MediagenixSession
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.accept
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import java.io.Closeable
import java.net.URI
import java.util.Base64
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@PublishedApi
internal class RestTransport(config: KurosawaConfig, private val engine: HttpClientEngine) : Closeable {
    private val baseUrl = config.baseUrl.trimEnd('/') + "/"
    private val authentication = requireNotNull(config.authentication)
    private val session = (authentication as? Authentication.Mediagenix)?.let { auth ->
        MediagenixSession { login(auth.credentials) }
    }
    private val client = HttpClient(engine) {
        // Never forward credentials through a redirect to an unknown destination.
        followRedirects = false
        install(HttpTimeout) {
            requestTimeoutMillis = config.requestTimeout.inWholeMilliseconds
        }
    }

    @PublishedApi
    internal val json: Json = Json { ignoreUnknownKeys = true }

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

        var authorization = authorizationHeader()
        var response = send(method, path, query, body, authorization)
        if (response.status == 401 && session != null) {
            session.invalidate(requireNotNull(authorization).removePrefix("Bearer "))
            // Reads may be retried once. Never automatically replay a write.
            if (method == "GET") {
                authorization = authorizationHeader()
                response = send(method, path, query, body, authorization)
                if (response.status == 401) {
                    session.invalidate(requireNotNull(authorization).removePrefix("Bearer "))
                }
            }
        }
        if (response.status !in 200..299) {
            throw ApiException(response.status, response.body)
        }
        return response.body
    }

    private suspend fun authorizationHeader(): String? = when (val auth = authentication) {
        Authentication.None -> null
        is Authentication.Mediagenix -> "Bearer ${requireNotNull(session).token()}"
        is Authentication.Basic -> {
            val credentials = "${auth.credentials.username}:${auth.credentials.password}"
            "Basic ${Base64.getEncoder().encodeToString(credentials.toByteArray(Charsets.UTF_8))}"
        }
        is Authentication.Bearer -> "Bearer ${validateToken(auth.tokenProvider(auth.credentials))}"
    }

    private suspend fun login(credentials: Credentials): String {
        val response = send(
            "POST", "login", emptyMap(),
            json.encodeToString(LoginRequest(credentials.username, credentials.password)), null,
        )
        if (response.status !in 200..299) {
            throw AuthenticationException("Mediagenix login returned HTTP ${response.status}")
        }
        val result = try {
            json.decodeFromString<LoginResponse>(response.body)
        } catch (_: SerializationException) {
            throw AuthenticationException("Mediagenix login returned an invalid response")
        }
        if (result.statusCode != "0") {
            throw AuthenticationException("Mediagenix login was rejected")
        }
        return validateToken(result.token)
    }

    private fun validateToken(token: String?): String {
        if (token.isNullOrBlank() || token.any { it.isWhitespace() || it.isISOControl() }) {
            throw AuthenticationException("Authentication returned an invalid bearer token")
        }
        return token
    }

    private suspend fun send(
        method: String,
        path: String,
        query: Map<String, String>,
        body: String?,
        authorization: String?,
    ): Response {
        val response = client.request(baseUrl + path) {
            this.method = HttpMethod.parse(method)
            accept(ContentType.Application.Json)
            url { query.forEach { (key, value) -> parameters.append(key, value) } }
            if (authorization != null) headers.append(HttpHeaders.Authorization, authorization)
            if (body != null) {
                contentType(ContentType.Application.Json)
                setBody(body)
            }
        }
        return Response(response.status.value, response.bodyAsText())
    }

    @PublishedApi
    internal inline fun <reified Response> decode(body: String): Response =
        if (Response::class == Unit::class) Unit as Response else json.decodeFromString<Response>(body)

    override fun close() {
        client.close()
        engine.close()
    }

    private class Response(val status: Int, val body: String)

    @Serializable
    private class LoginRequest(val username: String, val password: String)

    @Serializable
    private class LoginResponse(val statusCode: String, val token: String? = null)
}
