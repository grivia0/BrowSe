package dev.browse.browser.web

import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface

/**
 * Bridges a long press on a link or an image from the page to the browser UI.
 *
 * [BROWSE_LINK_SCRIPT] watches the touch stream and calls [longPressLink] or [longPressImage]; the
 * callbacks hop to the main thread because `@JavascriptInterface` methods run on the engine's
 * Java bridge thread, where touching Compose state directly is not safe.
 *
 * The exposed surface is deliberately inert: a page can only report a URL it already owns, and
 * the reported URL still needs an explicit choice in the sheet, so an untrusted page gains no
 * capability it did not have. Links must be absolute HTTP(S) — `javascript:`, `data:` and
 * fragment links have nothing the sheet could open, copy, download or share. Images may also be
 * `data:` or `blob:` (see [ImageSource]): a `data:` URL *is* the picture, and a blob is resolved
 * by the page script into a `data:` URL before it arrives here. Both are capped, and neither is
 * decoded or fetched until the user picks an action.
 */
class LinkPressBridge(
    private val onLongPress: (url: String, text: String) -> Unit,
    private val onImageLongPress: (
        src: String,
        link: String?,
        alt: String,
        dataUrl: String?,
    ) -> Unit = { _, _, _, _ -> },
) {

    private val main = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun longPressLink(url: String?, text: String?) {
        val target = webUrl(url) ?: return
        val label = text?.trim().orEmpty().take(MAX_LABEL)
        main.post { onLongPress(target, label) }
    }

    /**
     * @param src absolute URL of the image the finger landed on (http(s), `data:` or `blob:`)
     * @param link href of the anchor wrapping that image, when there is one
     * @param alt the image's alt text, used as the sheet's title
     * @param dataUrl for a `blob:` image, the `data:` URL the page resolved it to; absent for the
     *   other schemes, whose `src` already carries (or names) the bytes
     */
    @JavascriptInterface
    fun longPressImage(src: String?, link: String?, alt: String?, dataUrl: String?) {
        val image = ImageSource.of(src) ?: return
        val target = webUrl(link)
        val bytes = dataUrl?.trim()?.takeIf {
            DataUrl.isDataUrl(it) && it.length <= ImageSource.MAX_DATA_URL_CHARS
        }
        val label = alt?.trim().orEmpty().take(MAX_LABEL)
        main.post { onImageLongPress(image.url, target, label, bytes) }
    }

    /** The absolute http(s) form of [raw], or null when it is not something a sheet can act on. */
    private fun webUrl(raw: String?): String? {
        val value = raw?.trim().orEmpty()
        if (!value.startsWith("http://") && !value.startsWith("https://")) return null
        // `Uri.parse` never throws, and it is what the download request and the share extras
        // will use anyway. A page URL with a stray space in it is still a URL the user can act
        // on; only a missing host disqualifies it.
        val host = runCatching { Uri.parse(value).host }.getOrNull()
        return if (host.isNullOrBlank()) null else value
    }

    companion object {
        /** Global name the page script calls into; see `assets/long_press.js`. */
        const val NAME = "BrowseLink"

        /** Asset holding the touch-stream listener. */
        const val BROWSE_LINK_SCRIPT = "long_press.js"

        private const val MAX_LABEL = 200
    }
}


