package tv.mediagenix.kurosawa.navigation

import tv.mediagenix.kurosawa.ApiException
import tv.mediagenix.kurosawa.KurosawaClient
import tv.mediagenix.kurosawa.createClient
import tv.mediagenix.kurosawa.dynamic.ResourceNode
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.*
import io.ktor.http.content.TextContent
import java.lang.invoke.MethodHandles
import java.lang.invoke.MethodType
import java.util.concurrent.ConcurrentHashMap
import kotlin.test.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*

class ApiNavigationTest {
    private class SyntheticApi(resource: ResourceNode) : ApiNamespace(resource) {
        val entries by endpoint()
        val special by endpoint("Exact-WireName")
    }

    @Test
    fun `navigation is lazy and paths and namespaces stay independent`() = runTest {
        val paths = mutableListOf<String>()
        val engine = MockEngine { request ->
            paths += request.url.encodedPath
            respond("[]", headers = jsonHeaders)
        }
        client(engine).use { api ->
            val first = SyntheticApi(api["sports"])
            val second = SyntheticApi(api["fixture"])
            val entries = first.entries
            val child = entries["child"]
            val special = first.special
            val unknown = api.sports["future-resource"]
            assertTrue(paths.isEmpty())
            assertFailsWith<IllegalArgumentException> { api["missing"] }
            entries.list()
            child.list()
            special.list()
            second.entries.list()
            first.entries.list()
            unknown.list()
        }
        assertEquals(listOf("/deployment/sport/v1/entries", "/deployment/sport/v1/entries/child",
            "/deployment/sport/v1/Exact-WireName", "/fixture/v2/entries",
            "/deployment/sport/v1/entries", "/deployment/sport/v1/future-resource"), paths)
    }

    @Test
    fun `three navigation styles produce identical requests and decoded responses`() = runTest {
        data class Exchange(val method: String, val url: String, val headers: Map<String, List<String>>, val body: String?)
        val requests = mutableListOf<Exchange>()
        val engine = MockEngine { request ->
            requests += Exchange(request.method.value, request.url.toString(), request.headers.entries().associate { it.toPair() },
                (request.body as? TextContent)?.text)
            respond("""{"title":"League","active":true}""", headers = jsonHeaders)
        }
        client(engine).use { api ->
            val id = "PL/á %?"
            for (resource in listOf(api["sports"]["leagues"], api.sports["leagues"], api.sports.leagues)) {
                val document = resource.get(id)
                val title: String? by document
                val active: Boolean? by document
                assertEquals("League", title)
                assertEquals(true, active)
                assertEquals(League("League", true), document.decode<League>())
            }
        }
        assertEquals(3, requests.size)
        assertEquals(1, requests.distinct().size)
        assertEquals("GET", requests.first().method)
        assertEquals("https://base.test/deployment/sport/v1/leagues/PL%2F%C3%A1%20%25%3F", requests.first().url)
        assertNull(requests.first().body)
    }

    @Test
    fun `fluent operations reuse query payload response and error semantics`() = runTest {
        val methods = mutableListOf<String>()
        val engine = MockEngine { request ->
            methods += request.method.value
            if (request.method == HttpMethod.Get) {
                assertEquals("eq(active,true)", request.url.parameters["filter"])
                assertEquals("100", request.url.parameters["limit"])
                assertEquals("0", request.url.parameters["offset"])
                respond("[]", headers = jsonHeaders)
            } else if (request.method == HttpMethod.Patch) {
                respond("""{"message":"Invalid"}""", HttpStatusCode.UnprocessableEntity, jsonHeaders)
            } else {
                if (request.method != HttpMethod.Delete) {
                    assertEquals(Json.parseToJsonElement("""{"active":false}"""),
                        Json.parseToJsonElement((request.body as TextContent).text))
                }
                assertEquals(if (request.method == HttpMethod.Post) "/deployment/sport/v1/leagues" else
                    "/deployment/sport/v1/leagues/PL", request.url.encodedPath)
                respond("""{"message":"OK"}""", if (request.method == HttpMethod.Post) HttpStatusCode.Created else HttpStatusCode.OK, jsonHeaders)
            }
        }
        client(engine).use { api ->
            assertTrue(api.sports.leagues.list("active" to true) { limit = 100; offset = 0 }.isEmpty())
            assertEquals(201, api.sports.leagues.create { "active" to false }.response.statusCode)
            assertEquals(200, api.sports.leagues.update("PL") { "active" to false }.response.statusCode)
            val message: String? by requireNotNull(api.sports.leagues.delete("PL").document)
            assertEquals("OK", message)
            assertEquals(422, assertFailsWith<ApiException> { api.sports.leagues.request("PATCH") }.statusCode)
        }
        assertEquals(listOf("GET", "POST", "PUT", "DELETE", "PATCH"), methods)
    }

