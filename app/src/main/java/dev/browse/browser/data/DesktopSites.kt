package dev.browse.browser.data

import org.json.JSONArray
import java.net.URI

/**
 * The sites the user asked to see as the desktop site.
 *
 * Only the "desktop" choice is stored. A host that is absent inherits whatever the tab is
 * already showing, which is the behaviour a tab-wide switch has and the one people expect when
 * they follow a link: turning on the desktop site for `example.com` must not drop back to the
 * mobile layout on `docs.example.com`, but it also must not silently drag every other site into
 * desktop mode. Turning the switch back to mobile forgets the host, so the site starts over from
 * the default.
 *
 * The set is ordered most-recent-first and capped, because it is a list of preferences and not a
 * browsing log: a handful of hosts is what a phone browser actually needs, and a bound keeps the
 * preference file from growing without limit.
 *
 * Everything here is pure so the rules can be pinned by unit tests; [BrowserStore] owns the
 * persistence and [dev.browse.browser.ui.BrowserController] decides when navigation applies a
 * remembered choice.
 */
object DesktopSites {

    /** Hosts remembered at most; the oldest fall off the end. */
    const val MAX_HOSTS = 64

    /**
     * The host of [url], lower-cased without a leading `www.`, or null when there is none.
     *
     * `www.` is stripped because the two names are the same site to everyone but a string
     * comparison, and a memory keyed on the exact spelling would miss every internal link that
     * crosses between them. Non-web schemes have no host worth remembering.
     */
    fun hostOf(url: String?): String? {
        val trimmed = url?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val absolute = if (trimmed.contains("://")) trimmed else "https://$trimmed"
        val uri = runCatching { URI(absolute) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "http" && scheme != "https") return null
        return uri.host
            ?.lowercase()
            ?.trimEnd('.')
            ?.removePrefix("www.")
            ?.takeIf { it.isNotBlank() }
    }

    /** True when [url]'s host is one the user switched to the desktop site. */
    fun isDesktop(hosts: Set<String>, url: String?): Boolean =
        hostOf(url)?.let { hosts.contains(it) } == true

    /**
     * [hosts] with [host]'s choice applied.
     *
     * `desktop = true` moves the host to the front (most recent first); `false` removes it. A
     * null or unparsable host changes nothing, so a page without a host — a start page, a
     * `data:` document — cannot push a real site out of the list.
     */
    fun remember(hosts: Set<String>, host: String?, desktop: Boolean): Set<String> {
        val key = host?.lowercase()?.removePrefix("www.")?.takeIf { it.isNotBlank() } ?: return hosts
        if (desktop) {
            if (hosts.firstOrNull() == key) return hosts
            return (listOf(key) + hosts.filterNot { it == key }).take(MAX_HOSTS).toSet()
        }
        if (!hosts.contains(key)) return hosts
        return hosts.filterNot { it == key }.toSet()
    }

    /** JSON array of hosts, most recent first; also the codec for the other per-host lists. */
    fun encodeHosts(hosts: Set<String>): String {
        val array = JSONArray()
        hosts.forEach { array.put(it) }
        return array.toString()
    }

    /** Reads defensively: a damaged preference costs the memory, never the browser. */
    fun decodeHosts(raw: String?): Set<String> {
        if (raw.isNullOrBlank()) return emptySet()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length())
                .mapNotNull { index -> array.optString(index).takeIf { it.isNotBlank() } }
                .take(MAX_HOSTS)
                .toSet()
        }.getOrDefault(emptySet())
    }
}
