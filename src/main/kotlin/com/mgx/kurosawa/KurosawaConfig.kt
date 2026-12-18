package com.mgx.kurosawa

import com.mgx.kurosawa.auth.Authentication
import com.mgx.kurosawa.auth.Credentials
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
    internal var authentication: Authentication? = null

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
        val uri = URI(baseUrl)
        require(uri.scheme in setOf("http", "https") && !uri.host.isNullOrBlank()) {
            "baseUrl must be an absolute HTTP(S) URL"
        }
        require(uri.rawUserInfo == null && uri.rawQuery == null && uri.rawFragment == null) {
            "baseUrl must not include credentials, a query or a fragment"
        }
        require(requestTimeout.isFinite() && requestTimeout.inWholeMilliseconds > 0) {
            "requestTimeout must be finite and at least one millisecond"
        }
        val auth = requireNotNull(authentication) { "Configure mediagenixAuth, noAuth, basicAuth or bearerAuth" }
        require(uri.scheme == "https" ||
            (transportSecurityPolicy == TransportSecurityPolicy.ALLOW_HTTP && auth == Authentication.None)) {
            "HTTPS is required; HTTP is only allowed with ALLOW_HTTP and noAuth"
        }
    }
}
