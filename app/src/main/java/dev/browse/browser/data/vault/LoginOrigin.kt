package dev.browse.browser.data.vault

import java.net.URI

/**
 * Where a saved login may be offered.
 *
 * Autofill is the one place where the vault's secrets go back out to a page, so the rule is
 * narrow on purpose: a credential is only usable on the host it was saved for, on that host's
 * subdomains, and never after a downgrade from https to http.
 *
 * Subdomains are matched in one direction only. A login saved for `example.com` may fill
 * `login.example.com` (the common case: the form lives on a subdomain), but a login saved for
 * `login.example.com` does not fill `example.com`, because that widens the credential's scope to
 * every other subdomain a cookie toss could land on.
 *
 * There is no public-suffix check here: without the PSL, `co.uk` would look like a domain. The
 * cost is bounded — an entry whose URL really is a bare public suffix only matches hosts under
 * that suffix, which is a login the user typed in themselves.
 */
object LoginOrigin {

    /** Lower-case host of [url] without a leading "www.", or null when it has none. */
    fun host(url: String): String? = parse(url)?.first

    /** `scheme://host`, the form shown in the fill bar and in dialogs. */
    fun origin(url: String): String? = parse(url)?.let { (host, scheme) -> "$scheme://$host" }

    /**
     * True when [credentialUrl]'s origin is allowed to fill [pageUrl].
     *
     * An empty credential URL never matches: an import row without a site cannot say where it
     * belongs, and guessing "anywhere" is exactly the bug autofill is supposed to avoid.
     */
    fun matches(pageUrl: String, credentialUrl: String): Boolean {
        val page = parse(pageUrl) ?: return false
        val saved = parse(credentialUrl) ?: return false
        if (!hostMatches(page.first, saved.first)) return false
        // Filling a page in the clear with a login saved over TLS would leak it on the wire.
        return page.second == "https" || page.second == saved.second
    }

    /** Same host, or [page] is a subdomain of [saved]. */
    private fun hostMatches(page: String, saved: String): Boolean =
        page == saved || page.endsWith(".$saved")

    private fun parse(url: String): Pair<String, String>? {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return null
        // Imported rows often carry a bare host; assume the safe scheme rather than dropping them.
        val absolute = if (trimmed.contains("://")) trimmed else "https://$trimmed"
        val uri = runCatching { URI(absolute) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "http" && scheme != "https") return null
        val host = uri.host?.lowercase()?.trimEnd('.')?.removePrefix("www.")
        if (host.isNullOrBlank()) return null
        return host to scheme
    }
}
