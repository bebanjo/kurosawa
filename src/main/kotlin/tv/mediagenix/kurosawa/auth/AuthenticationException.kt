package tv.mediagenix.kurosawa.auth

/** Authentication errors deliberately exclude credentials, tokens and server response bodies. */
public class AuthenticationException(message: String) : RuntimeException(message)
