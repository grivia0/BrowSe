package dev.browse.browser.web

import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface

/**
 * Tells the app that the page has a login form, or that the user just focused its password box.
 *
 * The bridge reports one fact and carries no data in either direction: no field values, no form
 * contents, nothing about the page beyond "there is a password input here". Whether the vault
 * has a login for this origin is decided in [dev.browse.browser.ui.BrowserController], and the
 * credentials only travel the other way — into the page — after the user taps "Fill".
 *
 * Filling itself is not a bridge method on purpose: a `@JavascriptInterface` function that takes
 * a username and password would be callable by the page with values of its choosing.
 */
class AutofillBridge(
    private val onLoginField: () -> Unit,
) {

    private val main = Handler(Looper.getMainLooper())

    /** Called by `assets/autofill.js` on a form appearing and on every password-field focus. */
    @JavascriptInterface
    fun loginFieldDetected() {
        main.post { onLoginField() }
    }

    companion object {
        /** Global name the page script calls into. */
        const val NAME = "BrowseAutofill"

        /** Asset holding the detection and fill script. */
        const val SCRIPT = "autofill.js"
    }
}
