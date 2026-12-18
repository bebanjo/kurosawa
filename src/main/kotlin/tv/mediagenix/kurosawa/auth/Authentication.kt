package tv.mediagenix.kurosawa.auth

internal sealed interface Authentication {
    data object None : Authentication

    class Mediagenix(val credentials: Credentials) : Authentication

    class Basic(val credentials: Credentials) : Authentication

    class Bearer(
        val credentials: Credentials,
        val tokenProvider: suspend (Credentials) -> String,
    ) : Authentication
}
