# Kurosawa

A Kotlin/JVM client library for Mediagenix Base REST APIs, designed for use in Helios
and other JVM applications. The core module is independent of Spring and Apache Camel.
The optional `kurosawa-spring-boot-starter` adds YAML configuration and manages clients
for multiple tenants and target systems.

## Requirements and versions

- JDK 21 to build; Java 17 bytecode for applications running on Java 17 or later.
- Kotlin 2.5.0.
- Gradle 9.8.1 through the included wrapper; no Gradle installation is required.
- Ktor Client 3.6.3 with the CIO engine and kotlinx.serialization 1.13.0.
- The Spring module is tested with Spring Boot 4.0.7.

Dependency versions are centralized in `gradle/libs.versions.toml`. Gradle 9.8.1 is within
Kotlin 2.5.0's fully supported compatibility range.

References: [Kotlin releases](https://kotlinlang.org/docs/releases.html),
[Gradle compatibility](https://kotlinlang.org/docs/gradle-configure-project.html),
[Ktor releases](https://ktor.io/docs/releases.html).

## Build and test

```bash
./gradlew clean build
```

JAR files are generated in `build/libs/` and `kurosawa-spring-boot-starter/build/libs/`.
Tests use `MockEngine`, Spring application contexts, and local HTTP servers. They do not
require real credentials or access to a Mediagenix server. The first build downloads
Gradle and the dependencies.

## Local installation

Install both modules in your local Maven repository before using the dependency examples below:

```bash
./gradlew publishToMavenLocal
```

Current coordinates:

- Core client: `com.mgx:kurosawa:0.1.0-SNAPSHOT`.
- Spring Boot starter: `com.mgx:kurosawa-spring-boot-starter:0.1.0-SNAPSHOT`.

Source JARs are included. The group and version are configured in `build.gradle.kts`.
Artifacts have not been published to Maven Central, and remote publication is not configured.

## Configuration and authentication

The base URL may include a service prefix, such as `https://api.example.com/api/`.
Operation paths are relative, have no leading `/`, and preserve that prefix.
Use HTTPS for authenticated connections.

### Mediagenix Base: username and password to JWT

```kotlin
import com.mgx.kurosawa.kurosawa

val api = kurosawa {
    baseUrl = requireNotNull(System.getenv("MEDIAGENIX_BASE_URL"))
    mediagenixAuth(
        username = requireNotNull(System.getenv("MEDIAGENIX_BASE_USER")),
        password = requireNotNull(System.getenv("MEDIAGENIX_BASE_PASSWORD")),
    )
}
```

The implementation follows the [Mediagenix Base authentication documentation](https://www.mediagenix.tv/api-j7d2XD7sFqcdWGeS/docs/112026_r9/Content/Mediagenix%20Base/_General/Security/Authentication.htm):

- Login happens lazily through `POST <baseUrl>/login` with JSON `username` and `password` fields.
- A successful response must contain `statusCode: "0"` and a valid `token` value.
- API requests send `Authorization: Bearer <token>`.
- Each client caches its token. Concurrent requests share a single login.

The session does not inspect or verify JWT claims; it reuses the token until a 401 response
is received. A 401 invalidates that token. A GET logs in again and retries once.
A POST is **not replayed**: the error is propagated, and the next operation obtains a new token.
A 403 does not trigger another login. Login failures produce an `AuthenticationException`
that excludes credentials, tokens, and the response body.

### Environments without authentication

```kotlin
import com.mgx.kurosawa.TransportSecurityPolicy
import com.mgx.kurosawa.kurosawa

val api = kurosawa {
    baseUrl = "http://localhost:8888/"
    noAuth()
    transportSecurityPolicy = TransportSecurityPolicy.ALLOW_HTTP
}
```

This mode skips login and does not add an `Authorization` header. The default transport policy
is `STRICT_HTTPS`; `ALLOW_HTTP` permits HTTP only when authentication is disabled.
With HTTPS, `noAuth()` can be used without changing the transport policy.

The generic `basicAuth(user, password)` and
`bearerAuth(user, password) { credentials -> token }` options remain available for other APIs
over HTTPS. With a custom Bearer provider, the caller owns token acquisition, caching,
and refresh.

Set `requestTimeout = 15.seconds`, using `kotlin.time.Duration.Companion.seconds`, to adjust
the timeout of each HTTP exchange. Login has its own exchange and timeout.
Reuse a client throughout the application's lifetime and call `api.close()` on shutdown.
Redirects are not followed, and credentials and HTTP bodies are not logged automatically.

## Spring Boot and multiple tenants

Add the starter, which includes the core client transitively:

```xml
<dependency>
    <groupId>com.mgx</groupId>
    <artifactId>kurosawa-spring-boot-starter</artifactId>
    <version>0.1.0-SNAPSHOT</version>
</dependency>
```

For Gradle: `implementation("com.mgx:kurosawa-spring-boot-starter:0.1.0-SNAPSHOT")`.
The starter is discovered automatically; package scanning and manual configuration imports
are not required. These coordinates currently require the [local installation](#local-installation).
For Gradle consumers, include `mavenLocal()` alongside `mavenCentral()` in your repositories.

The default YAML structure is:

```yaml
kurosawa:
  tenants:
    mgx:
      target-systems:
        mgx-base:
          type: MEDIAGENIX_BASE
          address: ${MEDIAGENIX_BASE_URL_MGX}
          requires-auth: true
          user: ${MEDIAGENIX_BASE_USER_MGX}
          password: ${MEDIAGENIX_BASE_PASSWORD_MGX}
          transport-security-policy: STRICT_HTTPS
          request-timeout: 30s
    abc:
      target-systems:
        mgx-base:
          type: MEDIAGENIX_BASE
          address: http://localhost:8888
          requires-auth: false
          transport-security-policy: ALLOW_HTTP
```

Each tenant/target pair has its own host, credentials, HTTP client, and token, even when
multiple tenants use the same host. Clients are created only for `MEDIAGENIX_BASE` targets.
Other target types and application-specific fields, such as `sports`, are ignored.

Per-target defaults are `type: MEDIAGENIX_BASE`, `requires-auth: true`,
`transport-security-policy: STRICT_HTTPS`, and `request-timeout: 30s`.
`address` is required. `user` and `password` are required when authentication is enabled.
Invalid configuration prevents startup; login happens on the first operation.

To reuse an existing Helios tenant configuration:

```yaml
kurosawa:
  tenants-prefix: stats-perform.tenants

stats-perform:
  tenants:
    # Use the same tenants/target-systems structure shown above.
```

Complete examples: [application.yml](examples/application.yml) and
[application-helios.yml](examples/application-helios.yml). Examples are not bundled as default
application configuration. Spring Boot resolves environment variables in the consuming application.

Inject the registry and select the tenant and target explicitly:

```kotlin
import com.mgx.kurosawa.spring.KurosawaClients
import kotlinx.serialization.json.JsonElement
import org.springframework.stereotype.Service

@Service
class MyIntegration(private val clients: KurosawaClients) {
    suspend fun leagues(tenant: String): JsonElement =
        clients[tenant, "mgx-base"].get("sport/v1/leagues")
}
```

Spring closes all clients when the application context shuts down. The registry is shared:
do not close it or its clients from individual operations. Define your own `KurosawaClients`
bean to override the default registry. `kurosawa.enabled: false` disables the entire
auto-configuration. `requires-auth: false` keeps a target client enabled without authenticating it.

## Available operations

Generic REST operations provide a connection interface and a foundation for future resources.
Operations are `suspend` functions and run within a coroutine without blocking the calling thread.
Custom models require `@Serializable` and the serialization plugin in the consuming project.

The following paths and models are illustrative and are not yet part of the library's API contract:

```kotlin
import com.mgx.kurosawa.KurosawaClient
import kotlinx.serialization.Serializable

@Serializable
data class League(val id: Long, val name: String)

@Serializable
data class NewLeague(val name: String)

suspend fun example(api: KurosawaClient) {
    api.use { client ->
        val leagues = client.get<List<League>>(
            path = "sport/v1/leagues",
            query = mapOf("name" to "Premier League"),
        )

        val saved = client.post<League, NewLeague>(
            path = "sport/v1/leagues",
            body = NewLeague("Premier League"),
        )

        // For an operation without a response body:
        // client.post<Unit, NewLeague>("sport/v1/leagues", NewLeague("Premier League"))
    }
}
```

JSON responses ignore unknown fields. HTTP statuses outside 200–299 produce an `ApiException`
with `statusCode` and `responseBody`; its message excludes the response body.
Network, timeout, cancellation, and deserialization errors propagate to the caller.
Writes are not retried automatically. Token renewal and one GET retry after a 401 apply only
to the Mediagenix authentication mode described above.

## Planned resource DSL

Domain resources and models will be added once their API specifications are available:

```kotlin
// Proposed future usage; NOT implemented yet.
val leagues = api.sports.leagues.list()
val saved = api.sports.leagues.save(newLeague)
```

`sports` and `leagues` can be properties for navigating the API as an object.
Kotlin property getters cannot be `suspend`, so methods such as `list()` and `save()` will
perform HTTP requests. This keeps the interface fluent and compatible with coroutines.
The final syntax, pagination, filters, paths, and write methods depend on the API specifications.

## Using the core client in another project

If Spring Boot integration is not needed, depend on the core module after completing the
[local installation](#local-installation).

For Gradle:

```kotlin
plugins {
    kotlin("jvm") version "2.5.0"
    kotlin("plugin.serialization") version "2.5.0" // Required for custom @Serializable models.
}

repositories {
    mavenLocal()
    mavenCentral()
}

dependencies {
    implementation("com.mgx:kurosawa:0.1.0-SNAPSHOT")
}
```

For Maven:

```xml
<dependency>
    <groupId>com.mgx</groupId>
    <artifactId>kurosawa</artifactId>
    <version>0.1.0-SNAPSHOT</version>
</dependency>
```

Both modules generate Java 17 bytecode and Kotlin 2.5.0 metadata. Before integrating with
Helios or another application, check its Kotlin compiler and managed dependency versions
against the versions listed above. Full integration with Helios and a live Mediagenix server
has not yet been verified.

## Project structure

```text
src/main/kotlin/com/mgx/kurosawa/
├── KurosawaClient.kt       # Entry point and suspend operations
├── KurosawaConfig.kt       # Configuration DSL and validation
├── TransportSecurityPolicy.kt
├── ApiException.kt         # Unsuccessful HTTP responses
├── auth/                  # Credentials, authentication, and token sessions
└── internal/              # HTTP transport and serialization
src/test/kotlin/            # Core client and authentication tests
kurosawa-spring-boot-starter/
├── src/main/kotlin/        # Properties, auto-configuration, and client registry
├── src/main/resources/     # Spring Boot auto-configuration registration
└── src/test/kotlin/        # YAML binding, lifecycle, and routing tests
examples/                   # Consumer application YAML examples
```

The core module has no Spring dependency and does not depend on the `stats-perform` configuration prefix.

## License

Licensed under the [Apache License, Version 2.0](LICENSE).
