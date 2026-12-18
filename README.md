# Kurosawa

A Kotlin/JVM client library for [Mediagenix Base REST APIs](https://www.mediagenix.tv/api-j7d2XD7sFqcdWGeS/docs/112026_r9/Content/Mediagenix%20Base/_General/API%20Overview.htm),
designed for use in Helios and other JVM applications. The core module is independent of Spring and Apache Camel.
The optional `kurosawa-spring-boot-starter` adds YAML configuration and manages clients
for multiple tenants and target systems.

## Requirements and versions

- JDK 21 to build; Java 17 bytecode for applications running on Java 17 or later.
- Kotlin 2.5.0.
- Gradle 9.8.1 through the included wrapper; no Gradle installation is required.
- Ktor Client 3.6.3 with the CIO engine and kotlinx.serialization 1.13.0.
- Jackson 3.1.4 for the default dynamic converter, aligned with Spring Boot 4.0.7.
- Optional Jackson 2 application-mapper integration, tested with 2.18.8.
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

- Core client: `tv.mediagenix:kurosawa:0.1.0-SNAPSHOT`.
- Spring Boot starter: `tv.mediagenix:kurosawa-spring-boot-starter:0.1.0-SNAPSHOT`.

The Maven group is `tv.mediagenix`, following the company's reversed domain name.
Public Kotlin packages use `tv.mediagenix.kurosawa`.

Source JARs are included. The group and version are configured in `build.gradle.kts`.
Maven Central publication is not configured.

## Manual publication to GitHub Packages

Both modules publish to `https://maven.pkg.github.com/bebanjo/kurosawa`, matching this
project's GitHub repository. The shared configuration in `build.gradle.kts` applies
to both Maven publications, including their source JARs and dependency metadata.

### Credentials

Use your GitHub username and a personal access token **(classic)** with `write:packages`
and write access to the repository. Authorize the token for the organization if its SSO
policy requires it. See [GitHub's authentication documentation](https://docs.github.com/en/packages/working-with-a-github-packages-registry/working-with-the-gradle-registry#authenticating-to-github-packages).

Gradle resolves these credentials only when a publishing task needs them. Ordinary
builds, tests, and `publishToMavenLocal` do not require GitHub credentials.

For a terminal session, run the following in Bash or Zsh. When `read` waits, paste the
token and press Enter; input is hidden and the token is not entered in shell history:

```bash
export ORG_GRADLE_PROJECT_GitHubPackagesUsername="YOUR_GITHUB_USERNAME"
read -rs ORG_GRADLE_PROJECT_GitHubPackagesPassword
export ORG_GRADLE_PROJECT_GitHubPackagesPassword
```

Alternatively, add the following properties to your **user-level**
`~/.gradle/gradle.properties`, outside this repository:

```properties
GitHubPackagesUsername=YOUR_GITHUB_USERNAME
GitHubPackagesPassword=YOUR_CLASSIC_PAT
```

Replace the placeholders locally. Keep credentials out of the project's tracked
`gradle.properties`, build scripts, and command-line arguments. Gradle also supports
the environment variables above as project properties; see
[Gradle project properties](https://docs.gradle.org/current/userguide/build_environment.html#sec:project_properties).

### Publish both modules

From the repository root, verify the build first, then publish:

```bash
./gradlew clean build
./gradlew publishAllPublicationsToGitHubPackagesRepository
```

The second command publishes both `tv.mediagenix:kurosawa` and
`tv.mediagenix:kurosawa-spring-boot-starter` with the version defined in the root build
script. The current version is `0.1.0-SNAPSHOT`; change it in `build.gradle.kts` when
preparing a release. The starter inherits the core module's version.

To inspect the publication task graph without uploading anything:

```bash
./gradlew publishAllPublicationsToGitHubPackagesRepository --dry-run
```

Publication is manual and uses Gradle's Maven Publish plugin. No GitHub Actions
workflow is required.

### Consume from Helios or another Maven application

GitHub's Maven registry requires authentication to download public packages too.
Consumers need a classic token with `read:packages` and access to the package.
See [GitHub's Maven registry documentation](https://docs.github.com/en/packages/working-with-a-github-packages-registry/working-with-the-apache-maven-registry).

Add the repository and dependency to the consuming application's POM:

```xml
<repositories>
    <repository>
        <id>GitHubPackages</id>
        <url>https://maven.pkg.github.com/bebanjo/kurosawa</url>
        <releases>
            <enabled>true</enabled>
        </releases>
        <snapshots>
            <enabled>true</enabled>
        </snapshots>
    </repository>
</repositories>

<dependencies>
    <dependency>
        <groupId>tv.mediagenix</groupId>
        <artifactId>kurosawa-spring-boot-starter</artifactId>
        <version>0.1.0-SNAPSHOT</version>
    </dependency>
</dependencies>
```

The starter brings in the core module transitively. For applications without Spring,
use `kurosawa` as the artifact ID instead.

Merge this server into your local `~/.m2/settings.xml`. It reads the same environment
variables as the publishing example; set them with the consumer's username and token
when downloading packages. Credentials stored only in Gradle's user properties are
not automatically available to Maven.

```xml
<settings>
    <servers>
        <server>
            <id>GitHubPackages</id>
            <username>${env.ORG_GRADLE_PROJECT_GitHubPackagesUsername}</username>
            <password>${env.ORG_GRADLE_PROJECT_GitHubPackagesPassword}</password>
        </server>
    </servers>
</settings>
```

## Configuration and authentication

The base URL may include a service prefix, such as `https://api.example.com/api/`.
Operation paths are relative, have no leading `/`, and preserve that prefix.
Use HTTPS for authenticated connections.

### Mediagenix Base: username and password to JWT

```kotlin
import tv.mediagenix.kurosawa.kurosawa

val api = kurosawa {
    baseUrl = requireNotNull(System.getenv("MEDIAGENIX_BASE_URL"))
    mediagenixAuth(
        username = requireNotNull(System.getenv("MEDIAGENIX_BASE_USER")),
        password = requireNotNull(System.getenv("MEDIAGENIX_BASE_PASSWORD")),
    )
}
```

The implementation follows the [Mediagenix Base authentication documentation](https://www.mediagenix.tv/api-j7d2XD7sFqcdWGeS/docs/112026_r9/Content/Mediagenix%20Base/_General/Security/Authentication.htm):

- Login happens lazily through `POST <service-root>/login` with JSON `username` and `password` fields.
  Generic GET/POST use `baseUrl` as their service root; dynamic resources use the selected service address.
- A successful response must contain `statusCode: "0"` and a valid `token` value.
- API requests send `Authorization: Bearer <token>`.
- Each client/service pair caches its token. Concurrent requests in that scope share a single login.

The session does not inspect or verify JWT claims; it reuses the token until a 401 response
is received. A 401 invalidates that token. A GET logs in again and retries once.
POST, PUT, DELETE, and other writes are **not replayed**: the error is propagated, and the next
operation obtains a new token.
A 403 does not trigger another login. Login failures produce an `AuthenticationException`
that excludes credentials, tokens, and the response body.

### Environments without authentication

```kotlin
import tv.mediagenix.kurosawa.TransportSecurityPolicy
import tv.mediagenix.kurosawa.kurosawa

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
    <groupId>tv.mediagenix</groupId>
    <artifactId>kurosawa-spring-boot-starter</artifactId>
    <version>0.1.0-SNAPSHOT</version>
</dependency>
```

For Gradle: `implementation("tv.mediagenix:kurosawa-spring-boot-starter:0.1.0-SNAPSHOT")`.
The starter is discovered automatically; package scanning and manual configuration imports
are not required. Install the artifacts [locally](#local-installation), or configure
[GitHub Packages](#manual-publication-to-github-packages) after publishing them there.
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
import tv.mediagenix.kurosawa.spring.KurosawaClients
import org.springframework.stereotype.Service

@Service
class MyIntegration(private val clients: KurosawaClients) {
    suspend fun leagues(tenant: String) =
        clients[tenant, "mgx-base"].sports["leagues"].list()
}
```

Spring closes all clients when the application context shuts down. The registry is shared:
do not close it or its clients from individual operations. Define your own `KurosawaClients`
bean to override the default registry. `kurosawa.enabled: false` disables the entire
auto-configuration. `requires-auth: false` keeps a target client enabled without authenticating it.

## Dynamic REST API

See the [public Mediagenix Base API overview](https://www.mediagenix.tv/api-j7d2XD7sFqcdWGeS/docs/112026_r9/Content/Mediagenix%20Base/_General/API%20Overview.htm)
for the available APIs and their methods.

The dynamic API preserves all JSON properties and needs no domain DTOs. New attributes
and new resources beneath a configured API root can be consumed with the same SDK version.
The server remains responsible for supported routes, verbs, filters, and required fields.

### Read resources and collections

```kotlin
import java.time.Instant

val api = clients["mgx", "mgx-base"]
val league = api.sports["leagues"].get("PL")

val leagueId: String? by league
val title: String? by league
val active: Boolean? by league
val priority: Int? by league
val tags: List<String>? by league
val lastModified: Instant? by league
val attributes: Map<String, Any?>? by league

val leagues = api.sports["leagues"].list()
leagues.forEach { item ->
    val leagueId: String? by item
    val title: String? by item
    println("$leagueId - $title")
}
```

`get()` reads a JSON object; `list()` reads a top-level array of JSON objects and returns
`List<ResourceDocument>`. League and location array shapes have been confirmed from
supplied server responses. Other server response shapes must be checked before using
`list()`; object envelopes are not silently unwrapped.

Missing keys and explicit JSON null return null for nullable declarations. Incompatible
values throw `FieldConversionException`, including overflow, fractional numbers requested
as integers, wrong collection element types, and invalid dates. A missing/null value
requested as a non-null Kotlin type also throws. Conversion uses the full Kotlin type,
including nested generics and nullable collection elements. Scalar coercion such as
`"10"` into `Int` or `true` into `String` is rejected.

Fields use exact names. Use an explicit delegate when a wire name is not an idiomatic
Kotlin identifier:

```kotlin
val schedulingType: String? by league.field("scheduling-type")
val id: String? by league.field("leagueId")
val updatedAt: Instant? by league.field("updated_at")
```

JSON fields remain accessible through `league.json`. Consumer-owned DTOs are optional:
`league.decode<MyDto>()` uses the selected mapper and its modules. Dynamic access itself
does not require `@Serializable` or the Kotlin serialization compiler plugin.

### Filter and paginate

```kotlin
val leagues = api.sports["leagues"].list(
    "sportKind" to "Football",
    "active" to true,
) {
    limit = 100
    offset = 0
    sort = "-title"
}
```

Pairs become Sport API equality expressions in one `filter` parameter:
`eq(sportKind,Football);eq(active,true)`. A null filter value becomes `null(field)`.
Field names are dynamic; new names are forwarded, and the server decides whether they
are searchable. Adding an API attribute does not automatically make it filterable.

`limit` must be positive and `offset` non-negative. Each `list()` performs one search
request, with at most one authentication retry. It does not retrieve every page or invent
total counts, server page limits, or cursors. Content search requires a filter on the server.

For explicit vendor expressions:

```kotlin
val leagues = api.sports["leagues"].list {
    rawFilter = "eq(sportKind,Football);notNull(title)"
    parameter("future-option", "value")
}
```

Do not combine `rawFilter` with equality pairs. Reserved filter characters such as
commas, semicolons, parentheses, and control characters require an explicitly formed
vendor expression; the SDK does not guess the server's quoting rules. Query parameters
are URL-encoded once. `parameter(...)` handles additional query options, while dedicated
filter/paging/sort properties handle their reserved parameter names.

### Write resources

```kotlin
api.sports["leagues"].create {
    "leagueId" to "PL"
    "title" to "Premier League"
    "sportKind" to "Football"
    "attributes" to obj {
        "source" to "external"
        "enabled" to true
    }
    "tags" to listOf("live", "football")
}

val result = api.sports["leagues"].update("PL") {
    "title" to "English Premier League"
    "priority" to 10
    "remarks" to null
}

api.sports["leagues"].delete("PL")
```

The scoped `to` function records JSON fields. Construct nested objects with `obj {}`;
prebuilt maps, lists of `obj {}` values, and supported date/custom values can also be
supplied. Duplicate keys are rejected. Because the recording `to` shadows Kotlin's
Pair-producing `to`, build ordinary `mapOf("key" to value)` maps outside the payload
block, or use `obj {}` inside it.

Absent keys stay absent. Explicit nulls are retained, including in maps, even if the
application mapper normally excludes null values. Payloads are snapshotted before HTTP
and are independent across concurrent requests.

- `create` sends POST. In Sport API this means **create or update**, not create-only.
- `update(id)` sends PUT with the supplied JSON. It does not imitate PATCH or perform
  a read/merge/write sequence. Check how the server treats omitted fields before
  relying on partial-update semantics.
- `delete(id)` sends DELETE.

Mutations return a generic `MutationResult`: `result.response` contains status, headers,
and the JSON body; `result.document` provides delegated access when the response is an
object. It is null for an empty response. Sport API normally returns a confirmation
with `timestamp`, `concept`, and `message`, not the saved object. The SDK preserves
HTTP 200 versus 201 and does not perform an implicit follow-up GET.

### Navigate paths and add API roots

```kotlin
val teams = api.sports["leagues"]["PL"]["teams"].list()
// Equivalent object read:
val league = api.sports["leagues"]["PL"].get()
```

Brackets append literal path segments without making requests. IDs are strings and
segments are encoded once. Chaining does not manufacture server capabilities:
`/leagues/{id}/teams` is an illustrative nested path and is not in the inspected Sport
contract. Unsupported routes and verbs propagate the server error.

By default, the dynamic `sports` root appends `sport/v1/` to `baseUrl`, preserving any
deployment prefix. Its login is resolved under that service root. To override the host,
port, or complete path in standalone code:

```kotlin
val api = kurosawa {
    baseUrl = "https://base.example.com/"
    mediagenixAuth("api-user", "password-from-configuration")
    service("sports", "https://sports.example.com/sport/v1/")
    service("future-api", "https://other.example.com/business/v2/")
}

// A configured root needs no new static SDK property.
val resources = api["future-api"]["new-resource"].list()
```

`api["sports"]` and `api.sports` resolve the same scope. An unconfigured root alias
fails before HTTP. If `baseUrl` already includes `/sport/v1`, configure the full sports
address explicitly; the SDK does not guess or strip an existing service suffix.
Generic `api.get<Response>(...)` and `api.post<Response, Body>(...)` keep their previous
base URL behavior.

Spring YAML can override addresses per tenant/target:

```yaml
kurosawa:
  tenants:
    mgx:
      target-systems:
        mgx-base:
          address: ${MEDIAGENIX_BASE_URL_MGX}
          user: ${MEDIAGENIX_BASE_USER_MGX}
          password: ${MEDIAGENIX_BASE_PASSWORD_MGX}
          services:
            sports:
              address: ${MEDIAGENIX_SPORTS_URL_MGX}
```

The root client owns one HTTP client/engine. Each API scope owns an independent JWT
session, even when hosts or usernames match. Service overrides inherit the target's
credentials, timeout, auth flag, and transport policy. Closing the parent closes HTTP
resources once; response snapshots remain usable independently.

### Jackson 2 and Jackson 3

The default standalone converter is `Jackson3ValueConverter`, with Java time support
and the Kotlin module for optional DTO decoding. Both adapter types implement
`tv.mediagenix.kurosawa.json.ValueConverter`. Configure mappers before creating clients;
custom converters must support concurrent calls.

```kotlin
import tv.mediagenix.kurosawa.json.Jackson2ValueConverter
import tv.mediagenix.kurosawa.json.Jackson3ValueConverter

val api = kurosawa {
    baseUrl = "https://base.example.com/"
    noAuth()
    valueConverter = Jackson2ValueConverter(applicationObjectMapper)
    // For Jackson 3: valueConverter = Jackson3ValueConverter(applicationJsonMapper)
}
```

Jackson 2 is an optional application dependency: provide `jackson-databind` and the
modules you use, such as `jackson-datatype-jsr310` for Java time. The adapter copies the
configured mapper, preserving its customizations. Jackson 3's immutable application
mapper is reused read-only. Neither adapter registers replacement modules on your
mapper or modifies its configuration. Custom date formats and serializers are retained;
requested types unsupported by that mapper produce a conversion error.

In Spring Boot, a `ValueConverter` bean takes precedence. Otherwise the starter wraps
the single supported application mapper bean, whether Jackson 2 or 3. If several mapper
beans exist, select one explicitly:

```yaml
kurosawa:
  json:
    mapper-bean: objectMapper
```

With no application mapper bean, the starter uses the standalone default. An explicit
converter overrides mapper selection. Keep the Jackson core/databind/Kotlin module
versions compatible with the application's dependency management. The adapters are
tested with Jackson 2.18.8 and Jackson 3.1.4, alongside Spring Boot 4.0.7.

### Errors, raw responses, and contract coverage

HTTP statuses outside 200–299 produce `ApiException` with `statusCode`, `responseBody`,
and optional parsed `error` JSON for validation details such as 422 messages. The default
exception message excludes the response body. Network, timeout, and cancellation errors
propagate. A Mediagenix GET may refresh a rejected JWT once; writes are never replayed.

Use the explicit response operation for other JSON shapes or complete HTTP metadata:

```kotlin
val response = api.sports["healthcheck"].request()
println(response.statusCode)
println(response.body)
```

`request(method, parameters, body)` supports explicit query dialects and arbitrary JSON
values. Malformed JSON and unexpected object/collection shapes produce
`UnexpectedResponseException` rather than silently changing the response shape.

Contract tests exercise all 38 method/path pairs from the inspected Sport OpenAPI with
synthetic payloads through the same engine. This verifies routing and shared behavior,
not unobserved production response shapes or unsupported nested routes. Live validation
against a Mediagenix deployment and full Helios integration remain separate checks.

### Existing generic operations

The existing `get<Response>()` and `post<Response, Body>()` methods remain available.
Those methods use kotlinx.serialization; custom DTOs need `@Serializable` and the
serialization compiler plugin. Their type-inferred GET form is also preserved.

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
    implementation("tv.mediagenix:kurosawa:0.1.0-SNAPSHOT")
}
```

For Maven:

```xml
<dependency>
    <groupId>tv.mediagenix</groupId>
    <artifactId>kurosawa</artifactId>
    <version>0.1.0-SNAPSHOT</version>
</dependency>
```

Both modules generate Java 17 bytecode and Kotlin 2.5.0 metadata. Before integrating with
Helios or another application, check its Kotlin compiler and managed dependency versions
against the versions listed above. A separate Kotlin 2.4 consumer has been compiled against
the built SDK JAR and executed on Java 17, including delegates and nested generic types.
Full integration with Helios and a live Mediagenix server has not yet been verified.

## Project structure

```text
src/main/kotlin/tv/mediagenix/kurosawa/
├── KurosawaClient.kt       # Entry point and suspend operations
├── KurosawaConfig.kt       # Configuration DSL and validation
├── TransportSecurityPolicy.kt
├── ApiException.kt         # Unsuccessful HTTP responses
├── auth/                  # Credentials, authentication, and token sessions
├── dynamic/               # Navigation, documents, delegates, queries, and payloads
├── json/                  # Converter interface and Jackson 2/3 adapters
└── internal/              # HTTP transport, service scopes, and conversion checks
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
