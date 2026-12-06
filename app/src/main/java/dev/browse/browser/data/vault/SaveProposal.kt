package dev.browse.browser.data.vault

/**
 * A login the page just submitted, offered for saving.
 *
 * `origin` is `scheme://host` and is what gets written to the credential, so the login fills the
 * same site later; `host` is only the label the bar shows.
 */
data class SaveProposal(
    val host: String,
    val origin: String,
    val username: String,
    val password: String,
    /** True when the vault already holds this site and username under a different password. */
    val updating: Boolean,
)

/**
 * Decides whether a submitted login is worth asking about.
 *
 * The page reports the pair; this object decides. Keeping the decision here rather than in the
 * controller means it can be unit-tested, and it means the rule is one place instead of three:
 *
 *  - the prompt is opt-in, and off unless the user turned it on;
 *  - only `https` submissions are stored — a password typed into a page in the clear is already
 *    exposed, and keeping it would make BrowSe the place it leaked from;
 *  - nothing is offered for a login the vault already has with the same password, which is what
 *    stops a fill-then-submit from prompting on every sign-in;
 *  - a host the user said "never" to is not asked about again;
 *  - a submission with no password is not a login at all (some sites submit the username field
 *    alone on the way to the password step).
 *
 * A page can call the bridge with anything it likes, so this is a filter, not a trust boundary:
 * the user still has to read the bar and tap Save.
 */
object SaveProposalRules {

    fun decide(
        pageUrl: String?,
        username: String?,
        password: String?,
        enabled: Boolean,
        existing: List<Credential>,
        declinedHosts: Set<String>,
    ): SaveProposal? {
        if (!enabled) return null
        val user = username?.trim().orEmpty()
        val secret = password.orEmpty()
        if (secret.isBlank()) return null
        val url = pageUrl?.trim().orEmpty()
        val host = LoginOrigin.host(url) ?: return null
        val origin = LoginOrigin.origin(url) ?: return null
        // LoginOrigin.origin keeps the scheme, so this is the check for a cleartext submission.
        if (!origin.startsWith("https://")) return null
        if (declinedHosts.contains(host)) return null
        val onThisSite = existing.filter { it.isUsable && LoginOrigin.matches(url, it.url) }
        if (onThisSite.any { it.username == user && it.password == secret }) return null
        return SaveProposal(
            host = host,
            origin = origin,
            username = user,
            password = secret,
            updating = onThisSite.any { it.username == user },
        )
    }
}
