package tv.mediagenix.kurosawa

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.*
import kotlin.test.*
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*

/** Synthetic payloads verify HTTP routing, not unobserved production response containers. */
class SportsOperationCoverageTest {
    @Test
    fun `all 38 documented Sport operations route through the same engine`() = runTest {
        val source = requireNotNull(javaClass.getResource("/sports/operation-coverage.json")).readText()
        val operations = Json.parseToJsonElement(source).jsonArray
        assertEquals(38, operations.size)
        val visited = mutableSetOf<Pair<String, String>>()
        for (operation in operations) {
            val method = operation.jsonObject.getValue("method").jsonPrimitive.content
            val template = operation.jsonObject.getValue("path").jsonPrimitive.content
            val individual = '{' in template
            val path = template.replace(Regex("\\{[^}]+}"), "test-id")
            var requests = 0
            val engine = MockEngine { request ->
                requests++
                assertEquals(method, request.method.value, template)
                assertEquals("/sport/v1$path", request.url.encodedPath, template)
                val response = if (method == "GET" && !individual && template != "/healthcheck") "[]" else "{}"
                respond(response, if (method == "POST") HttpStatusCode.Created else HttpStatusCode.OK,
                    headersOf(HttpHeaders.ContentType, "application/json"))
            }
            createClient({ baseUrl = "https://example.test/"; noAuth() }) { engine }.use { api ->
                val resource = api.sports[template.trim('/').substringBefore('/')]
                when (method) {
                    "GET" -> if (individual) resource.get("test-id") else if (template == "/healthcheck") {
                        resource.get()
                    } else if (template == "/contents") {
                        resource.list("leagueId" to "test-id")
                    } else resource.list()
                    "POST" -> assertEquals(201, resource.create { "future-field" to true }.response.statusCode)
                    "PUT" -> resource.update("test-id") { "future-field" to false }
                    "DELETE" -> resource.delete("test-id")
                }
            }
            assertEquals(1, requests, "$method $template")
            assertTrue(visited.add(method to template))
        }
        assertEquals(38, visited.size)
    }
}
