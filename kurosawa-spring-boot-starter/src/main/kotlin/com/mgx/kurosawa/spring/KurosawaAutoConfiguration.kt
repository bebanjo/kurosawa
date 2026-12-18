package com.mgx.kurosawa.spring

import com.mgx.kurosawa.KurosawaClient
import com.mgx.kurosawa.kurosawa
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

@AutoConfiguration
@ConditionalOnClass(KurosawaClient::class)
@ConditionalOnProperty(prefix = "kurosawa", name = ["enabled"], havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(KurosawaProperties::class)
public class KurosawaAutoConfiguration {
    @Bean(destroyMethod = "close")
    @ConditionalOnMissingBean(KurosawaClients::class)
    public fun kurosawaClients(properties: KurosawaProperties, environment: Environment): KurosawaClients {
        require(properties.tenantsPrefix.isNotBlank()) { "kurosawa.tenants-prefix must not be blank" }
        val tenants = if (properties.tenantsPrefix == "kurosawa.tenants") properties.tenants else {
            requireNotNull(Binder.get(environment).bind(
                properties.tenantsPrefix,
                Bindable.mapOf(String::class.java, KurosawaProperties.TenantProperties::class.java),
            ).orElse(null)) { "No tenants configured at '${properties.tenantsPrefix}'" }
        }
        val clients = mutableMapOf<String, MutableMap<String, KurosawaClient>>()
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
