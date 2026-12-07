package dev.browse.browser.web

import android.graphics.Bitmap
import android.net.http.SslError
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import dev.browse.browser.data.AppSettings
import dev.browse.browser.data.PageError
import dev.browse.browser.filter.FilterLists
import org.json.JSONObject
import java.io.ByteArrayInputStream

/** Everything [BrowseClient] needs from the browser controller. */
interface PageHost {
    fun currentSettings(): AppSettings
    fun onPageStarted(tabId: String, url: String)
    fun onPageCommitted(tabId: String, view: WebView, url: String)
    fun onPageFinished(tabId: String, view: WebView, url: String)
    fun onHistoryChanged(tabId: String, view: WebView, url: String)
    fun onLoadError(tabId: String, error: PageError)
    fun onRenderProcessGone(tabId: String)
    fun onExternalScheme(url: String): Boolean
    fun onDownload(tabId: String, url: String, userAgent: String?, contentDisposition: String?, mimeType: String?, contentLength: Long)
    fun cosmeticCssFor(url: String): String

    /** The user held a link in [tabId]; surface the link action sheet. */
    fun onLinkLongPressed(tabId: String, url: String, text: String)

    /**
     * The user held an image in [tabId]; surface the image action sheet.
     *
     * [dataUrl] is a `data:` URL the page resolved a `blob:` image to (`src` is then the blob),
     * or null when the `src` already names its bytes.
     */
    fun onImageLongPressed(
        tabId: String,
        src: String,
        link: String?,
        alt: String,
        dataUrl: String?,
    )

    /**
     * A main-frame navigation is about to start.
     *
     * Called before the request goes out, which is the last moment at which the tab's identity
     * can still be changed for *that* document — the per-site desktop choice is applied here.
     */
    fun onNavigationIntent(tabId: String, url: String)
}

/**
 * Per-tab client: applies the compiled filter lists to subresource requests, upgrades
 * insecure navigations, injects element-hiding CSS and forwards page state to the UI.
 */
class BrowseClient(
    private val tabId: String,
    private val host: PageHost,
) : WebViewClient() {

    /**
     * Document URL of the tab. [shouldInterceptRequest] runs on a WebView worker thread
     * where every WebView getter throws, so `view.url` must not be used there; the URL is
     * recorded from the UI-thread callbacks below instead.
     */
    private val document = DocumentUrlTracker()

    override fun shouldInterceptRequest(
        view: WebView,
        request: WebResourceRequest,
    ): WebResourceResponse? {
        val url = request.url?.toString() ?: return null
        // Fail open: this runs for every request of every page, so a filter-list bug may
        // cost a blocked ad but never the whole browser.
        val blocked = runCatching {
            val settings = host.currentSettings()
            val headers = request.requestHeaders
            val accept = headers?.get("Accept") ?: headers?.get("accept")
            FilterLists.shouldBlock(
                url = url,
                documentUrl = document.current(),
                isForMainFrame = request.isForMainFrame,
                accept = accept,
                blockAds = settings.blockAds,
                blockTrackers = settings.blockTrackers,
            )
        }.getOrDefault(false)
        return if (blocked) BLOCKED_RESPONSE else null
    }

    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
        val url = request.url ?: return false
        val scheme = url.scheme?.lowercase() ?: return false
        val settings = host.currentSettings()
        if (request.isForMainFrame) document.track(url.toString())
        // Before the https upgrade below and before the load itself: a site the user asked for in
        // desktop mode must be requested as desktop, not corrected afterwards.
        if (request.isForMainFrame) host.onNavigationIntent(tabId, url.toString())

        if (settings.httpsOnly && scheme == "http") {
            val upgraded = url.toString().replaceFirst("http://", "https://")
            if (request.isForMainFrame) view.loadUrl(upgraded)
            return true
        }

        return when (scheme) {
            "http", "https", "about", "data", "blob", "javascript", "file", "content" -> false
            else -> host.onExternalScheme(url.toString())
        }
    }

    override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
        url ?: return
        document.track(url)
        host.onPageStarted(tabId, url)
    }

    override fun onPageCommitVisible(view: WebView, url: String?) {
        url ?: return
        document.track(url)
        host.onPageCommitted(tabId, view, url)
        injectCosmeticCss(view, url)
        injectLinkLongPress(view)
    }

    override fun onPageFinished(view: WebView, url: String?) {
        url ?: return
        document.track(url)
        injectCosmeticCss(view, url)
        injectLinkLongPress(view)
        host.onPageFinished(tabId, view, url)
    }

    override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
        url ?: return
        document.track(url)
        host.onHistoryChanged(tabId, view, url)
    }

    override fun onReceivedError(
        view: WebView,
        request: WebResourceRequest,
        error: WebResourceError,
    ) {
        if (!request.isForMainFrame) return
        host.onLoadError(
            tabId,
            PageError(
                code = error.errorCode,
                description = error.description?.toString().orEmpty().ifBlank { "Page load failed" },
                failingUrl = request.url?.toString(),
            ),
        )
    }

    override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
        // Never let the user click through a bad certificate: BrowSe can't tell a captive
        // portal apart from an interception, so it fails closed.
        handler.cancel()
        host.onLoadError(
            tabId,
            PageError(
                code = -11,
                description = "Certificate error: ${error.primaryError}",
                failingUrl = error.url,
            ),
        )
    }

    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
        host.onRenderProcessGone(tabId)
        return true
    }

    private fun injectCosmeticCss(view: WebView, url: String) {
        if (!url.startsWith("http")) return
        val css = host.cosmeticCssFor(url)
        if (css.isEmpty()) return
        val script = "(function(){try{" +
            "var d=document.getElementById('browse-cosmetic');" +
            "if(!d){d=document.createElement('style');d.id='browse-cosmetic';" +
            "(document.head||document.documentElement).appendChild(d);}" +
            "d.textContent=${JSONObject.quote(css)};" +
            "}catch(e){}})();"
        view.evaluateJavascript(script, null)
    }

    /**
     * Installs the long-press link listener.
     *
     * The script is normally a document-start script (see `BrowseWebView`), which is the only way
     * to be listening before the page's own handlers. WebViews without
     * `WebViewFeature.DOCUMENT_START_SCRIPT` never ran it, so it is also evaluated here; the
     * script is idempotent, so on a capable WebView this is a no-op check.
     */
    private fun injectLinkLongPress(view: WebView) {
        val script = BrowseWebView.asset(view.context, LinkPressBridge.BROWSE_LINK_SCRIPT)
        if (script.isBlank()) return
        view.evaluateJavascript(script, null)
    }

    private companion object {
        /** Empty 204 so a blocked request cannot render a broken-image icon. */
        val BLOCKED_RESPONSE: WebResourceResponse = WebResourceResponse(
            "text/plain",
            "utf-8",
            204,
            "No Content",
            mapOf("Access-Control-Allow-Origin" to "*"),
            ByteArrayInputStream(ByteArray(0)),
        )
    }
}
