package tv.mediagenix.kurosawa.spring

import tv.mediagenix.kurosawa.KurosawaClient
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.time.Duration
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlinx.coroutines.runBlocking
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.autoconfigure.EnableAutoConfiguration
import org.springframework.boot.env.YamlPropertySourceLoader
import org.springframework.boot.test.context.FilteredClassLoader
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.io.ByteArrayResource

class KurosawaAutoConfigurationTest {
    private val runner = ApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(KurosawaAutoConfiguration::class.java))

    @Test
    fun `YAML binds tenant hosts credentials auth flag and duration with safe defaults`() {
        yamlRunner("""
            kurosawa:
              tenants:
                mgx:
                  target-systems:
                    base:
                      address: https://mgx.example.test/api
                      user: mgx-user
                      password: mgx-password
                      request-timeout: 12s
                abc:
                  target-systems:
                    base:
                      address: http://localhost:8888
                      requires-auth: false
                      transport-security-policy: ALLOW_HTTP
                    secondary:
                      address: https://second.example.test
                      user: other-user
                      password: other-password
        """).run { context ->
            assertNull(context.startupFailure)
            val tenants = context.getBean(KurosawaProperties::class.java).tenants
            val mgx = tenants.getValue("mgx").targetSystems.getValue("base")
            assertEquals("https://mgx.example.test/api", mgx.address)
            assertEquals("mgx-user", mgx.user)
            assertEquals("mgx-password", mgx.password)
            assertEquals(Duration.ofSeconds(12), mgx.requestTimeout)
            assertFalse(tenants.getValue("abc").targetSystems.getValue("base").requiresAuth)
            val clients = context.getBean(KurosawaClients::class.java)
            assertSame(clients["mgx", "base"], clients["mgx", "base"])
            assertNotSame(clients["mgx", "base"], clients["abc", "base"])
            assertNotSame(clients["abc", "base"], clients["abc", "secondary"])
            assertFailsWith<IllegalArgumentException> { clients["unknown", "base"] }
        }
    }

    @Test
    fun `Helios tenant prefix is bound while sports and other system types are ignored`() {
        yamlRunner("""
            kurosawa:
              tenants-prefix: stats-perform.tenants
            stats-perform:
              tenants:
                mgx:
                  sports: [soccer]
                  target-systems:
                    mgx-base:
                      type: MEDIAGENIX_BASE
                      address: https://mgx.example.test
                      user: api-user
                      password: secret
                    unrelated:
                      type: OTHER
        """).run { context ->
            assertNull(context.startupFailure)
            val clients = context.getBean(KurosawaClients::class.java)
            assertNotNull(clients["mgx", "mgx-base"])
            assertFailsWith<IllegalArgumentException> { clients["mgx", "unrelated"] }
        }
    }

    @Test
    fun `invalid configurations fail at startup without a network login`() {
        val common = arrayOf("kurosawa.tenants.mgx.target-systems.base.address=https://example.test")
        for (invalid in listOf(
            emptyArray(),
            arrayOf("kurosawa.tenants.mgx.target-systems.base.user=user"),
            arrayOf("kurosawa.tenants.mgx.target-systems.base.requires-auth=false",
                "kurosawa.tenants.mgx.target-systems.base.request-timeout=0s"),
            arrayOf("kurosawa.tenants.mgx.target-systems.base.requires-auth=false",
                "kurosawa.tenants.mgx.target-systems.base.address=http://localhost:8888"),
            arrayOf("kurosawa.tenants-prefix=missing.tenants"),
        )) {
            runner.withPropertyValues(*common, *invalid).run { context ->
                assertNotNull(context.startupFailure)
            }
        }
    }

    @Test
    fun `explicit disabled feature skips invalid tenant configuration`() {
        runner.withPropertyValues(
            "kurosawa.enabled=false",
            "kurosawa.tenants.mgx.target-systems.base.address=invalid",
        ).run { context ->
            assertNull(context.startupFailure)
            assertEquals(0, context.getBeansOfType(KurosawaClients::class.java).size)
        }
    }

    @Test
    fun `user supplied registry takes precedence over auto-configuration`() {
        runner.withUserConfiguration(CustomRegistry::class.java)
            .withPropertyValues("kurosawa.tenants.mgx.target-systems.base.address=invalid")
            .run { context ->
                assertNull(context.startupFailure)
                assertEquals(1, context.getBeansOfType(KurosawaClients::class.java).size)
                assertSame(context.getBean("customRegistry"), context.getBean(KurosawaClients::class.java))
            }
    }

    @Test
    fun `missing core client class disables auto-configuration`() {
        runner.withClassLoader(FilteredClassLoader(KurosawaClient::class.java)).run { context ->
            assertNull(context.startupFailure)
            assertEquals(0, context.getBeansOfType(KurosawaClients::class.java).size)
        }
    }

    @Test
    fun `Spring discovers the registered auto-configuration without explicit import`() {
        ApplicationContextRunner().withUserConfiguration(Discovery::class.java).run { context ->
            assertNull(context.startupFailure)
            assertNotNull(context.getBean(KurosawaClients::class.java))
        }
    }

    @Test
    fun `context shutdown closes registry and client engines`() {
        var registry: KurosawaClients? = null
        runner.withPropertyValues(
            "kurosawa.tenants.mgx.target-systems.base.address=https://example.test",
            "kurosawa.tenants.mgx.target-systems.base.requires-auth=false",
        ).run { context ->
            assertNull(context.startupFailure)
            registry = context.getBean(KurosawaClients::class.java)
            assertNotNull(requireNotNull(registry)["mgx", "base"])
        }
        assertFailsWith<IllegalStateException> { requireNotNull(registry)["mgx", "base"] }
    }

    @Test
    fun `configured hosts are routed independently and no-auth sends no login or credentials`() {
        val servers = listOf(server("mgx"), server("abc"))
        try {
            runner.withPropertyValues(
                "kurosawa.tenants.mgx.target-systems.base.address=http://localhost:${servers[0].address.port}/api",
                "kurosawa.tenants.mgx.target-systems.base.requires-auth=false",
                "kurosawa.tenants.mgx.target-systems.base.transport-security-policy=ALLOW_HTTP",
                "kurosawa.tenants.abc.target-systems.base.address=http://localhost:${servers[1].address.port}/api",
                "kurosawa.tenants.abc.target-systems.base.requires-auth=false",
                "kurosawa.tenants.abc.target-systems.base.transport-security-policy=ALLOW_HTTP",
            ).run { context ->
                assertNull(context.startupFailure)
                val clients = context.getBean(KurosawaClients::class.java)
                runBlocking {
                    assertEquals("mgx", clients["mgx", "base"].get<String>("who"))
                    assertEquals("abc", clients["abc", "base"].get<String>("who"))
                }
            }
        } finally {
            servers.forEach { it.stop(0) }
        }
    }

    private fun server(tenant: String): HttpServer = HttpServer.create(InetSocketAddress("localhost", 0), 0).apply {
        createContext("/api/who") { exchange ->
            val body = "\"$tenant\"".toByteArray()
            if (exchange.requestHeaders.getFirst("Authorization") == null) {
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(200, body.size.toLong())
                exchange.responseBody.use { it.write(body) }
            } else {
                exchange.sendResponseHeaders(400, -1)
                exchange.close()
            }
        }
        start()
    }

    private fun yamlRunner(yaml: String): ApplicationContextRunner = runner.withInitializer { context ->
        YamlPropertySourceLoader().load("test", ByteArrayResource(yaml.trimIndent().toByteArray()))
            .forEach { context.environment.propertySources.addLast(it) }
    }

    @Configuration(proxyBeanMethods = false)
    class CustomRegistry {
        @Bean
        fun customRegistry(): KurosawaClients = KurosawaClients(emptyMap())
    }

    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    class Discovery
}
