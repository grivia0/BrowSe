package dev.browse.browser.filter

import java.util.LinkedHashMap

/**
 * Immutable, thread-safe verdict engine built once from one or more filter lists.
 *
 * Lookup is uBO's token-bucket design: every rule is filed under one long literal that
 * must occur in any URL it matches, so a request only verifies the handful of rules whose
 * token appears in it. Rules without such a token (regexes, very short patterns) live in
 * a generic bucket that is always verified - that bucket stays small because the tokenizer
 * rejects few real EasyList rules.
 *
 * Exceptions beat blocks, except for `$important` blocks, matching uBO semantics.
 */
class FilterEngine private constructor(
    private val tokenIndex: Map<String, Array<NetworkRule>>,
    private val genericRules: Array<NetworkRule>,
    private val cosmetic: CosmeticIndex,
    val networkRuleCount: Int,
    val cosmeticSelectorCount: Int,
) {

    /**
     * @param url request URL, absolute
     * @param documentUrl top-level page URL, used for `$domain=` and party checks
     * @param isForMainFrame from [android.webkit.WebResourceRequest]
     * @param accept the request's Accept header, when the client exposes it
     */
    fun shouldBlock(
        url: String,
        documentUrl: String?,
        isForMainFrame: Boolean,
        accept: String? = null,
    ): Boolean {
        val lower = url.lowercase()
        val hostRange = UrlParts.hostRange(lower) ?: return false
        val host = lower.substring(hostRange.first, hostRange.last + 1)
        val documentHost = if (documentUrl.isNullOrBlank()) "" else UrlParts.host(documentUrl)
        val type = ResourceType.infer(lower, isForMainFrame, accept)

        var blocked = false
        var exception = false
        var important = false

        for (token in FilterPattern.tokenize(lower)) {
            val bucket = tokenIndex[token] ?: continue
            for (rule in bucket) {
                if (!rule.matches(lower, url, host, hostRange.first, documentHost, type)) continue
                if (rule.exception) {
                    exception = true
                } else if (rule.important) {
                    important = true
                } else {
                    blocked = true
                }
            }
        }
        if (!important) {
            for (rule in genericRules) {
                if (!rule.matches(lower, url, host, hostRange.first, documentHost, type)) continue
                if (rule.exception) {
                    exception = true
                } else if (rule.important) {
                    important = true
                } else {
                    blocked = true
                }
            }
        }

        return important || (blocked && !exception)
    }

    /** Element-hiding CSS for [pageUrl]; "" when nothing applies. */
    fun cosmeticCss(pageUrl: String): String = cosmetic.cssFor(UrlParts.host(pageUrl))

    companion object {
        /** Upper bounds that keep per-page CSS injection predictable on low-end phones. */
        private const val MAX_GENERIC_SELECTORS = 15_000
        private const val MAX_TOTAL_SELECTORS = 20_000

        fun build(lists: List<ParsedFilters>): FilterEngine {
            val network = ArrayList<NetworkRule>()
            val cosmeticRules = ArrayList<CosmeticRule>()
            val cosmeticExceptions = ArrayList<CosmeticException>()
            for (list in lists) {
                network.addAll(list.network)
                cosmeticRules.addAll(list.cosmetic)
                cosmeticExceptions.addAll(list.cosmeticExceptions)
            }

            val byToken = HashMap<String, MutableList<NetworkRule>>(network.size)
            val generic = ArrayList<NetworkRule>()
            for (rule in network) {
                val token = rule.token
                if (token == null) {
                    generic.add(rule)
                } else {
                    byToken.getOrPut(token) { ArrayList(2) }.add(rule)
                }
            }

            val tokenIndex = HashMap<String, Array<NetworkRule>>(byToken.size)
            for ((token, rules) in byToken) tokenIndex[token] = rules.toTypedArray()

            return FilterEngine(
                tokenIndex = tokenIndex,
                genericRules = generic.toTypedArray(),
                cosmetic = CosmeticIndex.build(
                    rules = cosmeticRules,
                    exceptions = cosmeticExceptions,
                    maxGenericSelectors = MAX_GENERIC_SELECTORS,
                    maxTotalSelectors = MAX_TOTAL_SELECTORS,
                ),
                networkRuleCount = network.size,
                cosmeticSelectorCount = cosmeticRules.size,
            )
        }
    }
}

