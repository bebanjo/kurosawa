package tv.mediagenix.kurosawa.auth

/** Credentials are deliberately excluded from toString(). */
public class Credentials(public val username: String, public val password: String) {
    init {
        require(username.isNotBlank()) { "Username must not be blank" }
        require(password.isNotEmpty()) { "Password must not be empty" }
    }

    override fun toString(): String = "Credentials([REDACTED])"
}
