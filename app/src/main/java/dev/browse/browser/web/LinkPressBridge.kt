package dev.browse.browser.web

import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface

/**
 * Bridges a long press on a link from the page to the browser UI.
 *
 * [BROWSE_LINK_SCRIPT] watches the touch stream and calls [longPressLink]; the
 * callback hops to the main thread because `@JavascriptInterface` methods run on the engine's
 * Java bridge thread, where touching Compose state directly is not safe.
 *
 * The exposed surface is deliberately inert: a page can only report a URL it already owns, and
 * the reported URL still needs an explicit choice in the sheet, so an untrusted page gains no
 * capability it did not have. Only absolute HTTP(S) targets are forwarded — `javascript:` and
 * fragment links have nothing the sheet could open, copy or share.
 */
class LinkPressBridge(
    private val onLongPress: (url: String, text: String) -> Unit,
) {

    private val main = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun longPressLink(url: String?, text: String?) {
        val target = url?.trim().orEmpty()
        if (!target.startsWith("http://") && !target.startsWith("https://")) return
        val label = text?.trim().orEmpty().take(MAX_LABEL)
        main.post { onLongPress(target, label) }
    }

    companion object {
        /** Global name the page script calls into; see `assets/long_press.js`. */
        const val NAME = "BrowseLink"

        /** Asset holding the touch-stream listener. */
        const val BROWSE_LINK_SCRIPT = "long_press.js"

        private const val MAX_LABEL = 200
    }
}
