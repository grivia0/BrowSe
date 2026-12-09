package dev.browse.browser.web

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.util.Log
import android.view.MotionEvent
import android.webkit.CookieManager
import android.webkit.DownloadListener
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import dev.browse.browser.data.AppSettings
import dev.browse.browser.data.DARK_CHROME_BACKGROUND
import dev.browse.browser.data.isDarkTheme

/**
 * Creates a fully configured WebView and re-applies the settings that can change at runtime.
 *
 * The document-start scripts are the only way to run code before a page's own JS, so the
 * fingerprint and privacy assets are installed here rather than from the client callbacks.
 */
object BrowseWebView {

    private const val TAG = "BrowseWebView"

    /** Used by "Request desktop site". */
    const val DESKTOP_USER_AGENT = DesktopUa.USER_AGENT

    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
    fun create(
        context: Context,
        settings: AppSettings,
        desktopMode: Boolean,
        client: WebViewClient,
        chromeClient: WebChromeClient,
        downloadListener: DownloadListener,
        onLinkLongPress: (url: String, text: String) -> Unit = { _, _ -> },
        onImageLongPress: (src: String, link: String?, alt: String, dataUrl: String?) -> Unit =
            { _, _, _, _ -> },
        onLoginFieldDetected: () -> Unit = {},
        onLoginFieldGone: () -> Unit = {},
        onCredentialsSubmitted: (username: String, password: String) -> Unit = { _, _ -> },
        onPageTouch: () -> Unit = {},
    ): WebView {
        val webView = WebView(context)
        val profile = FingerprintProfiles.resolve(settings)

        webView.setBackgroundColor(pageBackground(context, settings))
        webView.webViewClient = client
        webView.webChromeClient = chromeClient
        webView.setDownloadListener(downloadListener)
        // The page owns every touch that lands on it, so Compose cannot notice a tap that
        // should close the address search. Reporting the down event without claiming it keeps
        // the WebView's own scrolling, selection and link handling exactly as it was.
        webView.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN) onPageTouch()
            false
        }
        // Attached before the first navigation: the interface has to exist by the time the
        // document-start script runs, and that happens as the page is created.
        webView.addJavascriptInterface(
            LinkPressBridge(onLongPress = onLinkLongPress, onImageLongPress = onImageLongPress),
            LinkPressBridge.NAME,
        )
        // Same rule as the link bridge: present from the first frame, inert unless the page
        // script calls it, and it reports nothing but "a login form is here".
        webView.addJavascriptInterface(
            AutofillBridge(
                onLoginField = onLoginFieldDetected,
                onLoginFieldGone = onLoginFieldGone,
                onSubmitted = onCredentialsSubmitted,
            ),
            AutofillBridge.NAME,
        )
        webView.isVerticalScrollBarEnabled = true
        webView.settings.apply {
            javaScriptEnabled = settings.javaScriptEnabled
            domStorageEnabled = true
            setSupportMultipleWindows(true)
            useWideViewPort = true
            loadWithOverviewMode = true
            builtInZoomControls = true
            displayZoomControls = false
            mediaPlaybackRequiresUserGesture = true
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            cacheMode = WebSettings.LOAD_DEFAULT
            userAgentString = when {
                desktopMode -> DESKTOP_USER_AGENT
                profile != null -> profile.userAgent
                else -> WebSettings.getDefaultUserAgent(context)
            }
        }

        applyCookiePolicy(webView, settings)
        applySafeBrowsing(webView, settings)
        applyUserAgentMetadata(webView, settings, desktopMode)
        installStartupScripts(context, webView, settings, profile)
        return webView
    }

    /** Cookies and third-party cookie policy; takes effect immediately. */
    fun applyCookiePolicy(webView: WebView, settings: AppSettings) {
        val manager = CookieManager.getInstance()
        manager.setAcceptCookie(true)
        manager.setAcceptThirdPartyCookies(webView, !settings.blockThirdPartyCookies)
        webView.settings.javaScriptEnabled = settings.javaScriptEnabled
    }

    /**
     * Canvas drawn behind the page, i.e. what is visible until the site paints itself and
     * wherever it has no background. White in the light theme (like every other browser);
     * the dark chrome colour in the dark theme, so resizing the view or loading a page never
     * flashes a white rectangle through the UI.
     */
    fun pageBackground(context: Context, settings: AppSettings): Int =
        if (isDarkTheme(context, settings.themeMode)) DARK_CHROME_BACKGROUND else Color.WHITE

    /** Re-applies [pageBackground] after the theme changed. */
    fun applyTheme(webView: WebView, settings: AppSettings) {
        webView.setBackgroundColor(pageBackground(webView.context, settings))
    }

    fun applySafeBrowsing(webView: WebView, settings: AppSettings) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.SAFE_BROWSING_ENABLE)) return
        runCatching { WebSettingsCompat.setSafeBrowsingEnabled(webView.settings, settings.safeBrowsing) }
    }

    /**
     * Re-applies the UA (used by "Request desktop site"). Identity changes that touch the
     * document-start scripts rebuild the WebView instead, so scripts are never installed twice.
     *
     * The client hints go with it in both directions; see [applyUserAgentMetadata] for why the
     * way back to mobile is not just "stop setting them".
     */
    fun applyUserAgent(
        context: Context,
        webView: WebView,
        settings: AppSettings,
        desktopMode: Boolean,
    ) {
        val profile = FingerprintProfiles.resolve(settings)
        webView.settings.userAgentString = when {
            desktopMode -> DESKTOP_USER_AGENT
            profile != null -> profile.userAgent
            else -> WebSettings.getDefaultUserAgent(context)
        }
        applyUserAgentMetadata(webView, settings, desktopMode)
    }

    /**
     * Client hints must describe the same identity as [WebSettings.userAgentString]; a
     * desktop UA with mobile hints (or the reverse) is exactly the contradiction sites
     * look for.
     *
     * Three cases, and the third one is the subtle one. A WebView switched to the desktop site
     * carries desktop metadata; switching it back with spoofing off has no profile to restore, and
     * `setUserAgentMetadata` cannot be unset — it takes a value, and `WebSettings` has no getter —
     * so the tab used to keep advertising a desktop form factor until it was recreated. Rebuilding
     * the *native* mobile identity from WebView's own user agent is what actually clears it (see
     * [NativeUserAgent]).
     *
     * WebKit validates the metadata while building it (blank brand or version entries
     * throw), so a broken identity must degrade to "UA string only" instead of crashing the
     * WebView that is already being created.
     */
    private fun applyUserAgentMetadata(
        webView: WebView,
        settings: AppSettings,
        desktopMode: Boolean,
    ) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA)) return
        val formFactors =
            WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA_FORM_FACTORS)
        val profile = FingerprintProfiles.resolve(settings)
        val metadata = runCatching {
            when {
                desktopMode -> DesktopUa.metadata(formFactors)
                profile != null -> profile.userAgentMetadata(formFactors)
                else -> NativeUserAgent.forWebView(webView)?.userAgentMetadata(formFactors)
            }
        }.getOrElse { error ->
            Log.w(TAG, "Client hints skipped: the identity could not be built", error)
            return
        } ?: return
        runCatching { WebSettingsCompat.setUserAgentMetadata(webView.settings, metadata) }
            .onFailure { error -> Log.w(TAG, "WebView rejected the client hints", error) }
    }

    private fun installStartupScripts(
        context: Context,
        webView: WebView,
        settings: AppSettings,
        profile: FingerprintProfile?,
    ) {
        if (!settings.javaScriptEnabled) return
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return

        val script = buildString {
            if (profile != null) {
                append("window.__BROWSE_SPEC__=")
                append(profile.jsSpec(settings).toString())
                append(";\n")
                append(asset(context, "fingerprint.js")).append('\n')
            }
            if (settings.doNotTrack) {
                append("window.__BROWSE_PRIVACY__={doNotTrack:true,gpc:true};\n")
                append(asset(context, "privacy.js")).append('\n')
            }
            // Long press reports through the bridge installed in [create]; the script no-ops
            // when the bridge is missing, so it can be appended unconditionally.
            append(asset(context, LinkPressBridge.BROWSE_LINK_SCRIPT)).append('\n')
            // Login-form detection is opt-in, and shared by both halves of the password feature:
            // filling needs the form, saving needs the submit. With both settings off there is
            // nothing to offer, so the script is not shipped to pages either.
            if (settings.autofillPasswords || settings.savePasswordPrompts) {
                append(asset(context, AutofillBridge.SCRIPT)).append('\n')
            }
        }
        if (script.isBlank()) return
        runCatching { WebViewCompat.addDocumentStartJavaScript(webView, script, setOf("*")) }
    }

    /**
     * Installs the login-form script into a view that was created while autofill was off.
     *
     * The script is idempotent, so re-evaluating it on a view that already ran it is a no-op.
     */
    fun applyAutofillScript(webView: WebView) {
        val script = asset(webView.context, AutofillBridge.SCRIPT)
        if (script.isBlank()) return
        webView.evaluateJavascript(script, null)
    }

    /**
     * Asks the page whether a usable login form is on screen right now.
     *
     * The page answers by reporting through [AutofillBridge], so this needs no callback: the same
     * path that announced the form in the first place brings the offer back. Used when a tab comes
     * back to the screen or a document finishes loading, because the report that originally
     * raised the bar belonged to a moment that is now in the past — and a page the user returns to
     * must be able to offer its login again.
     */
    fun probeLoginForm(webView: WebView) {
        webView.evaluateJavascript(PROBE_SCRIPT, null)
    }

    /** Nothing happens when the script is not installed (JS off, or both vault settings off). */
    private const val PROBE_SCRIPT =
        "(function(){try{var p=window.__browseAutofillProbe;return p?p():false;}" +
            "catch(e){return false;}})();"

    fun asset(context: Context, name: String): String =
        runCatching { context.assets.open(name).bufferedReader().use { it.readText() } }.getOrDefault("")
}
