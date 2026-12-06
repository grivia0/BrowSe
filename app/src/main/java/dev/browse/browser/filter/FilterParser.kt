package dev.browse.browser.filter

/**
 * Parser for ABP/uBO filter syntax, as found in EasyList, EasyPrivacy and uBO's own lists.
 *
 * Deliberately strict: any option whose semantics we cannot honour exactly (redirects,
 * $removeparam, $replace, CSP injection, ...) causes the whole rule to be dropped instead
 * of being half-applied. A filter that blocks the wrong request is much worse than one
 * that is missing.
 */
class FilterParser {

    private var nextId = 0
    private var skipped = 0
    private val network = ArrayList<NetworkRule>(4096)
    private val cosmetic = ArrayList<CosmeticRule>(1024)
    private val cosmeticExceptions = ArrayList<CosmeticException>(16)

    fun parseAll(lines: Sequence<String>): ParsedFilters {
        for (line in lines) parseLine(line)
        return ParsedFilters(network, cosmetic, skipped, cosmeticExceptions)
    }

    fun parseLine(raw: String) {
        val line = raw.trim()
        if (line.length < 3 || line.length > MAX_LINE_LENGTH) return
        val first = line[0]
        if (first == '!' || first == '[') return // comment / metadata
        if (line.startsWith("!#")) return

        // '#' only appears in cosmetic syntax; anything else that contains one is not a
        // URL pattern we could match, so it is counted as skipped instead of becoming a
        // rule that can never fire.
        val cosmeticAt = line.indexOf('#')
        if (cosmeticAt >= 0) {
            if (!parseCosmetic(line, cosmeticAt)) skipped++
            return
        }
        parseNetwork(line)
    }

    /** Returns true when [line] was cosmetic syntax (including the ones we skip). */
    private fun parseCosmetic(line: String, hash: Int): Boolean {
        val selectorStart: Int
        val exception: Boolean
        when {
            line.startsWith("#@?#", hash) -> return true
            line.startsWith("#?#", hash) -> return true
            line.startsWith("#@#", hash) -> {
                exception = true
                selectorStart = hash + 3
            }
            line.startsWith("##", hash) -> {
                exception = false
                selectorStart = hash + 2
            }
            else -> return false
        }

        val selector = line.substring(selectorStart).trim()
        if (selector.isEmpty() || selector.length > MAX_SELECTOR_LENGTH) return true
        // Scriptlets, HTML filters and procedural selectors need uBO's runtime; injecting
        // their raw text as CSS would do nothing at best.
        if (isUnsupportedSelector(selector)) return true

        val prefix = line.substring(0, hash)
        val include = ArrayList<String>(2)
        val exclude = ArrayList<String>(2)
        if (prefix.isNotEmpty()) {
            for (part in prefix.split(',')) {
                val entry = part.trim()
                if (entry.isEmpty() || entry == "*") continue
                if (entry.startsWith('~')) {
                    val domain = entry.substring(1).trim().lowercase()
                    if (domain.isNotEmpty() && domain.indexOf('*') < 0) exclude.add(domain)
                } else {
                    val domain = entry.lowercase()
                    // uBO entity syntax (`example.*`) is not supported.
                    if (domain.indexOf('*') >= 0) return true
                    include.add(domain)
                }
            }
        }

        cosmetic.add(
            CosmeticRule(
                selector = selector,
                exception = exception,
                domains = include.toTypedArray(),
                excludeDomains = exclude.toTypedArray(),
            )
        )
        return true
    }

