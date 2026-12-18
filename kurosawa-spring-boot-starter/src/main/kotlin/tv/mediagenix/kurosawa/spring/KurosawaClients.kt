package tv.mediagenix.kurosawa.spring

import tv.mediagenix.kurosawa.KurosawaClient
import java.io.Closeable
import java.util.concurrent.atomic.AtomicBoolean

/** Owns one independent client/session per tenant and target system. */
public class KurosawaClients(clients: Map<String, Map<String, KurosawaClient>>) : Closeable {
    private val clients = clients.mapValues { (_, targets) -> targets.toMap() }
    private val closed = AtomicBoolean(false)

    public operator fun get(tenant: String, targetSystem: String): KurosawaClient {
        check(!closed.get()) { "Kurosawa clients have been closed" }
        return requireNotNull(clients[tenant]?.get(targetSystem)) {
            "No Mediagenix Base client configured for tenant '$tenant' and target system '$targetSystem'"
        }
    }

    override fun close() {
        if (closed.compareAndSet(false, true)) {
            clients.values.flatMap { it.values }.toSet().forEach { it.close() }
        }
    }
}
