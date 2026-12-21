package tv.mediagenix.kurosawa.internal

import tv.mediagenix.kurosawa.ApiException
import tv.mediagenix.kurosawa.auth.Authentication
import tv.mediagenix.kurosawa.auth.AuthenticationException
import tv.mediagenix.kurosawa.auth.Credentials
import tv.mediagenix.kurosawa.auth.MediagenixSession
import java.util.Base64
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.JsonNames

internal class ServiceTransport(
    private val owner: RestTransport,
    private val address: String,
    private val authentication: Authentication,
) {
    private val session = (authentication as? Authentication.Mediagenix)?.let { auth ->
        MediagenixSession { login(auth.credentials) }
    }

    suspend fun request(method: String, path: String, query: Map<String, String>, body: String? = null): HttpExchange {
        owner.ensureOpen()
        var authorization = authorizationHeader()
        var response = owner.send(address, method, path, query, body, authorization)
        if (response.status == 401 && session != null) {
            session.invalidate(requireNotNull(authorization).removePrefix("Bearer "))
            if (method == "GET") {
                authorization = authorizationHeader()
                response = owner.send(address, method, path, query, body, authorization)
                if (response.status == 401) session.invalidate(requireNotNull(authorization).removePrefix("Bearer "))
            }
        }
        if (response.status !in 200..299) throw ApiException(response.status, response.body)
        return response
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
        val response = owner.send(address, "POST", "login", emptyMap(),
            owner.json.encodeToString(LoginRequest(credentials.username, credentials.password)), null)
        if (response.status !in 200..299) {
            throw AuthenticationException("Mediagenix login returned HTTP ${response.status}")
        }
        val result = try {
            owner.json.decodeFromString<LoginResponse>(response.body)
        } catch (_: SerializationException) {
            throw AuthenticationException("Mediagenix login returned an invalid response")
        }
        if (result.statusCode != "0") throw AuthenticationException("Mediagenix login was rejected")
        return validateToken(result.token)
    }

    private fun validateToken(token: String?): String {
        if (token.isNullOrBlank() || token.any { it.isWhitespace() || it.isISOControl() }) {
            throw AuthenticationException("Authentication returned an invalid bearer token")
        }
        return token
    }

    @Serializable
    private class LoginRequest(val username: String, val password: String)

    @Serializable
    @OptIn(ExperimentalSerializationApi::class)
    private class LoginResponse(@JsonNames("statuscode") val statusCode: String, val token: String? = null)
}