    private fun parseNetwork(line: String) {
        var body = line
        var exception = false
        if (body.startsWith("@@")) {
            exception = true
            body = body.substring(2)
        }
        if (body.isEmpty()) {
            skipped++
            return
        }

        val optionsAt = findOptionsStart(body)
        val patternPart = if (optionsAt >= 0) body.substring(0, optionsAt) else body
        val optionPart = if (optionsAt >= 0) body.substring(optionsAt + 1) else ""
        if (patternPart.isEmpty()) {
            skipped++
            return
        }

        var hostnameAnchored = false
        var leftAnchored = false
        var endAnchored = false
        var pattern = patternPart
        if (pattern.startsWith("||")) {
            hostnameAnchored = true
            pattern = pattern.substring(2)
        } else if (pattern.startsWith('|')) {
            leftAnchored = true
            pattern = pattern.substring(1)
        }
        if (pattern.length > 1 && pattern.endsWith('|')) {
            endAnchored = true
            pattern = pattern.dropLast(1)
        }
        if (pattern.isEmpty()) {
            skipped++
            return
        }

        var matchCase = false
        var important = false
        var party = Party.ANY
        var required = 0
        var excluded = 0
        var hideGeneric = false
        var hideSpecific = false
        val includeDomains = ArrayList<String>(2)
        val excludeDomains = ArrayList<String>(2)

        if (optionPart.isNotEmpty()) {
            for (tokenRaw in optionPart.split(',')) {
                val token = tokenRaw.trim()
                if (token.isEmpty()) continue
                val negated = token.startsWith('~')
                val name = if (negated) token.substring(1) else token
                val eq = name.indexOf('=')
                val key = (if (eq >= 0) name.substring(0, eq) else name).lowercase()
                val value = if (eq >= 0) name.substring(eq + 1) else ""
                when (key) {
                    "important" -> if (!negated) important = true
                    "match-case" -> if (!negated) matchCase = true
                    "third-party", "3p" -> party = if (negated) Party.FIRST else Party.THIRD
                    "first-party", "1p" -> party = if (negated) Party.THIRD else Party.FIRST
                    "all" -> required = ResourceType.ALL_BITS
                    "domain", "from" -> parseDomainList(value, includeDomains, excludeDomains)
                    "generichide", "ghide" -> if (!negated) hideGeneric = true
                    "elemhide", "ehide" -> if (!negated) {
                        hideGeneric = true
                        hideSpecific = true
                    }
                    "specifichide", "shide" -> if (!negated) hideSpecific = true
                    else -> {
                        val type = TYPE_ALIASES[key]
                        if (type != null) {
                            if (negated) {
                                excluded = excluded or type.bit
                            } else {
                                required = required or type.bit
                            }
                        } else {
                            // Unsupported ($redirect, $removeparam, $replace, $csp, ...)
                            // or unknown: drop the rule rather than half-apply it.
                            skipped++
                            return
                        }
                    }
                }
            }
        }
        // An exception that only narrows element hiding is not a network rule at all: filed as
        // one it would leave the generic CSS in place, which is the failure these rules exist to
        // prevent (see [CosmeticException]).
        if (exception && (hideGeneric || hideSpecific)) {
            val scope = if (includeDomains.isNotEmpty()) {
                includeDomains.toTypedArray()
            } else {
                hostnameScope(pattern, hostnameAnchored)
            }
            if (scope.isNotEmpty()) {
                cosmeticExceptions.add(CosmeticException(scope, hideGeneric, hideSpecific))
                return
            }
        }
        if (required == 0) required = ResourceType.DEFAULT_BITS

        var regex: Regex? = null
        val isRegexLiteral = !hostnameAnchored && !leftAnchored && pattern.length > 2 &&
            pattern.startsWith('/') && pattern.endsWith('/')
        if (isRegexLiteral) {
            val expression = pattern.substring(1, pattern.length - 1)
            regex = runCatching {
                Regex(expression, if (matchCase) emptySet() else setOf(RegexOption.IGNORE_CASE))
            }.getOrNull()
            if (regex == null) {
                skipped++
                return
            }
        } else if (!matchCase) {
            pattern = pattern.lowercase()
        }

        network.add(
            NetworkRule(
                id = nextId++,
                pattern = pattern,
                exception = exception,
                important = important,
                hostnameAnchored = hostnameAnchored,
                leftAnchored = leftAnchored,
                endAnchored = endAnchored,
                matchCase = matchCase,
                regex = regex,
                includeDomains = includeDomains.toTypedArray(),
                excludeDomains = excludeDomains.toTypedArray(),
                party = party,
                types = required,
                excludedTypes = excluded,
                token = if (regex == null) FilterPattern.indexToken(pattern) else null,
            )
        )
    }

