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

`address` is the common base URL for all APIs in that target system. Without a
`services` section, Sports uses `<address>/sport/v1/` and Trailer uses
`<address>/trailer/v1/`, preserving deployment prefixes. No service URL needs to be
repeated when these defaults apply.

To replace a complete API root independently, optionally add this under the target:

```yaml
services:
  sports:
    override-url: ${SPORTS_SERVICE_OVERRIDE_URL:}
  trailer:
    override-url: ${TRAILER_SERVICE_OVERRIDE_URL:}
```

An absent, empty, or whitespace-only override leaves the default route in use. A
non-blank `override-url` replaces the complete API root, including its path; no
`sport/v1/` or `trailer/v1/` suffix is appended. Environment variable names are chosen
by the consuming integration and may differ per tenant. Configuring Sports does not
change Trailer's address.

The old `services.<alias>.address` remains a compatibility alias. Resolution selects
the first non-blank value from `override-url`, then the legacy `address`, then the
known default route. A selected non-blank invalid URL fails startup; it does not fall
back to another URL. An unknown service alias requires an explicit complete root;
an empty override does not invent a default route. New aliases use the same service
map without new Spring configuration classes.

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

## Fluent API Navigation

Three navigation styles use the same resource engine, transport, service session,
payload DSL, and response documents:

```kotlin
// Fully dynamic
api["sports"]["leagues"].get("PL")
// Mixed navigation
api.sports["leagues"].get("PL")
// Fluent navigation
val league = api.sports.leagues.get("PL")

val title: String? by league
val sportKind: String? by league
val typed = league.decode<MyLeague>() // Optional application-owned DTO.
```

`sports` and `trailer` are client member properties, so no extension imports are
needed. Each namespace extends `ResourceNode`, preserving root operations such as
`api.sports.get()` and `api.sports.request()`, assignments to `ResourceNode`, and
bracket navigation. Known resource names appear in completion for their namespace.
Navigation is independent of response typing: it still returns generic documents,
with delegated fields and optional DTO decoding.

Accessing a namespace or resource property performs no HTTP, login, or token refresh.
Paths are immutable; repeated and concurrent navigation shares the existing service
session without introducing independent clients or caches. Unknown resources and
configured services remain available immediately:

```kotlin
val resource = api.sports["future-resource"] // Illustrative, not a verified server route.
val other = api["future-api"]["resources"] // Requires service("future-api", address).
```

Filtering, pagination and mutations use the existing operations:

```kotlin
val leagues = api.sports.leagues.list("title" to "Premier League") {
    limit = 100
    offset = 0
}
api.sports.leagues.create {
    "leagueId" to "PL"
    "title" to "Premier League"
}
api.sports.leagues.update("PL") { "title" to "English Premier League" }
api.sports.leagues.delete("PL")
```

Declarations describe paths, not all server capabilities. For example, a lookup
resource may support only GET even though `ResourceNode` exposes generic mutations.
Check the contract for required fields, supported verbs, filter fields, and response
shapes. POST/PUT/DELETE semantics and authentication retry behavior are unchanged.
The inspected live Sport API 1.3.1 does not define an `active` league field and
rejects `active` as a search selector with HTTP 400. A successful write response
does not prove an unknown field was saved; verify supported fields with a subsequent
read. Live CRUD validation used a unique temporary league and confirmed creation,
title updates, and deletion without modifying existing leagues.

### Trailer API

