package tv.mediagenix.kurosawa

import tv.mediagenix.kurosawa.auth.Credentials
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import java.util.Base64
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.Serializable

class KurosawaClientTest {
    @Test
    fun `GET preserves base path, encodes query and decodes JSON`() = runTest {
        val engine = MockEngine { request ->
            assertEquals(HttpMethod.Get, request.method)
            assertEquals("/api/sport/v1/leagues", request.url.encodedPath)
            assertEquals("Primera & Segunda", request.url.parameters["name"])
            assertEquals("application/json", request.headers[HttpHeaders.Accept])
            val encoded = Base64.getEncoder().encodeToString("user:secret".toByteArray())
            assertEquals("Basic $encoded", request.headers[HttpHeaders.Authorization])
            respond("""[{"id":1,"name":"Liga","unknown":true}]""", headers = jsonHeaders)
        }

        client(engine).use { api ->
            val leagues = api.get<List<League>>("sport/v1/leagues", mapOf("name" to "Primera & Segunda"))
            assertEquals(listOf(League(1, "Liga")), leagues)
        }
    }

    @Test
    fun `POST serializes body and decodes created resource`() = runTest {
        val engine = MockEngine { request ->
            assertEquals(HttpMethod.Post, request.method)
            val body = request.body as TextContent
            assertEquals("application/json", body.contentType.toString())
            assertEquals("""{"name":"Liga"}""", body.text)
            respond("""{"id":1,"name":"Liga"}""", HttpStatusCode.Created, jsonHeaders)
        }

        client(engine).use { api ->
            assertEquals(League(1, "Liga"), api.post<League, NewLeague>("leagues", NewLeague("Liga")))
        }
    }

    @Test
    fun `POST accepts an empty response when Unit is requested`() = runTest {
        val engine = MockEngine { respond("", HttpStatusCode.NoContent) }
        client(engine).use { api ->
            assertEquals(Unit, api.post<Unit, NewLeague>("leagues", NewLeague("Liga")))
        }
    }

    @Test
    fun `bearer provider receives credentials and supplies current token for each request`() = runTest {
        var calls = 0
        val tokens = mutableListOf<String?>()
        val engine = MockEngine { request ->
            tokens += request.headers[HttpHeaders.Authorization]
            respond("[]", headers = jsonHeaders)
        }
        createClient({
            baseUrl = "https://example.test/"
            bearerAuth("user", "secret") { credentials ->
                assertEquals("user", credentials.username)
                assertEquals("secret", credentials.password)
                "token-${++calls}"
            }
        }) { engine }.use { api ->
            repeat(2) { api.get<List<League>>("leagues") }
        }
        assertEquals(listOf<String?>("Bearer token-1", "Bearer token-2"), tokens)
    }

    @Test
    fun `non-success responses expose status and body without logging the body`() = runTest {
        for (status in listOf(HttpStatusCode.Unauthorized, HttpStatusCode.InternalServerError)) {
            val engine = MockEngine { respond("private error details", status) }
            client(engine).use { api ->
                val error = assertFailsWith<ApiException> { api.get<List<League>>("leagues") }
                assertEquals(status.value, error.statusCode)
                assertEquals("private error details", error.responseBody)
                assertFalse(error.toString().contains("private error details"))
            }
        }
    }

    @Test
    fun `redirects are not followed with credentials`() = runTest {
        var calls = 0
        val engine = MockEngine {
            calls++
            respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "https://other.test/"))
        }
        client(engine).use { api ->
            assertEquals(302, assertFailsWith<ApiException> { api.get<Unit>("leagues") }.statusCode)
        }
        assertEquals(1, calls)
    }

    @Test
    fun `absolute and traversal paths fail before sending credentials`() = runTest {
        val engine = MockEngine { error("No request should be sent") }
        client(engine).use { api ->
            for (path in listOf("https://other.test/", "//other.test/", "/leagues", "../login", "%2e%2e/login")) {
                assertFailsWith<IllegalArgumentException>(path) { api.get<Unit>(path) }
            }
        }
    }

    @Test
    fun `invalid configuration fails before creating the HTTP engine`() {
        val invalidConfigs: List<KurosawaConfig.() -> Unit> = listOf(
            { basicAuth("user", "secret") },
            { baseUrl = "ftp://example.test"; basicAuth("user", "secret") },
            { baseUrl = "https://user:secret@example.test"; basicAuth("user", "secret") },
            { baseUrl = "https://example.test?token=secret"; basicAuth("user", "secret") },
            { baseUrl = "https://example.test" },
            { baseUrl = "https://example.test"; basicAuth("", "secret") },
        )
        for (config in invalidConfigs) {
            assertFailsWith<IllegalArgumentException> {
                createClient(config) { error("No engine should be created") }
            }
        }
    }

    @Test
    fun `cancellation from token provider propagates`() = runTest {
        val engine = MockEngine { error("No request should be sent") }
        createClient({
            baseUrl = "https://example.test"
            bearerAuth("user", "secret") { throw CancellationException("cancelled") }
        }) { engine }.use { api ->
            assertFailsWith<CancellationException> { api.get<Unit>("leagues") }
        }
    }

    @Test
    fun `credential string representation is redacted`() {
        val text = Credentials("private-user", "private-password").toString()
        assertFalse(text.contains("private-user"))
        assertFalse(text.contains("private-password"))
        assertTrue(text.contains("REDACTED"))
    }

    private fun client(engine: MockEngine): KurosawaClient = createClient({
        baseUrl = "https://example.test/api"
        basicAuth("user", "secret")
    }) { engine }

    @Serializable
    data class League(val id: Int, val name: String)

    @Serializable
    data class NewLeague(val name: String)

    companion object {
        private val jsonHeaders = headersOf(HttpHeaders.ContentType, "application/json")
    }
}
