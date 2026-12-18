package tv.mediagenix.kurosawa

import tv.mediagenix.kurosawa.auth.Authentication
import tv.mediagenix.kurosawa.auth.Credentials
import tv.mediagenix.kurosawa.json.ValueConverter
import java.net.URI
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

@DslMarker
public annotation class KurosawaDsl

@KurosawaDsl
public class KurosawaConfig internal constructor() {
    public var baseUrl: String = ""
    public var requestTimeout: Duration = 30.seconds
    public var transportSecurityPolicy: TransportSecurityPolicy = TransportSecurityPolicy.STRICT_HTTPS
    public var valueConverter: ValueConverter? = null
    internal var authentication: Authentication? = null
    internal val serviceAddresses: MutableMap<String, String> = linkedMapOf()

    /** Complete service root, including its API prefix. New aliases require no SDK release. */
    public fun service(name: String, address: String) {
        require(name.isNotBlank()) { "Service name must not be blank" }
        serviceAddresses[name] = address
    }

    /** Mediagenix Base: POST login with username/password, then cached Bearer authentication. */
    public fun mediagenixAuth(username: String, password: String) {
        authentication = Authentication.Mediagenix(Credentials(username, password))
    }

    /** Does not log in or add an Authorization header. */
    public fun noAuth() {
        authentication = Authentication.None
    }

    public fun basicAuth(username: String, password: String) {
        require(':' !in username) { "Basic authentication username must not contain ':'" }
        authentication = Authentication.Basic(Credentials(username, password))
    }

    /** Called for every request. The provider owns token acquisition, caching and refresh. */
    public fun bearerAuth(
        username: String,
        password: String,
        tokenProvider: suspend (Credentials) -> String,
    ) {
        authentication = Authentication.Bearer(Credentials(username, password), tokenProvider)
    }

    internal fun validate() {
        validateAddress(baseUrl)
        serviceAddresses.values.forEach { validateAddress(it) }
        require(requestTimeout.isFinite() && requestTimeout.inWholeMilliseconds > 0) {
            "requestTimeout must be finite and at least one millisecond"
        }
    }

    private fun validateAddress(address: String) {
        val uri = URI(address)
        require(uri.scheme in setOf("http", "https") && !uri.host.isNullOrBlank()) {
            "baseUrl must be an absolute HTTP(S) URL"
        }
        require(uri.rawUserInfo == null && uri.rawQuery == null && uri.rawFragment == null) {
            "baseUrl must not include credentials, a query or a fragment"
        }
        val auth = requireNotNull(authentication) { "Configure mediagenixAuth, noAuth, basicAuth or bearerAuth" }
        require(uri.scheme == "https" ||
            (transportSecurityPolicy == TransportSecurityPolicy.ALLOW_HTTP && auth == Authentication.None)) {
            "HTTPS is required; HTTP is only allowed with ALLOW_HTTP and noAuth"
        }
    }
}
