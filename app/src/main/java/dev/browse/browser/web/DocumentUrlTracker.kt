package dev.browse.browser.web

/**
 * Remembers which document a tab's network requests belong to.
 *
 * `WebViewClient.shouldInterceptRequest` is called on a WebView worker thread (Chromium's
 * `ThreadPoolForeg`), where *every* WebView method throws:
 *
 * ```
 * A WebView method was called on thread 'ThreadPoolForeg'. All WebView methods must be
 * called on the same thread.
 * ```
 *
 * So `view.url` cannot be read from that callback. The client records the URL from its
 * UI-thread callbacks here instead and only touches this plain string off the UI thread.
 * The field is volatile because the writer (main thread) and readers (request threads) are
 * different threads; a slightly stale value is harmless, the ad blocker only uses it to
 * decide whether a request belongs to the page itself.
 */
class DocumentUrlTracker {

    @Volatile
    private var url: String? = null

    /** UI thread: the document that the following requests belong to. */
    fun track(url: String?) {
        this.url = url?.takeIf { it.startsWith("http") }
    }

    /** Any thread: the latest known document URL, or null when there is none yet. */
    fun current(): String? = url
}
