package dev.browse.browser.filter

import java.net.URI

/**
 * Small URL helpers shared by the filter engine. They never throw: a malformed URL must
 * not disable filtering for a page.
 */
object UrlParts {

    /** Scheme without the colon, lowercased, or "" for scheme-relative input. */
    fun scheme(url: String): String {
        val colon = url.indexOf(':')
        if (colon <= 0) return ""
        for (i in 0 until colon) {
            val c = url[i]
            val ok = c.isLetter() || (i > 0 && (c.isDigit() || c == '+' || c == '.' || c == '-'))
            if (!ok) return ""
        }
        return url.substring(0, colon).lowercase()
    }

    /** `https://user@Host.com:443/a` -> `host.com`. Empty when there is no authority. */
    fun host(url: String): String {
        val range = hostRange(url) ?: return ""
        return url.substring(range.first, range.last + 1).lowercase().trimEnd('.')
    }

    /** Range of the host inside [url], with userinfo and port stripped. */
    fun hostRange(url: String): IntRange? {
        val schemeEnd = url.indexOf("://")
        if (schemeEnd < 0) return null
        var hostStart = schemeEnd + 3
        var end = hostStart
        while (end < url.length && url[end] != '/' && url[end] != '?' && url[end] != '#') end++
        if (end <= hostStart) return null

        val at = url.indexOf('@', hostStart)
        if (at in hostStart until end) hostStart = at + 1
        val colon = url.indexOf(':', hostStart)
        if (colon in hostStart until end) end = colon
        return if (end > hostStart) hostStart until end else null
    }

    /**
     * Registrable-ish domain used for the first/third-party test: the last two labels.
     *
     * A real public-suffix list would also collapse `example.co.uk`; without one, a
     * request from `a.example.co.uk` to `b.example.co.uk` counts as third-party. That
     * errs towards blocking, so `$third-party` rules stay slightly over-broad - the same
     * trade-off EasyList's own `$domain=` scoping is designed to tolerate.
     */
    fun baseDomain(host: String): String {
        val trimmed = host.trimEnd('.')
        val lastDot = trimmed.lastIndexOf('.')
        if (lastDot <= 0) return trimmed
        val secondDot = trimmed.lastIndexOf('.', lastDot - 1)
        return if (secondDot < 0) trimmed else trimmed.substring(secondDot + 1)
    }

    fun isThirdParty(requestHost: String, documentHost: String): Boolean {
        if (requestHost.isBlank() || documentHost.isBlank()) return false
        return baseDomain(requestHost) != baseDomain(documentHost)
    }

    /** True when [host] is [domain] or one of its subdomains. */
    fun hostMatchesDomain(host: String, domain: String): Boolean {
        if (domain.isEmpty()) return false
        if (host == domain) return true
        if (!host.endsWith(domain)) return false
        val boundary = host.length - domain.length - 1
        return boundary >= 0 && host[boundary] == '.'
    }

    /** Uses [URI] when it can parse the URL, otherwise trusts [hostRange]. */
    fun parsedHost(url: String): String = runCatching {
        URI(url).host?.lowercase()?.trimEnd('.').orEmpty()
    }.getOrDefault(host(url))
}
