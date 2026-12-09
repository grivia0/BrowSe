package dev.browse.browser.web

import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface

/**
 * Tells the app what the page's login form is doing.
 *
 * Three reports, and all of them are deliberately thin:
 *
 *  - [loginFieldDetected] — "there is a password input here" or "its box was focused". No values,
 *    no form contents: whether the vault has a login for this origin is decided in
 *    [dev.browse.browser.ui.BrowserController], and credentials only travel the other way, into
 *    the page, after the user taps "Fill".
 *  - [loginFieldGone] — the form this page reported has left the document (a single-page app
 *    swapped its login view for a dashboard, a modal closed). It can only ever take an offer
 *    away, so a page calling it can at worst hide its own bar.
 *  - [credentialsSubmitted] — the username/password pair the user just submitted, and nothing
 *    else. Saving needs the values, so this half does carry them; it is only reachable while the
 *    save prompt (or autofill) is switched on, and the app still asks before keeping anything.
 *    Values are clipped at [MAX_FIELD_LENGTH] so a page cannot hand the app a megabyte.
 *
 * Filling itself is not a bridge method on purpose: a `@JavascriptInterface` function that takes
 * a username and password would be callable by the page with values of its choosing.
 */
class AutofillBridge(
    private val onLoginField: () -> Unit,
    private val onLoginFieldGone: () -> Unit = {},
    private val onSubmitted: (username: String, password: String) -> Unit = { _, _ -> },
) {

    private val main = Handler(Looper.getMainLooper())

    /** Called by `assets/autofill.js` on a form appearing and on every password-field focus. */
    @JavascriptInterface
    fun loginFieldDetected() {
        main.post { onLoginField() }
    }

    /** Called by `assets/autofill.js` when the login form it reported is no longer on the page. */
    @JavascriptInterface
    fun loginFieldGone() {
        main.post { onLoginFieldGone() }
    }

    /** Called by `assets/autofill.js` when a login form is submitted and the password box has text. */
    @JavascriptInterface
    fun credentialsSubmitted(username: String?, password: String?) {
        val user = username.orEmpty().take(MAX_FIELD_LENGTH)
        val secret = password.orEmpty().take(MAX_FIELD_LENGTH)
        if (secret.isBlank()) return
        main.post { onSubmitted(user, secret) }
    }

    companion object {
        /** Global name the page script calls into. */
        const val NAME = "BrowseAutofill"

        /** Asset holding the detection and fill script. */
        const val SCRIPT = "autofill.js"

        /**
         * Longest field value the bridge accepts. A password manager only needs what a form can
         * hold; the cap is there so a hostile page cannot post an enormous string into the app.
         */
        const val MAX_FIELD_LENGTH = 1_024
    }
}
