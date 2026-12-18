package com.mgx.kurosawa

import com.mgx.kurosawa.internal.RestTransport
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.cio.CIO
import java.io.Closeable
import kotlinx.serialization.encodeToString

/** Creates a reusable client. Close it when the application shuts down. */
public fun kurosawa(configure: KurosawaConfig.() -> Unit): KurosawaClient =
    createClient(configure) { CIO.create() }

internal fun createClient(
    configure: KurosawaConfig.() -> Unit,
    engineFactory: () -> HttpClientEngine,
): KurosawaClient {
    val config = KurosawaConfig().apply(configure).also { it.validate() }
    return KurosawaClient(RestTransport(config, engineFactory()))
}

public class KurosawaClient internal constructor(
    @PublishedApi internal val transport: RestTransport,
) : Closeable {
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
