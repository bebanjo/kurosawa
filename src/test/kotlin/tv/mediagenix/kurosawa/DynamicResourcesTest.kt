package tv.mediagenix.kurosawa

import tv.mediagenix.kurosawa.dynamic.*
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.*
import io.ktor.http.content.TextContent
import kotlin.test.*
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*

class DynamicResourcesTest {
    @Test
    fun `legacy GET still infers its return type alongside dynamic brackets`() = runTest {
        val engine = MockEngine { respond("[\"legacy\"]", headers = jsonHeaders) }
        client(engine).use { api ->
            val legacy: List<String> = api.get("leagues")
            assertEquals(listOf("legacy"), legacy)
            assertNotNull(api["sports"])
        }
    }

    @Test
    fun `list decodes confirmed league and location arrays with null fields`() = runTest {
        val engine = MockEngine { request ->
            val body = when (request.url.encodedPath) {
                "/sport/v1/leagues" -> """[{"leagueId":"00042","title":"League","subType":null},{"leagueId":"external-code","title":"Other","subType":null}]"""
                "/sport/v1/locations" -> """[{"id":"territory","name":"Territory","timezone":null}]"""
                "/sport/v1/empty" -> "[]"
                else -> error("Unexpected route")
            }
            respond(body, headers = jsonHeaders)
        }
        client(engine).use { api ->
            val leagues = api.sports["leagues"].list()
            assertEquals(2, leagues.size)
            val leagueId: String? by leagues.first()
            val subType: String? by leagues.first()
            assertEquals("00042", leagueId)
            assertNull(subType)
            val timezone: String? by api.sports["locations"].list().single()
            assertNull(timezone)
            assertTrue(api.sports["empty"].list().isEmpty())
        }
    }

    @Test
    fun `dynamic paths and IDs are encoded once and navigation sends no requests`() = runTest {
        var calls = 0
        val engine = MockEngine { request ->
            calls++
            assertEquals("example.test", request.url.host)
            assertEquals("/sport/v1/leagues/PL%2F%C3%A1%20%25%3F/teams", request.url.encodedPath)
            respond("[]", headers = jsonHeaders)
        }
        client(engine).use { api ->
            val teams = api.sports["leagues"]["PL/á %?"]["teams"]
            assertEquals(0, calls)
            teams.list()
            for (segment in listOf(".", "..", "", "bad\\path")) {
                assertFailsWith<IllegalArgumentException> { api.sports[segment] }
            }
        }
        assertEquals(1, calls)
    }

    @Test
    fun `filters use API grammar and paging is separate without a field allowlist`() = runTest {
        val engine = MockEngine { request ->
            assertEquals("eq(sportKind,Football);eq(active,true);eq(priority,10);null(subType)", request.url.parameters["filter"])
            assertEquals("100", request.url.parameters["limit"])
            assertEquals("0", request.url.parameters["offset"])
            assertEquals("-title", request.url.parameters["sort"])
            assertEquals("new", request.url.parameters["future-option"])
            assertNull(request.url.parameters["active"])
            respond("[]", headers = jsonHeaders)
        }
        client(engine).use { api ->
            api.sports["leagues"].list("sportKind" to "Football", "active" to true, "priority" to 10, "subType" to null) {
                limit = 100; offset = 0; sort = "-title"; parameter("future-option", "new")
            }
        }
    }

    @Test
    fun `invalid query combinations fail before HTTP and raw grammar remains explicit`() = runTest {
        var calls = 0
        val engine = MockEngine { request ->
            calls++
            assertEquals("in(title,(a,b))", request.url.parameters["filter"])
            respond("[]", headers = jsonHeaders)
        }
        client(engine).use { api ->
            val node = api.sports["leagues"]
            assertFailsWith<IllegalArgumentException> { node.list { limit = 0 } }
            assertFailsWith<IllegalArgumentException> { node.list { offset = -1 } }
            assertFailsWith<IllegalArgumentException> { node.list("title" to "a;b") }
            assertFailsWith<IllegalArgumentException> { node.list("title" to "a") { rawFilter = "eq(title,b)" } }
            node.list { rawFilter = "in(title,(a,b))" }
        }
        assertEquals(1, calls)
    }