    /**
     * The domain an element-hiding exception applies to when it names one directly
     * (`@@||example.com^$generichide`), or an empty array when the pattern is not a plain host.
     *
     * A pattern with a path, a wildcard or a port cannot be turned into a domain scope; the rule
     * then falls through to the network side instead of being guessed at.
     */
    private fun hostnameScope(pattern: String, hostnameAnchored: Boolean): Array<String> {
        if (!hostnameAnchored) return NetworkRule.EMPTY_DOMAINS
        // `||example.com^` — the `^` is the rule's separator, not part of the host.
        val host = pattern.substringBefore('^').lowercase()
        if (host.isEmpty() || host.length > 253 || host.indexOf('.') < 0) {
            return NetworkRule.EMPTY_DOMAINS
        }
        for (c in host) {
            val allowed = c.isLetterOrDigit() || c == '.' || c == '-' || c == '_'
            if (!allowed) return NetworkRule.EMPTY_DOMAINS
        }
        return arrayOf(host)
    }

    private fun parseDomainList(
        value: String,
        include: MutableList<String>,
        exclude: MutableList<String>,
    ) {
        for (part in value.split('|')) {
            val entry = part.trim()
            if (entry.isEmpty()) continue
            if (entry.startsWith('~')) {
                val domain = entry.substring(1).lowercase()
                if (domain.isNotEmpty()) exclude.add(domain)
            } else {
                include.add(entry.lowercase())
            }
        }
    }

    /**
     * Returns the index of the `$` that starts the option list, or -1.
     *
     * A `$` inside a URL pattern (query strings, regex bodies) is followed by characters
     * that cannot appear in an option list, so it is left alone.
     */
    private fun findOptionsStart(body: String): Int {
        var index = body.indexOf('$')
        while (index >= 0 && index < body.length - 1) {
            if (looksLikeOptions(body.substring(index + 1))) return index
            index = body.indexOf('$', index + 1)
        }
        return -1
    }

    private fun looksLikeOptions(text: String): Boolean {
        val first = text[0]
        if (!(first.isLetter() || first == '~')) return false
        for (c in text) {
            val allowed = c.isLetterOrDigit() || c == '~' || c == '=' || c == ',' ||
                c == '|' || c == '_' || c == '-' || c == '.' || c == ':' || c == '/'
            if (!allowed) return false
        }
        return true
    }

    /**
     * True for selectors that only work inside uBO's extended engine (scriptlets, HTML
     * filters, procedural lookups and action operators). Their text is not valid CSS, so
     * keeping them would ship rules that can never match.
     */
    private fun isUnsupportedSelector(selector: String): Boolean {
        if (selector.startsWith("+js(") || selector.startsWith('^')) return true
        if (selector.any { it == '{' || it == '}' }) return true
        for (marker in UNSUPPORTED_SELECTOR_MARKERS) {
            if (selector.contains(marker)) return true
        }
        return false
    }

    private companion object {
        const val MAX_LINE_LENGTH = 4096
        const val MAX_SELECTOR_LENGTH = 512

        val UNSUPPORTED_SELECTOR_MARKERS: Array<String> = arrayOf(
            ":has-text(", ":-abp-contains(", ":-abp-has(", ":xpath(", ":style(",
            ":remove(", ":watch-attr(", ":matches-css(", ":matches-attr(", ":matches-path(",
            ":matches-prop(", ":min-text-length(", ":upward(", ":nth-ancestor(", ":others(",
            ":if(", ":if-not(",
        )

        val TYPE_ALIASES: Map<String, ResourceType> = buildMap {
            put("document", ResourceType.DOCUMENT)
            put("doc", ResourceType.DOCUMENT)
            put("subdocument", ResourceType.SUBDOCUMENT)
            put("frame", ResourceType.SUBDOCUMENT)
            put("script", ResourceType.SCRIPT)
            put("image", ResourceType.IMAGE)
            put("stylesheet", ResourceType.STYLESHEET)
            put("css", ResourceType.STYLESHEET)
            put("font", ResourceType.FONT)
            put("media", ResourceType.MEDIA)
            put("mp4", ResourceType.MEDIA)
            put("xmlhttprequest", ResourceType.XHR)
            put("xhr", ResourceType.XHR)
            put("websocket", ResourceType.WEBSOCKET)
            put("ping", ResourceType.PING)
            put("beacon", ResourceType.PING)
            put("object", ResourceType.OBJECT)
            put("object-subrequest", ResourceType.OBJECT)
            put("other", ResourceType.OTHER)
            put("popup", ResourceType.POPUP)
        }
    }
}


