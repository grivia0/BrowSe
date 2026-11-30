package dev.browse.browser.filter

/**
 * ABP pattern matching, without regular expressions.
 *
 * EasyList has ~68k network rules; compiling one `Regex` per rule would cost hundreds of
 * megabytes. The engine instead indexes rules by a literal token, then verifies the few
 * candidates with this matcher:
 *
 *  - `*`  matches any run of characters (including none)
 *  - `^`  matches one separator character (ABP's definition) or the end of the URL
 *  - `|`  anchors were stripped by the parser and passed in as flags
 *  - `||` anchoring is handled by [NetworkRule], which calls [matchAt] at each hostname
 *    label boundary instead of at every URL offset.
 */
object FilterPattern {

    /** Characters that are NOT separators in ABP's `^` semantics. */
    fun isSeparator(c: Char): Boolean =
        !(c.isLetterOrDigit() || c == '_' || c == '-' || c == '.' || c == '%')

    fun hasWildcard(pattern: String): Boolean =
        pattern.indexOf('*') >= 0 || pattern.indexOf('^') >= 0

    /**
     * Matches [pattern] against [text] starting exactly at [start].
     *
     * When [endAnchored] is false the pattern only has to match a prefix of the text
     * from [start]; the rest of the URL may follow. When true the match must reach the
     * end of the text.
     */
    fun matchAt(pattern: String, text: String, start: Int, endAnchored: Boolean): Boolean {
        val plen = pattern.length
        val tlen = text.length
        if (start > tlen) return false
        var pi = 0
        var ti = start
        var starPi = -1
        var starTi = -1

        while (true) {
            // A run of '*' can consume anything, so remember the last backtrack point.
            while (pi < plen && pattern[pi] == '*') {
                starPi = pi
                starTi = ti
                pi++
            }
            if (pi == plen) return !endAnchored || ti == tlen
            if (ti == tlen) {
                // Only '^' (zero-width at the end of the URL) may remain.
                var q = pi
                while (q < plen && (pattern[q] == '^' || pattern[q] == '*')) q++
                if (q == plen) return !endAnchored || ti == tlen
                if (starPi >= 0 && starTi < tlen) {
                    pi = starPi + 1
                    ti = ++starTi
                    continue
                }
                return false
            }
            val pc = pattern[pi]
            if (pc == '^') {
                if (isSeparator(text[ti])) {
                    pi++
                    ti++
                    continue
                }
            } else if (pc == text[ti]) {
                pi++
                ti++
                continue
            }
            if (starPi >= 0 && starTi < tlen) {
                pi = starPi + 1
                ti = ++starTi
                continue
            }
            return false
        }
    }

    /**
     * Unanchored search: the pattern may start anywhere in [text].
     *
     * The literal prefix before the first wildcard is used to find candidate offsets,
     * exactly as uBO's own matcher does, so most lookups stay a single `indexOf`.
     */
    fun matchAnywhere(pattern: String, text: String, endAnchored: Boolean): Boolean {
        if (pattern.isEmpty()) return !endAnchored || text.isEmpty()

        val firstWildcard = firstWildcardIndex(pattern)
        if (firstWildcard < 0) {
            var index = text.indexOf(pattern)
            while (index >= 0) {
                if (!endAnchored || index + pattern.length == text.length) return true
                index = text.indexOf(pattern, index + 1)
            }
            return false
        }

        val prefix = pattern.substring(0, firstWildcard)
        if (prefix.isEmpty()) {
            // Pathological patterns like `*ad*` are rare; bound the work per request.
            val limit = minOf(text.length, MAX_UNTETHERED_STARTS)
            for (offset in 0..limit) {
                if (matchAt(pattern, text, offset, endAnchored)) return true
            }
            return false
        }

        var index = text.indexOf(prefix)
        while (index >= 0) {
            if (matchAt(pattern, text, index, endAnchored)) return true
            index = text.indexOf(prefix, index + 1)
        }
        return false
    }

    private fun firstWildcardIndex(pattern: String): Int {
        for (i in pattern.indices) {
            val c = pattern[i]
            if (c == '*' || c == '^') return i
        }
        return -1
    }

    /**
     * Longest alphanumeric run in [pattern] that can be used as an index key.
     *
     * A run touching a wildcard cannot be relied on to appear verbatim in the URL
     * (`||exam*ple.com` may split "example" across the star), so only runs bounded by
     * literal separators qualify. Returns null when nothing qualifies; such rules go to
     * the "generic" bucket that is verified for every request.
     */
    fun indexToken(pattern: String): String? {
        var best: String? = null
        var runStart = -1
        for (i in 0..pattern.length) {
            val c = if (i < pattern.length) pattern[i] else '\u0000'
            if (i < pattern.length && c.isLetterOrDigit()) {
                if (runStart < 0) runStart = i
                continue
            }
            if (runStart >= 0) {
                val prev = if (runStart > 0) pattern[runStart - 1] else '\u0000'
                val bounded = prev != '*' && prev != '^' && c != '*' && c != '^'
                if (bounded && i - runStart >= MIN_TOKEN_LENGTH) {
                    if (best == null || i - runStart > best.length) {
                        best = pattern.substring(runStart, i)
                    }
                }
                runStart = -1
            }
        }
        return best
    }

    /** Splits a URL into lowercase alphanumeric runs for index lookups. */
    fun tokenize(url: String): List<String> {
        val tokens = ArrayList<String>(16)
        var start = -1
        for (i in url.indices) {
            if (url[i].isLetterOrDigit()) {
                if (start < 0) start = i
            } else if (start >= 0) {
                if (i - start >= MIN_TOKEN_LENGTH) tokens.add(url.substring(start, i))
                start = -1
            }
        }
        if (start >= 0 && url.length - start >= MIN_TOKEN_LENGTH) {
            tokens.add(url.substring(start))
        }
        return tokens
    }

    private const val MIN_TOKEN_LENGTH = 3
    private const val MAX_UNTETHERED_STARTS = 512
}
