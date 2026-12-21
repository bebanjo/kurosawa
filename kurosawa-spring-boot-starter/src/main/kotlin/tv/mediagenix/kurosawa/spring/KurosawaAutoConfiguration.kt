package tv.mediagenix.kurosawa.spring

import tv.mediagenix.kurosawa.KurosawaClient
import tv.mediagenix.kurosawa.kurosawa
import tv.mediagenix.kurosawa.json.ValueConverter
import kotlin.time.toKotlinDuration
import org.springframework.boot.autoconfigure.AutoConfiguration
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.boot.context.properties.bind.Bindable
import org.springframework.boot.context.properties.bind.Binder
import org.springframework.context.annotation.Bean
import org.springframework.core.env.Environment
import org.springframework.beans.factory.ObjectProvider
import org.springframework.beans.factory.ListableBeanFactory

@AutoConfiguration
@ConditionalOnClass(KurosawaClient::class)
@ConditionalOnProperty(prefix = "kurosawa", name = ["enabled"], havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(KurosawaProperties::class)
public class KurosawaAutoConfiguration {
    @Bean(destroyMethod = "close")
    @ConditionalOnMissingBean(KurosawaClients::class)
    public fun kurosawaClients(
        properties: KurosawaProperties,
        environment: Environment,
        converters: ObjectProvider<ValueConverter>,
        beanFactory: ListableBeanFactory,
    ): KurosawaClients {
        require(properties.tenantsPrefix.isNotBlank()) { "kurosawa.tenants-prefix must not be blank" }
        val tenants = if (properties.tenantsPrefix == "kurosawa.tenants") properties.tenants else {
            requireNotNull(Binder.get(environment).bind(
                properties.tenantsPrefix,
                Bindable.mapOf(String::class.java, KurosawaProperties.TenantProperties::class.java),
            ).orElse(null)) { "No tenants configured at '${properties.tenantsPrefix}'" }
        }
        val clients = mutableMapOf<String, MutableMap<String, KurosawaClient>>()
        val converter by lazy {
            converters.ifAvailable ?: MapperSelection.select(properties.json.mapperBean, beanFactory)
        }
        try {
            tenants.forEach { (tenant, config) ->
                config.targetSystems.filterValues { it.type == "MEDIAGENIX_BASE" }.forEach { (id, target) ->
                    val prefix = "${properties.tenantsPrefix}.$tenant.target-systems.$id"
                    if (target.requiresAuth) {
                        require(!target.user.isNullOrBlank()) { "$prefix.user is required when requires-auth is true" }
                        require(!target.password.isNullOrEmpty()) { "$prefix.password is required when requires-auth is true" }
                    }
                    val client = kurosawa {
                        baseUrl = target.address
                        requestTimeout = target.requestTimeout.toKotlinDuration()
                        transportSecurityPolicy = target.transportSecurityPolicy
                        valueConverter = converter
                        target.services.forEach { (name, settings) ->
                            val override = settings.overrideUrl.takeIf { it.isNotBlank() }
                                ?: settings.address.takeIf { it.isNotBlank() }
                            if (override != null) service(name, override)
                        }
                        if (target.requiresAuth) {
                            mediagenixAuth(requireNotNull(target.user), requireNotNull(target.password))
                        } else {
                            noAuth()
                        }
                    }
                    clients.getOrPut(tenant) { mutableMapOf() }[id] = client
                }
            }
            return KurosawaClients(clients)
        } catch (failure: Exception) {
            clients.values.flatMap { it.values }.forEach { it.close() }
            throw failure
        }
    }
}
