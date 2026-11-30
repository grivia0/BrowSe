package dev.browse.browser.filter

/**
 * ABP/uBO resource types.
 *
 * `WebViewClient.shouldInterceptRequest` gives us a URL, an Accept header and an
 * `isForMainFrame` flag - not a resource type. We infer the closest type, and treat
 * [OTHER] as "did not tell" in [NetworkRule.matches], which lets `$xhr` filters still
 * apply to fetch() calls that WebView never labels.
 */
enum class ResourceType(val bit: Int, val token: String) {
    DOCUMENT(1 shl 0, "document"),
    SUBDOCUMENT(1 shl 1, "subdocument"),
    SCRIPT(1 shl 2, "script"),
    IMAGE(1 shl 3, "image"),
    STYLESHEET(1 shl 4, "stylesheet"),
    FONT(1 shl 5, "font"),
    MEDIA(1 shl 6, "media"),
    XHR(1 shl 7, "xmlhttprequest"),
    WEBSOCKET(1 shl 8, "websocket"),
    PING(1 shl 9, "ping"),
    OBJECT(1 shl 10, "object"),
    OTHER(1 shl 11, "other"),
    POPUP(1 shl 12, "popup");

    companion object {
        /** Every bit we know about. */
        const val ALL_BITS: Int = (1 shl 13) - 1

        /**
         * A rule without a type option applies to every subresource but never to the
         * page itself: blocking the main document needs an explicit `$document`.
         *
         * Equals [ALL_BITS] without [DOCUMENT] and [POPUP]; spelled out because const
         * initializers may not call the bitwise infix functions.
         */
        const val DEFAULT_BITS: Int = 4094

        fun byToken(token: String): ResourceType? {
            for (type in entries) if (type.token == token) return type
            return null
        }

        /** Best-effort classification of a WebView subresource request. */
        fun infer(url: String, isForMainFrame: Boolean, accept: String?): ResourceType {
            if (isForMainFrame) return DOCUMENT
            val scheme = UrlParts.scheme(url)
            if (scheme == "ws" || scheme == "wss") return WEBSOCKET

            val mime = accept
                ?.substringBefore(',')
                ?.substringBefore(';')
                ?.trim()
                ?.lowercase()
                .orEmpty()
            when {
                mime.startsWith("image/") -> return IMAGE
                mime == "text/css" -> return STYLESHEET
                mime.startsWith("font/") || mime.contains("font") -> return FONT
                mime.startsWith("video/") || mime.startsWith("audio/") -> return MEDIA
            }

            val path = url.substringBefore('?').substringBefore('#').lowercase()
            return when (path.substringAfterLast('.', "")) {
                "js", "mjs", "cjs" -> SCRIPT
                "css" -> STYLESHEET
                "png", "jpg", "jpeg", "gif", "webp", "svg", "ico", "bmp", "avif" -> IMAGE
                "woff", "woff2", "ttf", "otf", "eot" -> FONT
                "mp4", "webm", "mp3", "ogg", "oga", "m4a", "m4s", "m3u8", "ts", "flac" -> MEDIA
                "html", "htm", "xhtml" -> SUBDOCUMENT
                else -> OTHER
            }
        }
    }
}