    @Test
    fun `writes preserve nesting nulls and scalar types even with a NON_NULL mapper`() = runTest {
        val bodies = mutableListOf<JsonObject>()
        val engine = MockEngine { request ->
            assertEquals(HttpMethod.Post, request.method)
            bodies += Json.parseToJsonElement((request.body as TextContent).text).jsonObject
            respond("""{"timestamp":"2026-01-01T00:00:00Z","concept":"league","message":"OK"}""",
                HttpStatusCode.Created, headersOf(HttpHeaders.ContentType to listOf("application/json"), "X-Result" to listOf("created")))
        }
        val mapper = com.fasterxml.jackson.databind.ObjectMapper()
            .setSerializationInclusion(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
        createClient({
            baseUrl = "https://example.test/"
            noAuth()
            valueConverter = tv.mediagenix.kurosawa.json.Jackson2ValueConverter(mapper)
        }) { engine }.use { api ->
            val prebuilt = mapOf("missing" to null, "valid" to true)
            val result = api.sports["leagues"].create {
                "leagueId" to "PL"
                "priority" to 10
                "active" to true
                "remarks" to null
                "attributes" to obj {
                    "source" to "external"
                    "child" to obj { "visible" to false }
                }
                "prebuilt" to prebuilt
                "items" to listOf(obj { "name" to "one" }, obj { "name" to "two" })
            }
            assertEquals(201, result.response.statusCode)
            assertEquals(listOf("created"), result.response.headers.entries.first { it.key.equals("X-Result", true) }.value)
            val message: String? by requireNotNull(result.document)
            assertEquals("OK", message)
            assertFailsWith<IllegalArgumentException> { api.sports["leagues"].create { "x" to 1; "x" to 2 } }
        }
        val body = bodies.single()
        assertEquals(JsonNull, body["remarks"])
        assertFalse(body.containsKey("source"))
        assertFalse(body.containsKey("omitted"))
        assertEquals(JsonPrimitive(10), body["priority"])
        assertEquals(JsonPrimitive(true), body["active"])
        assertEquals(JsonNull, body.getValue("prebuilt").jsonObject["missing"])
        assertEquals(false, body.getValue("attributes").jsonObject.getValue("child").jsonObject.getValue("visible").jsonPrimitive.boolean)
        assertEquals(2, body.getValue("items").jsonArray.size)
    }

    @Test
    fun `parallel calls keep payloads and navigation independent`() = runTest {
        val engine = MockEngine { request ->
            val id = request.url.encodedPath.substringAfterLast('/')
            val body = Json.parseToJsonElement((request.body as TextContent).text).jsonObject
            assertEquals(id, body.getValue("id").jsonPrimitive.content)
            respond("", HttpStatusCode.NoContent)
        }
        client(engine).use { api ->
            val resource = api.sports["leagues"]
            (1..15).map { id -> async {
                resource.update(id.toString()) { "id" to id.toString() }
            } }.awaitAll()
        }
    }

    @Test
    fun `object envelopes require explicit raw response access and invalid JSON is reported`() = runTest {
        val engine = MockEngine { request ->
            when (request.url.encodedPath.substringAfterLast('/')) {
                "envelope" -> respond("""{"items":[]}""", headers = jsonHeaders)
                "invalid" -> respond("private-invalid-body", headers = jsonHeaders)
                else -> respond("", HttpStatusCode.NoContent)
            }
        }
        client(engine).use { api ->
            assertFailsWith<UnexpectedResponseException> { api.sports["envelope"].list() }
            assertTrue(api.sports["envelope"].request().body is JsonObject)
            assertNull(api.sports["empty"].delete("id").document)
            val failure = assertFailsWith<UnexpectedResponseException> { api.sports["invalid"].get() }
            assertFalse(failure.toString().contains("private-invalid-body"))
            assertFailsWith<UnexpectedResponseException> { api.sports["invalid"].request() }
        }
    }

    @Test
    fun `service overrides and new root aliases use independent login sessions`() = runTest {
        val logins = mutableMapOf<String, Int>()
        val engine = MockEngine { request ->
            val root = request.url.encodedPath.substringBeforeLast('/')
            if (request.url.encodedPath.endsWith("/login")) {
                logins[root] = (logins[root] ?: 0) + 1
                assertNull(request.headers[HttpHeaders.Authorization])
                respond("""{"statusCode":"0","token":"token-${root.replace('/', '-')}"}""", headers = jsonHeaders)
            } else {
                assertEquals("Bearer token-${root.replace('/', '-')}", request.headers[HttpHeaders.Authorization])
                respond("{}", headers = jsonHeaders)
            }
        }
        createClient({
            baseUrl = "https://base.test/legacy"
            mediagenixAuth("user", "secret")
            service("sports", "https://sports.test/custom/sport/v1")
            service("future", "https://future.test/new/v2")
        }) { engine }.use { api ->
            repeat(2) {
                api.sports["healthcheck"].get()
                api["future"]["new-resource"].get()
                api.get<Unit>("old")
            }
            assertFailsWith<IllegalArgumentException> { api["unknown"] }
        }
        assertEquals(mapOf("/custom/sport/v1" to 1, "/new/v2" to 1, "/legacy" to 1), logins)
    }

    @Test
    fun `none of the dynamic write verbs are replayed after a 401`() = runTest {
        for (method in listOf("POST", "PUT", "DELETE")) {
            var logins = 0
            var writes = 0
            val engine = MockEngine { request ->
                if (request.url.encodedPath.endsWith("/login")) {
                    logins++
                    respond("""{"statusCode":"0","token":"token"}""", headers = jsonHeaders)
                } else {
                    writes++
                    assertEquals(method, request.method.value)
                    respond("", HttpStatusCode.Unauthorized)
                }
            }
            createClient({ baseUrl = "https://example.test/"; mediagenixAuth("user", "secret") }) { engine }.use { api ->
                assertFailsWith<ApiException> {
                    when (method) {
                        "POST" -> api.sports["leagues"].create { "title" to "League" }
                        "PUT" -> api.sports["leagues"].update("PL") { "title" to "League" }
                        else -> api.sports["leagues"].delete("PL")
                    }
                }
            }
            assertEquals(1, logins)
            assertEquals(1, writes)
        }
    }

    @Test
    fun `parent closes the shared engine once and cached nodes cannot send after close`() = runTest {
        var closed = 0
        val engine = MockEngine { error("No request should be sent") }
        val wrapper = object : io.ktor.client.engine.HttpClientEngine by engine {
            override fun close() { closed++; engine.close() }
        }
        val api = createClient({ baseUrl = "https://example.test/"; noAuth() }) { wrapper }
        val resource = api.sports["leagues"]
        api.close()
        api.close()
        assertEquals(1, closed)
        assertFailsWith<IllegalStateException> { resource.get("PL") }
    }

    private fun client(engine: MockEngine): KurosawaClient = createClient({
        baseUrl = "https://example.test/"; noAuth()
    }) { engine }

    companion object {
        private val jsonHeaders = headersOf(HttpHeaders.ContentType, "application/json")
    }
}
