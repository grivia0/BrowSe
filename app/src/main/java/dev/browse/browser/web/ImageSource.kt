package dev.browse.browser.web

/**
 * What an image's `src` is and whether the app can get its bytes.
 *
 * The three schemes a long-pressable image can carry behave differently:
 *
 *  - `http(s)` — the bytes are a request away (see [ImageTransfer]).
 *  - `data:` — the bytes are the URL itself (see [DataUrl]).
 *  - `blob:` — the bytes live in the page's own memory and only the page can read them; the
 *    long-press script resolves one to a `data:` URL before reporting it, so a blob that reaches
 *    this class without that companion has no bytes the app can use.
 *
 * Kept free of Android types so the acceptance rules — and the caps that keep a hostile page from
 * handing the app a hundred-megabyte string — can be unit-tested on the JVM.
 */
object ImageSource {

    /**
     * Longest `data:` URL accepted from a page, in characters. A 12 MiB payload is ~16.8M base64
     * characters, so this admits anything [DataUrl.MAX_BYTES] admits and nothing much larger.
     */
    const val MAX_DATA_URL_CHARS = 17 * 1024 * 1024

    enum class Scheme { HTTP, DATA, BLOB }

    /** A `src` the image sheet can act on, normalised and scheme-classified. */
    data class Resolved(val url: String, val scheme: Scheme) {
        /** True when the app can obtain the picture's bytes from [url] without the page. */
        val fetchable: Boolean get() = scheme != Scheme.BLOB
    }

    /**
     * Classifies [raw], or returns null when it is not an image target the sheet could do
     * anything with — a `file:`, `javascript:` or fragment `src`, or a `data:` URL past the cap.
     */
    fun of(raw: String?): Resolved? {
        val value = raw?.trim().orEmpty()
        return when {
            value.isEmpty() -> null
            isHttp(value) -> if (hasAuthority(value)) Resolved(value, Scheme.HTTP) else null
            DataUrl.isDataUrl(value) -> value.takeIf { it.length <= MAX_DATA_URL_CHARS }
                ?.let { Resolved(it, Scheme.DATA) }
            value.startsWith("blob:", ignoreCase = true) -> Resolved(value, Scheme.BLOB)
            else -> null
        }
    }

    private fun isHttp(value: String): Boolean =
        value.startsWith("http://", ignoreCase = true) || value.startsWith("https://", ignoreCase = true)

    /** `<scheme>://<authority>…`, requiring a non-blank authority (a host or a user@host). */
    private fun hasAuthority(value: String): Boolean {
        val start = value.indexOf("://")
        if (start < 0) return false
        val rest = value.substring(start + 3)
        val end = rest.indexOfFirst { it == '/' || it == '?' || it == '#' }
        val authority = if (end < 0) rest else rest.substring(0, end)
        return authority.isNotBlank()
    }
}
