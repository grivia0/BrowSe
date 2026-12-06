package dev.browse.browser.filter

/** First- vs third-party, as requested by a filter's `$third-party` / `$first-party`. */
enum class Party { ANY, FIRST, THIRD }

/**
 * One compiled network filter.
 *
 * Immutable and shared across requests; the id is only used by [FilterEngine] to skip a
 * rule that several URL tokens point at (a rule can only be evaluated once per request).
 */
class NetworkRule(
    val id: Int,
    /** Pattern with `||`, leading `|` and trailing `|` removed. Lowercase unless [matchCase]. */
    val pattern: String,
    val exception: Boolean = false,
    val important: Boolean = false,
    val hostnameAnchored: Boolean = false,
    val leftAnchored: Boolean = false,
    val endAnchored: Boolean = false,
    val matchCase: Boolean = false,
    /** Set for `/regex/` rules; [pattern] then holds the expression body. */
    val regex: Regex? = null,
    val includeDomains: Array<String> = EMPTY_DOMAINS,
    val excludeDomains: Array<String> = EMPTY_DOMAINS,
    val party: Party = Party.ANY,
    /** Required resource-type bits. [ResourceType.DEFAULT_BITS] when `$` types absent. */
    val types: Int = ResourceType.DEFAULT_BITS,
    val excludedTypes: Int = 0,
    /** Index key: a literal run that must occur in a matching URL. */
    val token: String? = null,
) {
    private val hasWildcard: Boolean = regex == null && FilterPattern.hasWildcard(pattern)

    /**
     * True when this rule matches a subresource request.
     *
     * @param url lowercase URL, except when [matchCase]
     * @param rawUrl original URL, used by `$match-case` rules
     * @param host lowercase host of [url]
     * @param hostStart index where [host] begins in [url]
     * @param documentHost host of the top-level page, "" when unknown
     */
    fun matches(
        url: String,
        rawUrl: String,
        host: String,
        hostStart: Int,
        documentHost: String,
        type: ResourceType,
    ): Boolean {
        if (!typeAllowed(type)) return false
        if (!domainAllowed(documentHost)) return false
        if (!partyAllowed(host, documentHost)) return false

        if (regex != null) {
            return regex.containsMatchIn(if (matchCase) rawUrl else url)
        }

        val text = if (matchCase) rawUrl else url

        if (hostnameAnchored) {
            if (hostStart < 0 || host.isEmpty()) return false
            var index = hostStart
            val hostEnd = hostStart + host.length
            while (index <= hostEnd) {
                if (FilterPattern.matchAt(pattern, text, index, endAnchored)) return true
                val dot = host.indexOf('.', index - hostStart)
                if (dot < 0) break
                index = hostStart + dot + 1
            }
            return false
        }

        if (leftAnchored) return FilterPattern.matchAt(pattern, text, 0, endAnchored)

        if (!hasWildcard) {
            var index = text.indexOf(pattern)
            while (index >= 0) {
                if (!endAnchored || index + pattern.length == text.length) return true
                index = text.indexOf(pattern, index + 1)
            }
            return false
        }

        return FilterPattern.matchAnywhere(pattern, text, endAnchored)
    }

    private fun typeAllowed(type: ResourceType): Boolean {
        if (excludedTypes and type.bit != 0) return false
        if (types and type.bit != 0) return true
        // WebView never reports XHR/fetch separately: let `$xhr` rules apply when the
        // request could not be classified at all.
        return type == ResourceType.OTHER && types and ResourceType.XHR.bit != 0
    }

    private fun domainAllowed(documentHost: String): Boolean {
        if (includeDomains.isNotEmpty()) {
            if (documentHost.isEmpty()) return false
            if (includeDomains.none { UrlParts.hostMatchesDomain(documentHost, it) }) return false
        }
        if (excludeDomains.isNotEmpty() && documentHost.isNotEmpty()) {
            if (excludeDomains.any { UrlParts.hostMatchesDomain(documentHost, it) }) return false
        }
        return true
    }

    private fun partyAllowed(host: String, documentHost: String): Boolean {
        if (party == Party.ANY) return true
        if (host.isEmpty() || documentHost.isEmpty()) return true
        val third = UrlParts.isThirdParty(host, documentHost)
        return if (party == Party.THIRD) third else !third
    }

    override fun toString(): String = buildString {
        if (exception) append("@@")
        if (hostnameAnchored) append("||") else if (leftAnchored) append('|')
        append(pattern)
        if (endAnchored) append('|')
        append(" [" + types + "/" + excludedTypes + "]")
        if (important) append(" important")
        if (includeDomains.isNotEmpty()) append(" dom=" + includeDomains.joinToString("|"))
        if (excludeDomains.isNotEmpty()) append(" excl=" + excludeDomains.joinToString("|"))
    }

    companion object {
        val EMPTY_DOMAINS = emptyArray<String>()
    }
}

/** An element-hiding rule (`##selector`) or its exception (`#@#selector`). */
class CosmeticRule(
    val selector: String,
    val exception: Boolean,
    val domains: Array<String> = NetworkRule.EMPTY_DOMAINS,
    val excludeDomains: Array<String> = NetworkRule.EMPTY_DOMAINS,
)

/**
 * "No element hiding on this site": `@@||example.com^$generichide` and friends.
 *
 * These are exception rules whose *effect* is cosmetic rather than network, and ignoring them is
 * not a harmless simplification — it is how a blocker breaks a site. EasyList carries hundreds of
 * them, including `@@||www.youtube.com^$generichide`, precisely because generic selectors
 * (`.ad-slot`, `.overlay`, `.promo`, …) do sometimes match a site's own chrome. Without this
 * switch, up to 15,000 generic `display:none!important` rules land on every page: the page dims
 * its own background for a menu, and the menu itself is hidden by us.
 *
 * The three modes are uBO's, and they are cumulative:
 *
 *  - `elemhide` / `ehide` — no element hiding at all on these domains;
 *  - `generichide` / `ghide` — generic selectors off, the site's own `domain##selector` rules on;
 *  - `specifichide` / `shide` — the reverse.
 */
class CosmeticException(
    val domains: Array<String>,
    val generic: Boolean,
    val specific: Boolean,
)

/** Everything one filter list contributes. */
class ParsedFilters(
    val network: List<NetworkRule>,
    val cosmetic: List<CosmeticRule>,
    val skipped: Int,
    /** `$generichide`-style exceptions; see [CosmeticException]. */
    val cosmeticExceptions: List<CosmeticException> = emptyList(),
)
