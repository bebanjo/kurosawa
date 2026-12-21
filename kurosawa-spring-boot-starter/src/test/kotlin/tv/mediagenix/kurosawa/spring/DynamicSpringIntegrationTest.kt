package tv.mediagenix.kurosawa.spring

import tv.mediagenix.kurosawa.dynamic.ResourceDocument
import tv.mediagenix.kurosawa.json.ValueConverter
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.time.Instant
import kotlin.test.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.test.context.FilteredClassLoader
import org.springframework.boot.test.context.runner.ApplicationContextRunner

/** Also compiles the public delegated-property API from a separate Gradle module. */
class DynamicSpringIntegrationTest {
    private val runner = ApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(KurosawaAutoConfiguration::class.java))
    private val target = arrayOf(
        "kurosawa.tenants.mgx.target-systems.base.address=https://example.test/",
        "kurosawa.tenants.mgx.target-systems.base.requires-auth=false",
    )

    @Test
    fun `Jackson 2 application mapper and its date module are selected with Jackson 3 absent`() {
        val mapper = com.fasterxml.jackson.databind.json.JsonMapper.builder()
            .addModule(com.fasterxml.jackson.datatype.jsr310.JavaTimeModule()).build()
        runner.withClassLoader(FilteredClassLoader("tools.jackson"))
            .withBean("applicationMapper", com.fasterxml.jackson.databind.ObjectMapper::class.java, { mapper })
            .withPropertyValues(*target).run { context ->
                assertNull(context.startupFailure)
                assertNotNull(context.getBean(KurosawaClients::class.java)["mgx", "base"])
            }
        // A separate public consumer also retains generic type information through inline delegates.
        val document = ResourceDocument.parse("""{"tags":["a"],"date":"2026-01-01T00:00:00Z"}""",
            tv.mediagenix.kurosawa.json.Jackson2ValueConverter(mapper))
        val tags: List<String>? by document
        val date: Instant? by document
        assertEquals(listOf("a"), tags)
        assertEquals(Instant.parse("2026-01-01T00:00:00Z"), date)
    }

    @Test
    fun `Jackson 3 application mapper works without Jackson 2`() {
        runner.withClassLoader(FilteredClassLoader("com.fasterxml.jackson.databind", "com.fasterxml.jackson.core"))
            .withBean("applicationMapper", tools.jackson.databind.ObjectMapper::class.java,
                { tools.jackson.databind.json.JsonMapper.builder().build() })
            .withPropertyValues(*target).run { context ->
                assertNull(context.startupFailure)
                assertNotNull(context.getBean(KurosawaClients::class.java)["mgx", "base"])
            }
    }

    @Test
    fun `ambiguous mapper selection requires an explicit bean name only when clients exist`() {
        val both = runner
            .withBean("mapper2", com.fasterxml.jackson.databind.ObjectMapper::class.java,
                { com.fasterxml.jackson.databind.ObjectMapper() })
            .withBean("mapper3", tools.jackson.databind.ObjectMapper::class.java,
                { tools.jackson.databind.json.JsonMapper.builder().build() })
        both.run { assertNull(it.startupFailure) }
        both.withPropertyValues(*target).run { assertNotNull(it.startupFailure) }
        both.withPropertyValues(*target, "kurosawa.json.mapper-bean=mapper2").run {
            assertNull(it.startupFailure)
        }
        both.withPropertyValues(*target, "kurosawa.json.mapper-bean=missing").run {
            assertNotNull(it.startupFailure)
        }
    }

    @Test
    fun `custom converter bean takes precedence and service overrides are bound per tenant`() {
        val converter = object : ValueConverter {
            override fun decode(value: JsonElement, type: kotlin.reflect.KType): Any? =
                if (type.classifier == String::class) "custom:${value.jsonPrimitive.content}" else error("Unexpected type")
            override fun encode(value: Any?): JsonElement = JsonPrimitive(value.toString())
        }
        val servers = listOf(server("mgx"), server("abc"))
        try {
            runner.withBean(ValueConverter::class.java, { converter })
                .withPropertyValues(
                    *target,
                    "kurosawa.json.mapper-bean=ignored-because-custom-converter",
                    "kurosawa.tenants.mgx.target-systems.base.transport-security-policy=ALLOW_HTTP",
                    "kurosawa.tenants.mgx.target-systems.base.services.sports.address=http://localhost:${servers[0].address.port}/custom/sport/v1",
                    "kurosawa.tenants.mgx.target-systems.base.services.future.address=http://localhost:${servers[1].address.port}/future/v1",
                    "kurosawa.tenants.abc.target-systems.base.address=https://other.test/",
                    "kurosawa.tenants.abc.target-systems.base.requires-auth=false",
                    "kurosawa.tenants.abc.target-systems.base.transport-security-policy=ALLOW_HTTP",
                    "kurosawa.tenants.abc.target-systems.base.services.sports.address=http://localhost:${servers[1].address.port}/custom/sport/v1",
                ).run { context ->
                    assertNull(context.startupFailure)
                    val clients = context.getBean(KurosawaClients::class.java)
                    runBlocking {
                        val first = clients["mgx", "base"].sports["who"].get()
                        val second = clients["abc", "base"].sports["who"].get()
                        val future = clients["mgx", "base"]["future"]["who"].get()
                        val mgx: String? by first.field("tenant")
                        val abc: String? by second.field("tenant")
                        val dynamic: String? by future.field("tenant")
                        assertEquals("custom:mgx", mgx)
                        assertEquals("custom:abc", abc)
                        assertEquals("custom:abc", dynamic)
                    }
                }
        } finally { servers.forEach { it.stop(0) } }
    }

    @Test
    fun `fluent namespaces use service overrides from the tenant registry`() {
        val paths = mutableListOf<String>()
        val server = HttpServer.create(InetSocketAddress("localhost", 0), 0).apply {
            createContext("/") { exchange ->
                paths += exchange.requestURI.path
                val body = "[]".toByteArray()
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(200, body.size.toLong())
                exchange.responseBody.use { it.write(body) }
            }
            start()
        }
        try {
            runner.withPropertyValues(*target,
                "kurosawa.tenants.mgx.target-systems.base.transport-security-policy=ALLOW_HTTP",
                "kurosawa.tenants.mgx.target-systems.base.services.sports.address=http://localhost:${server.address.port}/mgx/sport/v1",
                "kurosawa.tenants.mgx.target-systems.base.services.trailer.address=http://localhost:${server.address.port}/mgx/trailer/v1",
                "kurosawa.tenants.abc.target-systems.base.address=https://abc.test/",
                "kurosawa.tenants.abc.target-systems.base.requires-auth=false",
                "kurosawa.tenants.abc.target-systems.base.transport-security-policy=ALLOW_HTTP",
                "kurosawa.tenants.abc.target-systems.base.services.sports.address=http://localhost:${server.address.port}/abc/sport/v1",
                "kurosawa.tenants.abc.target-systems.base.services.trailer.address=http://localhost:${server.address.port}/abc/trailer/v1",
            ).run { context ->
                assertNull(context.startupFailure)
                val clients = context.getBean(KurosawaClients::class.java)
                runBlocking {
                    for (tenant in listOf("mgx", "abc")) {
                        val api = clients[tenant, "base"]
                        val previousType: tv.mediagenix.kurosawa.dynamic.ResourceNode = api.sports
                        assertNotNull(previousType)
                        assertTrue(api.sports.leagues.list().isEmpty())
                        assertTrue(api.trailer.trailers.list().isEmpty())
                    }
                }
            }
            assertEquals(listOf("/mgx/sport/v1/leagues", "/mgx/trailer/v1/trailers",
                "/abc/sport/v1/leagues", "/abc/trailer/v1/trailers"), paths)
        } finally { server.stop(0) }
    }

    @Test
    fun `configured service addresses obey the target transport policy`() {
        runner.withPropertyValues(*target,
            "kurosawa.tenants.mgx.target-systems.base.services.sports.address=http://localhost:8888/sport/v1")
            .run { assertNotNull(it.startupFailure) }
    }

    private fun server(tenant: String): HttpServer = HttpServer.create(InetSocketAddress("localhost", 0), 0).apply {
        createContext("/") { exchange ->
            if (exchange.requestHeaders.getFirst("Authorization") != null || !exchange.requestURI.path.endsWith("/who")) {
                exchange.sendResponseHeaders(400, -1)
                exchange.close()
            } else {
                val body = """{"tenant":"$tenant"}""".toByteArray()
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(200, body.size.toLong())
                exchange.responseBody.use { it.write(body) }
            }
        }
        start()
    }
}
