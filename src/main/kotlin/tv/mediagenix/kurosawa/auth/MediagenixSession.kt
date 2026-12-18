package tv.mediagenix.kurosawa.auth

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** One session per client, including when several tenants use the same host. */
internal class MediagenixSession(private val login: suspend () -> String) {
    private val mutex = Mutex()
    private var cachedToken: String? = null

    suspend fun token(): String = mutex.withLock {
        cachedToken ?: login().also { cachedToken = it }
    }

    suspend fun invalidate(rejectedToken: String) {
        mutex.withLock {
            // A concurrent request may already have replaced the rejected token.
            if (cachedToken == rejectedToken) cachedToken = null
        }
    }
}
