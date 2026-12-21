package tv.mediagenix.kurosawa.spring

import tv.mediagenix.kurosawa.TransportSecurityPolicy
import java.time.Duration
import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties("kurosawa")
public class KurosawaProperties {
    public var enabled: Boolean = true
    /** Can point at an application's existing tenant tree, e.g. stats-perform.tenants. */
    public var tenantsPrefix: String = "kurosawa.tenants"
    public var tenants: Map<String, TenantProperties> = emptyMap()
    public var json: JsonProperties = JsonProperties()

    public class JsonProperties {
        /** Required when more than one supported application mapper is available. */
        public var mapperBean: String? = null
    }

    public class ServiceProperties {
        /** Optional complete API root. Blank values are ignored. */
        public var overrideUrl: String = ""
        /** Legacy alias for override-url; a non-blank override-url takes precedence. */
        public var address: String = ""
    }

    public class TenantProperties {
        public var targetSystems: Map<String, TargetSystemProperties> = emptyMap()
    }

    public class TargetSystemProperties {
        public var type: String = "MEDIAGENIX_BASE"
        /** Service root; login is resolved as <address>/login. */
        public var address: String = ""
        public var requiresAuth: Boolean = true
        public var user: String? = null
        public var password: String? = null
        public var requestTimeout: Duration = Duration.ofSeconds(30)
        public var transportSecurityPolicy: TransportSecurityPolicy = TransportSecurityPolicy.STRICT_HTTPS
        public var services: Map<String, ServiceProperties> = emptyMap()
    }
}