/**
 * Element-hiding rules, pre-indexed by domain.
 *
 * Generic selectors apply to every page and EasyList has several thousand of them, so
 * they are kept as one shared array. Domain rules are evaluated once per host and the
 * resulting stylesheet is cached, which keeps element hiding off the per-request path.
 *
 * The site's own say-so comes first: a `@@||host^$generichide` (or `$elemhide`,
 * `$specifichide`) exception removes the generic set, the domain set, or both for that host — see
 * [CosmeticException]. Cheaper than it sounds, because it is still one lookup per host and the
 * answer is cached with the stylesheet it produced.
 */
internal class CosmeticIndex private constructor(
    private val genericSelectors: Array<String>,
    private val domainRules: Array<CosmeticRule>,
    private val negatedGeneric: Array<CosmeticRule>,
    private val exceptions: Array<CosmeticException>,
    private val maxTotalSelectors: Int,
) {

    private val cache = object : LinkedHashMap<String, String>(CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean =
            size > CACHE_SIZE
    }

    fun cssFor(host: String): String {
        if (host.isEmpty()) return ""
        cache[host]?.let { return it }

        var includeGeneric = true
        var includeSpecific = true
        for (exception in exceptions) {
            if (exception.domains.none { UrlParts.hostMatchesDomain(host, it) }) continue
            if (exception.generic) includeGeneric = false
            if (exception.specific) includeSpecific = false
        }
        if (!includeGeneric && !includeSpecific) {
            cache[host] = ""
            return ""
        }

        val selectors = LinkedHashSet<String>(genericSelectors.size + domainRules.size.coerceAtMost(256))
        if (includeGeneric) {
            for (selector in genericSelectors) selectors.add(selector)
            for (rule in negatedGeneric) {
                if (rule.excludeDomains.any { UrlParts.hostMatchesDomain(host, it) }) continue
                apply(selectors, rule)
            }
        }
        if (includeSpecific) {
            for (rule in domainRules) {
                if (rule.domains.none { UrlParts.hostMatchesDomain(host, it) }) continue
                if (rule.excludeDomains.any { UrlParts.hostMatchesDomain(host, it) }) continue
                apply(selectors, rule)
            }
        }

        val css = buildCss(selectors)
        cache[host] = css
        return css
    }

    private fun apply(selectors: MutableSet<String>, rule: CosmeticRule) {
        if (rule.exception) {
            selectors.remove(rule.selector)
        } else if (selectors.size < maxTotalSelectors) {
            selectors.add(rule.selector)
        }
    }

    private fun buildCss(selectors: Set<String>): String {
        if (selectors.isEmpty()) return ""
        val builder = StringBuilder(selectors.size * 32)
        for (selector in selectors) {
            builder.append(selector).append(HIDE_DECLARATION)
        }
        return builder.toString()
    }

    companion object {
        private const val CACHE_SIZE = 32
        private const val HIDE_DECLARATION = "{display:none!important}\n"

        fun build(
            rules: List<CosmeticRule>,
            exceptions: List<CosmeticException>,
            maxGenericSelectors: Int,
            maxTotalSelectors: Int,
        ): CosmeticIndex {
            val generic = LinkedHashSet<String>(4096)
            val genericExceptions = HashSet<String>(64)
            val domainRules = ArrayList<CosmeticRule>(1024)
            val negatedGeneric = ArrayList<CosmeticRule>(64)

            for (rule in rules) {
                when {
                    rule.domains.isNotEmpty() -> domainRules.add(rule)
                    rule.excludeDomains.isNotEmpty() -> negatedGeneric.add(rule)
                    rule.exception -> genericExceptions.add(rule.selector)
                    generic.size < maxGenericSelectors -> generic.add(rule.selector)
                }
            }
            if (genericExceptions.isNotEmpty()) generic.removeAll(genericExceptions)

            return CosmeticIndex(
                genericSelectors = generic.toTypedArray(),
                domainRules = domainRules.toTypedArray(),
                negatedGeneric = negatedGeneric.toTypedArray(),
                exceptions = exceptions.toTypedArray(),
                maxTotalSelectors = maxTotalSelectors,
            )
        }
    }
}