    @Test
    fun `root operations and original JVM getter remain available`() = runTest {
        val engine = MockEngine { request ->
            assertEquals("/deployment/sport/v1/", request.url.encodedPath)
            respond("{}", headers = jsonHeaders)
        }
        client(engine).use { api ->
            val root: ResourceNode = api.sports
            root.get()
            api.sports.get()
            assertEquals(200, api.sports.request().statusCode)
            val getter = MethodHandles.publicLookup().findVirtual(KurosawaClient::class.java, "getSports",
                MethodType.methodType(ResourceNode::class.java))
            (getter.invoke(api) as ResourceNode).get()
        }
    }

    @Test
    fun `concurrent fluent navigation shares cached sessions but isolates services and clients`() = runTest {
        val logins = ConcurrentHashMap<String, Int>()
        fun tenant(user: String) = createClient({
            baseUrl = "https://shared.test/prefix/"
            mediagenixAuth(user, "secret-$user")
        }) {
            MockEngine { request ->
                val service = request.url.encodedPath.substringAfter("/prefix/").substringBefore('/')
                val key = "$user-$service"
                if (request.url.encodedPath.endsWith("/login")) {
                    val body = Json.parseToJsonElement((request.body as TextContent).text).jsonObject
                    assertEquals(user, body.getValue("username").jsonPrimitive.content)
                    assertEquals("secret-$user", body.getValue("password").jsonPrimitive.content)
                    logins.merge(key, 1, Int::plus)
                    // Trailer's documented lowercase spelling and Sports' existing spelling.
                    val status = if (service == "trailer") "statuscode" else "statusCode"
                    respond("""{"$status":"0","token":"$key"}""", headers = jsonHeaders)
                } else {
                    assertEquals("Bearer $key", request.headers[HttpHeaders.Authorization])
                    assertTrue(request.url.encodedPath.endsWith(if (service == "sport") "/leagues" else "/trailers"))
                    respond("[]", headers = jsonHeaders)
                }
            }
        }
        tenant("mgx").use { mgx -> tenant("abc").use { abc ->
            val resources: List<() -> ResourceNode> = listOf(
                { mgx.sports.leagues },
                { mgx.trailer.trailers },
                { abc.sports.leagues },
                { abc.trailer.trailers },
            )
            for (navigate in resources) {
                val _ = navigate()
            }
            assertTrue(logins.isEmpty())
            (1..10).flatMap {
                resources.map { navigate -> async(Dispatchers.Default) { navigate().list() } }
            }.awaitAll()
        } }
        assertEquals(mapOf("mgx-sport" to 1, "mgx-trailer" to 1, "abc-sport" to 1, "abc-trailer" to 1), logins)
    }

    @Test
    fun `fluent GET refreshes once and writes never replay`() = runTest {
        var logins = 0
        var reads = 0
        var writes = 0
        val engine = MockEngine { request ->
            when {
                request.url.encodedPath.endsWith("/login") -> respond(
                    """{"statuscode":"0","token":"token-${++logins}"}""", headers = jsonHeaders)
                request.method == HttpMethod.Get -> {
                    reads++
                    if (reads == 1) respond("", HttpStatusCode.Unauthorized) else respond("[]", headers = jsonHeaders)
                }
                else -> { writes++; respond("", HttpStatusCode.Unauthorized) }
            }
        }
        createClient({ baseUrl = "https://base.test/"; mediagenixAuth("user", "secret") }) { engine }.use { api ->
            api.trailer.trailers.list()
            assertEquals(2, reads)
            assertEquals(2, logins)
            assertFailsWith<ApiException> { api.trailer.trailers.create { "title" to "Trailer" } }
            assertFailsWith<ApiException> { api.trailer.trailers.update("id") { "title" to "Trailer" } }
            assertFailsWith<ApiException> { api.trailer.trailers.delete("id") }
            assertEquals(3, writes)
            assertEquals(4, logins)
        }
    }

    private fun client(engine: MockEngine): KurosawaClient = createClient({
        baseUrl = "https://base.test/deployment/"
        noAuth()
        service("fixture", "https://fixture.test/fixture/v2/")
    }) { engine }

    data class League(val title: String, val active: Boolean)

    companion object {
        private val jsonHeaders = headersOf(HttpHeaders.ContentType, "application/json")
    }
}
