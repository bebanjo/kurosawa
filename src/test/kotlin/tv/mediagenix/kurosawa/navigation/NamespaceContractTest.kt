package tv.mediagenix.kurosawa.navigation

import tv.mediagenix.kurosawa.createClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.*
import kotlin.test.*
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*

/** Contract routing with synthetic JSON; does not assert live server behavior. */
class NamespaceContractTest {
    @Test
    fun `every Sports declaration preserves its exact contract path`() = runTest {
        val paths = mutableSetOf<String>()
        val engine = MockEngine { request ->
            paths += request.url.encodedPath.removePrefix("/sport/v1")
            respond("{}", headers = headersOf(HttpHeaders.ContentType, "application/json"))
        }
        createClient({ baseUrl = "https://base.test/"; noAuth() }) { engine }.use { api ->
            with(api.sports) {
                listOf(leagues, seasons, sportEvents, teams, players, contents, healthcheck, sportKinds,
                    locations, countries, eventStatus, eventDays, ruleSets, leagueStatus, seasonStatus,
                    durationStructures, subTypes).forEach { it.request() }
            }
        }
        val contract = Json.parseToJsonElement(requireNotNull(javaClass.getResource("/sports/operation-coverage.json")).readText()).jsonArray
        assertEquals(contract.map { it.jsonObject.getValue("path").jsonPrimitive.content.substringBefore("/{") }.toSet(), paths)
    }

    @Test
    fun `all 26 documented Trailer JSON operations route through fluent and dynamic navigation`() = runTest {
        val operations = Json.parseToJsonElement(requireNotNull(javaClass.getResource("/trailer/operation-coverage.json")).readText()).jsonArray
        assertEquals(26, operations.size)
        for (operation in operations) {
            val method = operation.jsonObject.getValue("method").jsonPrimitive.content
            val template = operation.jsonObject.getValue("path").jsonPrimitive.content
            val path = template.replace(Regex("\\{[^}]+}"), "test-id")
            var requests = 0
            val engine = MockEngine { request ->
                requests++
                assertEquals("trailer.test", request.url.host)
                assertEquals("/override/trailer/v1$path", request.url.encodedPath)
                assertEquals(method, request.method.value)
                if (method == "GET" && template == "/trailers") {
                    assertEquals("eq(title,Preview)", request.url.parameters["filter"])
                    assertEquals("20", request.url.parameters["limit"])
                    assertEquals("0", request.url.parameters["offset"])
                    assertEquals("-title", request.url.parameters["sort"])
                }
                val body = if (method == "GET" && template == "/trailers") "[]" else "{}"
                respond(body, if (method == "POST") HttpStatusCode.Created else HttpStatusCode.OK,
                    headersOf(HttpHeaders.ContentType, "application/json"))
            }
            createClient({
                baseUrl = "https://base.test/"
                noAuth()
                service("trailer", "https://trailer.test/override/trailer/v1")
            }) { engine }.use { api ->
                val catalog = with(api.trailer) { mapOf(
                    "/trailers" to trailers, "/trailerCampaigns" to trailerCampaigns, "/crtAssignments" to crtAssignments,
                    "/trailerTypes" to trailerTypes, "/versionTypes" to versionTypes, "/departments" to departments,
                    "/categories" to categories, "/contentTargetGroups" to contentTargetGroups,
                    "/contentvalues" to contentValues, "/priorities" to priorities, "/targetGroups" to targetGroups,
                    "/templates" to templates, "/ancineClassifications" to ancineClassifications, "/healthcheck" to healthcheck,
                ) }
                val resource = catalog[template.substringBefore("/{")]
                if (resource == null) {
                    // Confirmed nested routes have no standalone root operation to declare.
                    when (template) {
                        "/types/{typeId}/statuses" -> api.trailer["types"]["test-id"]["statuses"].request()
                        "/dropdown/customAttribute/{attributeName}" -> api.trailer["dropdown"]["customAttribute"]["test-id"].request()
                        else -> error("Missing namespace declaration for $template")
                    }
                } else when (method) {
                    "GET" -> if ("{" in template) resource.get("test-id") else if (template == "/trailers") {
                        resource.list("title" to "Preview") { limit = 20; offset = 0; sort = "-title" }
                    } else resource.request()
                    "POST" -> assertEquals(201, resource.create { "title" to "Preview" }.response.statusCode)
                    "PUT" -> resource.update("test-id") { "title" to "Preview" }
                    "DELETE" -> resource.delete("test-id")
                    else -> error("Unexpected method $method")
                }
            }
            assertEquals(1, requests, "$method $template")
        }
    }
}
