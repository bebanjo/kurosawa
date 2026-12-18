package tv.mediagenix.kurosawa

import tv.mediagenix.kurosawa.auth.AuthenticationException
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class MediagenixAuthenticationTest {
    @Test
    fun `login follows documented contract and token is cached across concurrent requests`() = runTest {
        var logins = 0
        val engine = MockEngine { request ->
            if (request.url.encodedPath == "/service/login") {
                logins++
                assertEquals(HttpMethod.Post, request.method)
                assertEquals("application/json", request.headers[HttpHeaders.Accept])
                assertNull(request.headers[HttpHeaders.Authorization])
                val body = request.body as TextContent
                assertEquals("application/json", body.contentType.toString())
                val credentials = Json.parseToJsonElement(body.text).jsonObject
                assertEquals("api-user", credentials.getValue("username").jsonPrimitive.content)
                assertEquals("p\"ass", credentials.getValue("password").jsonPrimitive.content)
                respond(loginResponse("jwt"), headers = jsonHeaders)
            } else {
                assertEquals("/service/leagues", request.url.encodedPath)
                assertEquals("Bearer jwt", request.headers[HttpHeaders.Authorization])
                respond("[]", headers = jsonHeaders)
            }
        }
        authenticated(engine).use { api ->
            (1..10).map { async { api.get<List<String>>("leagues") } }.awaitAll()
        }
        assertEquals(1, logins)
    }

    @Test
    fun `GET refreshes rejected token once`() = runTest {
        var logins = 0
        var reads = 0
        val engine = MockEngine { request ->
            if (request.url.encodedPath.endsWith("/login")) {
                respond(loginResponse("token-${++logins}"), headers = jsonHeaders)
            } else {
                reads++
                if (reads == 1) respond("", HttpStatusCode.Unauthorized) else {
                    assertEquals("Bearer token-2", request.headers[HttpHeaders.Authorization])
                    respond("[]", headers = jsonHeaders)
                }
            }
        }
        authenticated(engine).use { it.get<List<String>>("leagues") }
        assertEquals(2, logins)
        assertEquals(2, reads)
    }

    @Test
    fun `persistent unauthorized response is bounded to one GET retry`() = runTest {
        var logins = 0
        var reads = 0
        val engine = MockEngine { request ->
            if (request.url.encodedPath.endsWith("/login")) {
                respond(loginResponse("token-${++logins}"), headers = jsonHeaders)
            } else {
                reads++
                respond("", HttpStatusCode.Unauthorized)
            }
        }
        authenticated(engine).use { api ->
            assertEquals(401, assertFailsWith<ApiException> { api.get<Unit>("leagues") }.statusCode)
        }
        assertEquals(2, logins)
        assertEquals(2, reads)
    }

    @Test
    fun `POST is never replayed on unauthorized and next operation obtains a new token`() = runTest {
        var logins = 0
        var writes = 0
        val engine = MockEngine { request ->
            when {
                request.url.encodedPath.endsWith("/login") ->
                    respond(loginResponse("token-${++logins}"), headers = jsonHeaders)
                request.method == HttpMethod.Post -> {
                    writes++
                    respond("", HttpStatusCode.Unauthorized)
                }
                else -> {
                    assertEquals("Bearer token-2", request.headers[HttpHeaders.Authorization])
                    respond("[]", headers = jsonHeaders)
                }
            }
        }
        authenticated(engine).use { api ->
            assertFailsWith<ApiException> { api.post<Unit, String>("leagues", "new league") }
            assertEquals(1, logins)
            api.get<List<String>>("leagues")
        }
        assertEquals(1, writes)
        assertEquals(2, logins)
    }

    @Test
    fun `forbidden response does not trigger a new login`() = runTest {
        var logins = 0
        val engine = MockEngine { request ->
            if (request.url.encodedPath.endsWith("/login")) {
                logins++
                respond(loginResponse("jwt"), headers = jsonHeaders)
            } else respond("", HttpStatusCode.Forbidden)
        }
        authenticated(engine).use { api ->
            repeat(2) { assertFailsWith<ApiException> { api.get<Unit>("leagues") } }
        }
        assertEquals(1, logins)
    }

    @Test
    fun `failed or malformed login never sends a resource request or exposes the body`() = runTest {
        val cases = listOf(
            HttpStatusCode.Unauthorized to "private-password",
            HttpStatusCode.OK to """{"statusCode":"1","message":"private-password"}""",
            HttpStatusCode.OK to """{"statusCode":"0"}""",
            HttpStatusCode.OK to """{"statusCode":"0","token":""}""",
            HttpStatusCode.OK to """{"statusCode":"0","token":"bad token"}""",
            HttpStatusCode.OK to "not-json private-password",
        )
        for ((status, body) in cases) {
            var requests = 0
            val engine = MockEngine { request ->
                requests++
                assertEquals("/service/login", request.url.encodedPath)
                respond(body, status, jsonHeaders)
            }
            authenticated(engine).use { api ->
                val error = assertFailsWith<AuthenticationException> { api.get<Unit>("leagues") }
                assertFalse(error.toString().contains("private-password"))
            }
            assertEquals(1, requests)
        }
    }

    @Test
    fun `no auth sends neither login nor Authorization even on unauthorized response`() = runTest {
        var requests = 0
        val engine = MockEngine { request ->
            requests++
            assertEquals("/leagues", request.url.encodedPath)
            assertNull(request.headers[HttpHeaders.Authorization])
            respond("", HttpStatusCode.Unauthorized)
        }
        createClient({
            baseUrl = "http://localhost:8888"
            transportSecurityPolicy = TransportSecurityPolicy.ALLOW_HTTP
            noAuth()
        }) { engine }.use { api ->
            assertFailsWith<ApiException> { api.get<Unit>("leagues") }
        }
        assertEquals(1, requests)
    }

    @Test
    fun `clients for different tenants on same host keep credentials and tokens independent`() = runTest {
        fun tenant(user: String) = createClient({
            baseUrl = "https://shared.test"
            mediagenixAuth(user, "password")
        }) {
            MockEngine { request ->
                if (request.url.encodedPath == "/login") {
                    val body = Json.parseToJsonElement((request.body as TextContent).text).jsonObject
                    assertEquals(user, body.getValue("username").jsonPrimitive.content)
                    respond(loginResponse("jwt-$user"), headers = jsonHeaders)
                } else {
                    assertEquals("Bearer jwt-$user", request.headers[HttpHeaders.Authorization])
                    respond("[]", headers = jsonHeaders)
                }
            }
        }
        tenant("mgx").use { mgx ->
            tenant("abc").use { abc ->
                repeat(2) {
                    mgx.get<List<String>>("leagues")
                    abc.get<List<String>>("leagues")
                }
            }
        }
    }

    @Test
    fun `HTTP needs explicit allowance and authentication disabled`() {
        for (authenticated in listOf(true, false)) {
            for (policy in TransportSecurityPolicy.entries) {
                if (!authenticated && policy == TransportSecurityPolicy.ALLOW_HTTP) continue
                assertFailsWith<IllegalArgumentException> {
                    createClient({
                        baseUrl = "http://localhost:8888"
                        transportSecurityPolicy = policy
                        if (authenticated) mediagenixAuth("user", "secret") else noAuth()
                    }) { error("No engine should be created") }
                }
            }
        }
    }

    private fun authenticated(engine: MockEngine): KurosawaClient = createClient({
        baseUrl = "https://example.test/service"
        mediagenixAuth("api-user", "p\"ass")
    }) { engine }

    private fun loginResponse(token: String): String =
        """{"statusCode":"0","message":"Authentication successful","token":"$token","service":"Test API"}"""

    companion object {
        private val jsonHeaders = headersOf(HttpHeaders.ContentType, "application/json")
    }
}
