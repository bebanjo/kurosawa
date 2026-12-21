package tv.mediagenix.kurosawa.spring

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.test.*
import kotlinx.coroutines.runBlocking
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.env.YamlPropertySourceLoader
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.core.io.ByteArrayResource

class ServiceOverrideConfigurationTest {
    private val runner = ApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(KurosawaAutoConfiguration::class.java))

    @Test
    fun `missing empty and whitespace overrides preserve default paths with either tenant prefix`() = withServer { base, paths ->
        val variants = listOf(
            "",
            "services:\n  sports: {}\n  trailer: {}",
            "services:\n  sports:\n    override-url: ''\n  trailer:\n    override-url: ''",
            "services:\n  sports:\n    override-url: '   '\n  trailer:\n    address: '   '",
            "services:\n  sports:\n    override-url: \${KUROSAWA_TEST_OPTIONAL_OVERRIDE:}\n  trailer:\n    override-url: \${KUROSAWA_TEST_OPTIONAL_OVERRIDE:}",
        )
        for (root in listOf("kurosawa", "stats-perform")) {
            for (services in variants) {
                yamlRunner(root, target("$base/deployment/") + "\n" + services).run { context ->
                    assertNull(context.startupFailure, "$root: $services")
                    val api = context.getBean(KurosawaClients::class.java)["mgx", "base"]
                    assertTrue(paths.isEmpty(), "Configuration must not perform HTTP")
                    runBlocking {
                        assertTrue(api.sports.leagues.list().isEmpty())
                        assertTrue(api.trailer.trailers.list().isEmpty())
                        assertFailsWith<IllegalArgumentException> { api["unknown"] }
                    }
                }
                assertEquals(listOf("/deployment/sport/v1/leagues", "/deployment/trailer/v1/trailers"), paths.toList())
                paths.clear()
            }
        }
    }

    @Test
    fun `environment placeholder overrides only its service using the full API root`() = withServer { base, basePaths ->
        withServer { other, overridePaths ->
            for (root in listOf("kurosawa", "stats-perform")) {
                val services = """
                    services:
                      sports:
                        override-url: ${'$'}{KUROSAWA_TEST_SPORTS_OVERRIDE:}
                """.trimIndent()
                yamlRunner(root, target("$base/deployment") + "\n" + services)
                    .withPropertyValues("KUROSAWA_TEST_SPORTS_OVERRIDE=$other/custom-api/v9/")
                    .run { context ->
                        assertNull(context.startupFailure)
                        val api = context.getBean(KurosawaClients::class.java)["mgx", "base"]
                        runBlocking {
                            api.sports.leagues.list()
                            api.trailer.trailers.list()
                        }
                    }
                assertEquals(listOf("/custom-api/v9/leagues"), overridePaths.toList())
                assertEquals(listOf("/deployment/trailer/v1/trailers"), basePaths.toList())
                basePaths.clear()
                overridePaths.clear()
            }
        }
    }

    @Test
    fun `override-url takes precedence and blank values fall back to the legacy alias`() = withServer { base, paths ->
        val cases = listOf(
            "override-url: $base/new-root\naddress: not-a-url" to "/new-root/leagues",
            "override-url: ''\naddress: $base/legacy-root" to "/legacy-root/leagues",
            "override-url: '   '\naddress: $base/legacy-root" to "/legacy-root/leagues",
        )
        for ((properties, expected) in cases) {
            val services = "services:\n  sports:\n" + properties.prependIndent("    ")
            yamlRunner("kurosawa", target(base) + "\n" + services).run { context ->
                assertNull(context.startupFailure)
                runBlocking { context.getBean(KurosawaClients::class.java)["mgx", "base"].sports.leagues.list() }
            }
            assertEquals(listOf(expected), paths.toList())
            paths.clear()
        }
    }

    @Test
    fun `nonempty invalid overrides fail startup instead of falling back`() {
        for (invalid in listOf("not-a-url", "ftp://other.test/root", "https://other.test/root?query=1")) {
            val services = """
                services:
                  sports:
                    override-url: $invalid
                    address: https://legacy.test/sport/v1/
            """.trimIndent()
            yamlRunner("kurosawa", target("https://base.test/") + "\n" + services)
                .run { assertNotNull(it.startupFailure) }
        }
        yamlRunner("kurosawa", """
            address: https://base.test/
            requires-auth: false
            services:
              sports:
                override-url: http://other.test/sport/v1/
        """).run { assertNotNull(it.startupFailure) }
    }

    @Test
    fun `new override URLs stay independent per tenant and support arbitrary aliases`() = withServer { base, paths ->
        runner.withPropertyValues(
            "kurosawa.tenants.mgx.target-systems.base.address=$base/mgx",
            "kurosawa.tenants.mgx.target-systems.base.requires-auth=false",
            "kurosawa.tenants.mgx.target-systems.base.transport-security-policy=ALLOW_HTTP",
            "kurosawa.tenants.mgx.target-systems.base.services.sports.override-url=$base/mgx-sports",
            "kurosawa.tenants.mgx.target-systems.base.services.trailer.override-url=$base/mgx-trailer",
            "kurosawa.tenants.mgx.target-systems.base.services.future.override-url=$base/future-api",
            "kurosawa.tenants.mgx.target-systems.base.services.unknown.override-url=   ",
            "kurosawa.tenants.abc.target-systems.base.address=$base/abc",
            "kurosawa.tenants.abc.target-systems.base.requires-auth=false",
            "kurosawa.tenants.abc.target-systems.base.transport-security-policy=ALLOW_HTTP",
            "kurosawa.tenants.abc.target-systems.base.services.sports.override-url=$base/abc-sports",
            "kurosawa.tenants.abc.target-systems.base.services.trailer.override-url=$base/abc-trailer",
        ).run { context ->
            assertNull(context.startupFailure)
            val clients = context.getBean(KurosawaClients::class.java)
            runBlocking {
                for (tenant in listOf("mgx", "abc")) {
                    clients[tenant, "base"].sports.leagues.list()
                    clients[tenant, "base"].trailer.trailers.list()
                }
                clients["mgx", "base"]["future"]["resources"].list()
                assertFailsWith<IllegalArgumentException> { clients["mgx", "base"]["unknown"] }
                assertFailsWith<IllegalArgumentException> { clients["abc", "base"]["future"] }
            }
        }
        assertEquals(listOf("/mgx-sports/leagues", "/mgx-trailer/trailers", "/abc-sports/leagues",
            "/abc-trailer/trailers", "/future-api/resources"), paths.toList())
    }

    private fun target(address: String): String = """
        address: $address
        requires-auth: false
        transport-security-policy: ALLOW_HTTP
    """.trimIndent()

    private fun yamlRunner(root: String, target: String): ApplicationContextRunner {
        val yaml = "$root:\n  tenants:\n    mgx:\n      target-systems:\n        base:\n" +
            target.trimIndent().prependIndent("          ") +
            if (root == "kurosawa") "" else "\nkurosawa:\n  tenants-prefix: $root.tenants\n"
        return runner.withInitializer { context ->
            YamlPropertySourceLoader().load("service-overrides-yaml", ByteArrayResource(yaml.toByteArray()))
                .forEach { context.environment.propertySources.addLast(it) }
        }
    }

    private fun withServer(block: (String, ConcurrentLinkedQueue<String>) -> Unit) {
        val paths = ConcurrentLinkedQueue<String>()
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
        try { block("http://localhost:${server.address.port}", paths) } finally { server.stop(0) }
    }
}