The [Trailer API Explorer for 112026_r9](https://www.mediagenix.tv/api-j7d2XD7sFqcdWGeS/docs/112026_r9/Content/Mediagenix%20Base/BAPI_1/Trailer%20API/Trailer%20API%20Explorer.htm)
links to the [Trailer OpenAPI 1.5.4 contract](https://www.mediagenix.tv/api-j7d2XD7sFqcdWGeS/explorer/specs/112026_r9/Base/trailer_api.yaml).
Its documented root is `trailer/v1/`, appended to `baseUrl` by default, preserving
deployment prefixes. Override the complete address when necessary:

```kotlin
val api = kurosawa {
    baseUrl = "https://base.example.com/"
    mediagenixAuth("api-user", "password-from-configuration")
    service("trailer", "https://trailers.example.com/custom/trailer/v1/")
}

val trailers = api.trailer.trailers.list("title" to "Preview") {
    limit = 100
    offset = 0
    sort = "-title"
}
val trailer = api.trailer.trailers.get("123")
val campaign = api.trailer.trailerCampaigns.get("campaign-123")
```

Trailer search returns a top-level array; individual trailer and campaign reads
return objects. Search uses the same `filter` expressions and `limit`, `offset`,
and `sort` parameters. POST creates or updates, PUT updates an existing item, and
DELETE deletes it; mutation responses are confirmations, not saved objects.
The campaign collection has no documented GET. Additional query parameters such as
campaign `template` and read `customAttributes` are available through `request()`.

Trailer uses Bearer JWT authentication through `POST <service-root>/login`, with
JSON username/password credentials. The shared login parser accepts both `statusCode`
and Trailer's documented `statuscode` spelling. Sports and Trailer cache separate
tokens and share the parent HTTP client. Explicit service addresses take precedence
over defaults. Per-tenant Spring configuration uses the existing registry:

```yaml
kurosawa:
  tenants:
    mgx:
      target-systems:
        mgx-base:
          address: ${MEDIAGENIX_BASE_URL}
          user: ${MEDIAGENIX_BASE_USER}
          password: ${MEDIAGENIX_BASE_PASSWORD}
          services:
            trailer:
              override-url: ${TRAILER_SERVICE_OVERRIDE_URL:}
```

Use `clients["mgx", "mgx-base"].trailer.trailers.list()` without additional beans.
The contract's nested status/custom-attribute dropdown routes remain dynamically
accessible. `contentValues` explicitly resolves to the exact path `contentvalues`.
`/api` returns YAML and is not exposed as a named JSON resource: the existing engine
parses JSON only. Trailer contract tests use synthetic responses; no live deployment
has been validated.

### Adding an API (contributors)

1. Verify the API contract, including authentication and response shapes.
2. Register its full service address with `service(alias, address)` or Spring `services`.
3. Add a namespace to `navigation/MediagenixApis.kt`.
4. Add a member accessor to `KurosawaClient`.
5. Add focused routing and contract tests and update this documentation.

For a hypothetical contract-confirmed API, the production additions are:

```kotlin
class ExampleApi(resource: ResourceNode) : ApiNamespace(resource) {
    val entries by endpoint()                 // Exact property name: entries.
    val specialEntries by endpoint("special-entries") // Exact wire path override.
}

// Inside KurosawaClient:
val example: ExampleApi get() = ExampleApi(this["example"])

// Inside the existing configuration DSL:
service("example", "https://example.com/business/v1/")
```

`endpoint()` uses Kotlin property delegation (`ReadOnlyProperty`) to navigate using
the property name each time it is accessed. Explicit names preserve casing and
punctuation; no pluralization or case conversion is performed. Keep API declarations
in the shared catalog; no new module, source file per API, dependency, generator,
or build step is needed.

The Kotlin `sports` property now returns the `ResourceNode` subtype `SportsApi`.
Its JVM getter is named `getSportsApi()`; the original `getSports(): ResourceNode`
method remains for previously compiled consumers and Java source compatibility.
Java consumers can use `getSportsApi().getLeagues()` for fluent navigation. The
runtime type and getter metadata of the Kotlin property have changed; code that
reflects on those details should be reviewed. Root object identity is not guaranteed.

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
val sportKind: String? by league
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
val leagues = api.sports.leagues.list(
    "sportKind" to "Football",
    "title" to "Premier League",
) {
    limit = 100
    offset = 0
    sort = "-title"
}
```

Pairs become Sport API equality expressions in one `filter` parameter:
`eq(sportKind,Football);eq(title,Premier League)`. A null filter value becomes `null(field)`.
Field names are dynamic; new names are forwarded, and the server decides whether they
are searchable. Adding an API attribute does not automatically make it filterable.

For the inspected Sports `/leagues` endpoint, supported filter fields are `title`,
`sportKind`, `status`, `ruleSet`, and `subType`. Supported sort fields are `title`,
`sportKind`, `status`, and `ruleSet`; prefix a field with `-` for descending order.
`subType` is filterable but is not a documented sort field. These lists belong to
this endpoint's contract and do not apply automatically to other Sports resources.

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

`api["sports"]` and `api.sports` resolve the same scope. Trailer likewise defaults to
`trailer/v1/`, with an independent session. An unconfigured root alias
fails before HTTP. If `baseUrl` already includes `/sport/v1`, configure the full sports
address explicitly; the SDK does not guess or strip an existing service suffix.
Generic `api.get<Response>(...)` and `api.post<Response, Body>(...)` keep their previous
base URL behavior.

Spring YAML can optionally override complete API roots per tenant/target:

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
              override-url: ${SPORTS_SERVICE_OVERRIDE_URL_MGX:}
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
not unobserved production response shapes or unsupported nested routes. Separate live
validation has covered Sports league creation, title search with pagination, title
updates, and deletion. Full Helios integration and live Trailer validation remain
separate checks.
Trailer tests additionally cover its 26 documented JSON resource operations; login is
tested separately, while the YAML `/api` operation is outside the JSON engine's scope.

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
Full integration with Helios has not yet been verified. Live server validation is
limited to Sports league CRUD and title search; Trailer has not been tested live.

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
├── navigation/            # Namespace delegate and centralized API declarations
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
