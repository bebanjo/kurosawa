package tv.mediagenix.kurosawa

import tv.mediagenix.kurosawa.internal.RestTransport
import tv.mediagenix.kurosawa.dynamic.ResourceNode
import tv.mediagenix.kurosawa.navigation.SportsApi
import tv.mediagenix.kurosawa.navigation.TrailerApi
import tv.mediagenix.kurosawa.json.Jackson3ValueConverter
import tv.mediagenix.kurosawa.json.ValueConverter
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.cio.CIO
import java.io.Closeable
import java.util.concurrent.ConcurrentHashMap
import kotlinx.serialization.encodeToString

/** Creates a reusable client. Close it when the application shuts down. */
public fun kurosawa(configure: KurosawaConfig.() -> Unit): KurosawaClient =
    createClient(configure) { CIO.create() }

internal fun createClient(
    configure: KurosawaConfig.() -> Unit,
    engineFactory: () -> HttpClientEngine,
): KurosawaClient {
    val config = KurosawaConfig().apply(configure).also { it.validate() }
    val converter = config.valueConverter ?: Jackson3ValueConverter()
    return KurosawaClient(RestTransport(config, engineFactory()), converter)
}

public class KurosawaClient internal constructor(
    @PublishedApi internal val transport: RestTransport,
    private val converter: ValueConverter,
) : Closeable {
    private val resources = ConcurrentHashMap<String, ResourceNode>()

    @get:JvmName("getSportsApi")
    public val sports: SportsApi get() = SportsApi(this["sports"])

    /** Retains the original JVM descriptor for already compiled consumers. */
    public fun getSports(): ResourceNode = this["sports"]

    public val trailer: TrailerApi get() = TrailerApi(this["trailer"])

    /** Varargs keep bracket navigation distinct from the existing type-inferred generic GET. */
    public operator fun get(vararg services: String): ResourceNode {
        require(services.size == 1) { "Select exactly one service alias" }
        return resources.computeIfAbsent(services.single()) {
            ResourceNode(transport.service(it), converter, emptyList())
        }
    }

    /** Performs a GET and deserializes its JSON response into [Response]. */
    public suspend inline fun <reified Response> get(
        path: String,
        query: Map<String, String> = emptyMap(),
    ): Response = transport.decode(transport.request("GET", path, query))

    /** Performs a POST with a JSON body. Use Unit for responses without content. */
    public suspend inline fun <reified Response, reified Body> post(
        path: String,
        body: Body,
        query: Map<String, String> = emptyMap(),
    ): Response = transport.decode(
        transport.request("POST", path, query, transport.json.encodeToString(body)),
    )

    override fun close() {
        transport.close()
    }
}
