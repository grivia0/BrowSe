package dev.browse.browser.ui

/**
 * Address-bar parsing: what the user typed -> the URL to load.
 *
 * Kept pure (no WebView, no `Uri`, no settings store) so the navigation rules are unit
 * tested instead of being discovered on a phone.
 */
object AddressInput {

    private val IPV4 = Regex("\\d{1,3}(\\.\\d{1,3}){3}(:\\d{1,5})?")

    private val INTERNAL_SCHEMES = listOf("about:", "data:", "file:", "blob:", "javascript:")

    /**
     * Turns address-bar text into a URL, searching when it cannot be a host.
     * [search] receives the raw query and returns the engine's URL for it.
     */
    fun normalize(input: String, httpsOnly: Boolean, search: (String) -> String): String {
        val text = input.trim()
        if (text.isEmpty()) return ""
        if (text.startsWith("https://") || text.startsWith("http://")) {
            return if (httpsOnly && text.startsWith("http://")) {
                "https://" + text.removePrefix("http://")
            } else {
                text
            }
        }
        if (INTERNAL_SCHEMES.any { text.startsWith(it) }) return text
        return if (looksLikeHost(text)) "https://$text" else search(text)
    }

    /** True for text that names a host: `example.com`, `localhost:3000`, `10.0.0.1`. */
    fun looksLikeHost(text: String): Boolean {
        if (text.contains(' ')) return false
        val hostish = text.equals("localhost", ignoreCase = true) ||
            text.startsWith("localhost:") ||
            text.matches(IPV4) ||
            text.contains('.')
        if (!hostish) return false
        // "." and ".." contain a dot but name nothing. Treating them as hosts loads
        // "https://." which fails before a single byte arrives, leaving the user staring at
        // a blank page. They are searched instead, exactly like Chrome does.
        val host = text.substringBefore('/').substringBefore('?').substringBefore('#')
            .substringAfterLast('@')
            .substringBefore(':')
        return host.any { it.isLetterOrDigit() }
    }
}
