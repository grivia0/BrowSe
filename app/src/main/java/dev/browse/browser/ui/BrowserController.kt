package dev.browse.browser.ui

import android.app.Activity
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.Build
import android.os.Message
import android.view.View
import android.view.ViewGroup
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import dev.browse.browser.data.AppSettings
import dev.browse.browser.data.BookmarkEntry
import dev.browse.browser.data.BrowserStore
import dev.browse.browser.data.BrowserUi
import dev.browse.browser.data.DesktopSites
import dev.browse.browser.data.DownloadEntry
import dev.browse.browser.data.HistoryEntry
import dev.browse.browser.data.PageError
import dev.browse.browser.data.PageState
import dev.browse.browser.data.SearchEngines
import dev.browse.browser.data.SettingsRepository
import dev.browse.browser.data.TabGroup
import dev.browse.browser.data.TabRecord
import dev.browse.browser.data.TabUi
import dev.browse.browser.data.vault.Credential
import dev.browse.browser.data.vault.LoginOrigin
import dev.browse.browser.data.vault.PasswordVault
import dev.browse.browser.data.vault.SaveOffers
import dev.browse.browser.data.vault.SaveProposal
import dev.browse.browser.data.vault.SaveProposalRules
import dev.browse.browser.filter.FilterLists
import dev.browse.browser.web.BrowseClient
import dev.browse.browser.web.BrowseWebView
import dev.browse.browser.web.BrowserLocale
import dev.browse.browser.web.Downloads
import dev.browse.browser.web.FullscreenVideo
import dev.browse.browser.web.ImageSource
import dev.browse.browser.web.ImageTransfer
import dev.browse.browser.web.PageHost
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

/** Bridges a page's file input to the activity's document picker. */
typealias FileChooserHandler = (WebChromeClient.FileChooserParams, ValueCallback<Array<Uri>>) -> Unit

/**
 * A link the user long-pressed in a page.
 *
 * `text` is the anchor's visible label, which is often more meaningful than the URL as the
 * sheet's title; it may be blank when the anchor is an image.
 */
data class LinkTarget(val url: String, val text: String)

/**
 * An image the user long-pressed in a page.
 *
 * `link` is the anchor the image was wrapped in, when there was one: a thumbnail inside a link
 * is both a picture and a link, so the sheet offers both sets of actions. `alt` is the image's
 * alt text — the closest thing a picture has to a title.
 *
 * `bytes` is a `data:` URL the page resolved a `blob:` image to. A blob names memory only its
 * own document can read, so it cannot be fetched or opened by URL; the page turns it into a
 * `data:` URL, and that string is the picture, capped at [ImageSource.MAX_DATA_URL_CHARS]. A
 * plain `data:` image needs no such help — its `url` already carries the bytes.
 */
data class ImageTarget(
    val url: String,
    val link: String?,
    val alt: String,
    val bytes: String? = null,
) {

    /** What the reported `src` was, which decides which actions the sheet can offer. */
    val scheme: ImageSource.Scheme? get() = ImageSource.of(url)?.scheme

    /** True when the picture has an address another tab, app or Lens query can be pointed at. */
    val addressable: Boolean get() = scheme == ImageSource.Scheme.HTTP

    /**
     * The URL the picture's bytes come from: a `data:` `src` as-is, a `blob:` as the `data:`
     * URL the page resolved, and an http(s) `src` itself. Null when there are no bytes to read.
     */
    val byteSource: String?
        get() = when (scheme) {
            ImageSource.Scheme.HTTP, ImageSource.Scheme.DATA -> url
            else -> bytes
        }
}

/**
 * A saved login the user can apply to the page on screen.
 *
 * `host` is the page's host, shown in the fill bar; `credentials` are the entries whose saved
 * URL the current origin is allowed to use (see [LoginOrigin]). Holding the list here — rather
 * than in Compose state — keeps the origin check in one place, next to the fill itself.
 */
data class FillOffer(val host: String, val credentials: List<Credential>)

/**
 * State of the find-in-page bar.
 *
 * `current` is 1-based because that is what the bar shows ("3 of 12"); 0 means "no active
 * match yet" — the engine reports the total before it moves to a hit, and a bar reading "0 of
 * 12" for that frame would look broken. `total == 0` with a non-blank query is the
 * no-results case.
 */
data class FindState(
    val active: Boolean = false,
    val query: String = "",
    val current: Int = 0,
    val total: Int = 0,
)

/**
 * Owns the tab model and the live WebViews.
 *
 * State lives in a [MutableStateFlow] so Compose can observe it; the WebViews are plain
 * Android views keyed by tab id, created lazily when a tab is first shown and reused after
 * that. Everything here runs on the main thread: WebView callbacks and Compose both do.
 */
class BrowserController(
    private val context: Context,
    private val settingsRepo: SettingsRepository,
    private val store: BrowserStore,
    val incognito: Boolean,
    private val launchIntent: (Intent) -> Unit,
    private val fileChooser: FileChooserHandler? = null,
    /**
     * Set by a pinned web app: the controller restores exactly one tab at this URL and never
     * writes the tab or group lists, so opening a home-screen app cannot clobber the tabs the
     * user left in the browser itself.
     */
    standaloneUrl: String? = null,
    /** The password vault; null in incognito, which must not read stored secrets. */
    private val vault: PasswordVault? = null,
) : PageHost {

    /** Non-null in a pinned web app: the single URL it renders, or null in the tabbed browser. */
    private val startUrl: String? = standaloneUrl

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /**
     * Full-screen video, when the controller runs inside an activity.
     *
     * HTML5 fullscreen hands the embedder a view to put on screen; the null case is a controller
     * built without a window (a test), where the request is simply declined.
     */
    private val fullscreen: FullscreenVideo? = (context as? Activity)?.let { FullscreenVideo(it) }

    private val _ui = MutableStateFlow(BrowserUi())
    val ui: StateFlow<BrowserUi> = _ui.asStateFlow()

    /** Incremented when every WebView must be recreated (identity or script changes). */
    private val _generation = MutableStateFlow(0)
    val generation: StateFlow<Int> = _generation.asStateFlow()

    /**
     * The long-pressed link whose action sheet is open, or null.
     *
     * Kept next to the tab model rather than in Compose state: the WebView bridge, the tab
     * callbacks and the sheet all have to agree on it, and navigation clears it.
     */
    private val _linkTarget = MutableStateFlow<LinkTarget?>(null)
    val linkTarget: StateFlow<LinkTarget?> = _linkTarget.asStateFlow()

    /** Find-in-page bar, open or closed, plus the active tab's match counter. */
    private val _find = MutableStateFlow(FindState())
    val find: StateFlow<FindState> = _find.asStateFlow()

    /** The long-pressed image whose action sheet is open, or null. */
    private val _imageTarget = MutableStateFlow<ImageTarget?>(null)
    val imageTarget: StateFlow<ImageTarget?> = _imageTarget.asStateFlow()

    /** Saved logins the current page may be filled with, or null while nothing is offered. */
    private val _fillOffer = MutableStateFlow<FillOffer?>(null)
    val fillOffer: StateFlow<FillOffer?> = _fillOffer.asStateFlow()

    /**
     * A login the page just submitted, waiting for the user to keep it.
     *
     * Held here rather than in the page for the same reason as [fillOffer]: the values came from
     * the page, but what happens to them is the app's decision. It is filed per tab by
     * [SaveOffers] rather than per document, because the login that raises it is usually followed
     * by a redirect — the navigation that proves the sign-in worked must not be the thing that
     * dismisses the question.
     */
    private val _saveOffer = MutableStateFlow<SaveProposal?>(null)
    val saveOffer: StateFlow<SaveProposal?> = _saveOffer.asStateFlow()

    /** Unanswered save prompts, one per tab; [_saveOffer] is this book's entry for the tab on screen. */
    private val saveOffers = SaveOffers()

    /**
     * Emits for each touch that lands on a page.
     *
     * Compose never sees those touches — the WebView consumes them — so the page reports them
     * here and the chrome uses the signal to close search, exactly as a tap on the page does in
     * any other browser. Replayed to nobody: a touch with no search open is not worth keeping.
     */
    private val _pageTouch = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val pageTouch: SharedFlow<Unit> = _pageTouch.asSharedFlow()

    val settings: StateFlow<AppSettings> = settingsRepo.settings
    val history: StateFlow<List<HistoryEntry>> = store.history
    val bookmarks: StateFlow<List<BookmarkEntry>> = store.bookmarks
    val downloads: StateFlow<List<DownloadEntry>> = store.downloads

    private val views = LinkedHashMap<String, WebView>()

    /**
     * Tabs whose next page load must not be answered from the WebView cache.
     *
     * The HTTP cache is keyed by URL, not by user agent, and sites almost never send `Vary:
     * User-Agent` for a document — so the *other* mode's response counts as a cache hit. That
     * is how a tab painted the desktop layout for a moment after being switched back to the
     * mobile site: the mobile request was satisfied with the desktop document cached seconds
     * earlier. The flag is cleared when the page commits, finishes or fails, so only the
     * mode-switch navigation itself skips the disk cache.
     */
    private val freshResponseTabs = mutableSetOf<String>()

    private val retired = mutableListOf<WebView>()
    private var appliedSignature: String = settingsRepo.current.fingerprintSignature()
    private var appliedLanguage: String = settingsRepo.current.webLanguage
    private var appliedAutofill: Boolean = settingsRepo.current.autofillPasswords
    private var appliedSavePassword: Boolean = settingsRepo.current.savePasswordPrompts

    private val chromeClient = object : WebChromeClient() {
        override fun onProgressChanged(view: WebView, newProgress: Int) {
            val tabId = idOf(view) ?: return
            updateTab(tabId) {
                it.copy(page = it.page.copy(progress = newProgress, loading = newProgress < 100))
            }
        }

        override fun onReceivedTitle(view: WebView, title: String?) {
            val tabId = idOf(view) ?: return
            val text = title.orEmpty()
            updateTab(tabId) {
                it.copy(
                    record = it.record.copy(title = text),
                    page = it.page.copy(title = text),
                )
            }
        }

        override fun onCreateWindow(
            view: WebView,
            isDialog: Boolean,
            isUserGesture: Boolean,
            resultMsg: Message,
        ): Boolean {
            val transport = resultMsg.obj as? WebView.WebViewTransport ?: return false
            val popup = openPopup()
            transport.webView = popup
            resultMsg.sendToTarget()
            return true
        }

        override fun onCloseWindow(window: WebView) {
            idOf(window)?.let { closeTab(it) }
        }

        /**
         * HTML5 video fullscreen. The page has already built the view; the browser only has to
         * show it, which is what [FullscreenVideo] does.
         */
        override fun onShowCustomView(view: View, callback: CustomViewCallback) {
            val host = fullscreen ?: run {
                callback.onCustomViewHidden()
                return
            }
            host.show(view, callback)
        }

        override fun onHideCustomView() {
            // The page ended fullscreen itself, so it does not need the callback back.
            fullscreen?.hide(notifyPage = false)
        }

        override fun onShowFileChooser(
            webView: WebView,
            filePathCallback: ValueCallback<Array<Uri>>,
            fileChooserParams: FileChooserParams,
        ): Boolean {
            val handler = fileChooser ?: return false
            handler(fileChooserParams, filePathCallback)
            return true
        }
    }

    init {
        restore()
        scope.launch {
            settingsRepo.settings.collect { onSettingsChanged(it) }
        }
    }

    // --------------------------------------------------------------- lifecycle

    private fun restore() {
        if (startUrl != null) {
            // A pinned web app owns exactly one tab and starts on the URL it was pinned with.
            _ui.value = BrowserUi()
            newTab(url = startUrl)
            return
        }
        val groups = if (incognito) emptyList() else store.loadGroups()
        val saved = if (!incognito && settingsRepo.current.restoreTabs) store.loadTabs() else emptyList()
        if (saved.isEmpty()) {
            _ui.value = BrowserUi(groups = groups)
            newTab(url = null)
            return
        }
        val active = saved.maxByOrNull { it.lastActiveAt }?.id ?: saved.first().id
        _ui.value = BrowserUi(
            tabs = saved.map { TabUi(it, PageState(url = it.url)) },
            groups = groups,
            activeTabId = active,
        )
    }

    fun onPause() {
        views.values.forEach { it.onPause() }
    }

    fun onResume() {
        views.values.forEach { it.onResume() }
    }

    fun dispose() {
        scope.cancel()
        // Leaving a page's video on top of a finished activity would outlive the window.
        fullscreen?.hide(notifyPage = true)
        (views.values + retired).forEach { view ->
            (view.parent as? ViewGroup)?.removeView(view)
            runCatching { view.destroy() }
        }
        views.clear()
        retired.clear()
    }

    private fun idOf(view: WebView): String? =
        views.entries.firstOrNull { it.value === view }?.key


    // -------------------------------------------------------------------- tabs

    fun newTab(url: String? = null) {
        val record = TabRecord(id = UUID.randomUUID().toString(), url = url)
        _ui.value = _ui.value.copy(
            tabs = _ui.value.tabs + TabUi(record, PageState(url = url)),
            activeTabId = record.id,
        )
        persistTabs()
    }

    fun selectTab(tabId: String) {
        if (_ui.value.activeTabId == tabId) return
        // Fullscreen belongs to the page that started it; another tab cannot inherit it.
        fullscreen?.hide(notifyPage = true)
        _linkTarget.value = null
        _imageTarget.value = null
        // The fill bar belongs to the page that raised it; the tab coming on screen gets asked
        // whether *it* has a login form instead of inheriting the one that was offered.
        _fillOffer.value = null
        // The highlights belong to the view that was on screen; carry none of it to the new tab.
        endFind()
        val now = System.currentTimeMillis()
        _ui.value = _ui.value.copy(
            tabs = _ui.value.tabs.map {
                if (it.record.id == tabId) it.copy(record = it.record.copy(lastActiveAt = now)) else it
            },
            activeTabId = tabId,
        )
        // A tab that submitted a login before the user switched away still has its question; it
        // reappears with the tab rather than being answered by the switch.
        publishSaveOffer()
        reofferFillForActiveTab()
        persistTabs()
    }

    fun closeTab(tabId: String) {
        fullscreen?.hide(notifyPage = true)
        val closing = views.remove(tabId)
        freshResponseTabs -= tabId
        // The question died with the tab it belonged to.
        saveOffers.forget(tabId)

        val remaining = _ui.value.tabs.filterNot { it.record.id == tabId }
        if (remaining.isEmpty()) {
            _ui.value = _ui.value.copy(tabs = emptyList(), activeTabId = null)
            _fillOffer.value = null
            publishSaveOffer()
            newTab(url = null)
        } else {
            val closingActive = _ui.value.activeTabId == tabId
            val activeId = if (closingActive) {
                remaining.last().record.id
            } else {
                _ui.value.activeTabId
            }
            _ui.value = _ui.value.copy(tabs = remaining, activeTabId = activeId)
            // The fill bar described the tab that just went away, but only if it was the one on
            // screen; the save prompt belongs to its own tab and follows the switch.
            if (closingActive) {
                _fillOffer.value = null
                reofferFillForActiveTab()
            }
            publishSaveOffer()
            persistTabs()
        }

        // Destroy on a later frame: Compose still has the view attached for this frame and
        // destroying a view mid-layout throws.
        closing?.let { view ->
            scope.launch {
                delay(250)
                runCatching {
                    (view.parent as? ViewGroup)?.removeView(view)
                    view.stopLoading()
                    view.destroy()
                }
            }
        }
    }

    fun closeAllTabs() {
        views.keys.toList().forEach { closeTab(it) }
    }

    fun activeTab(): TabUi? = _ui.value.activeTab

    fun activeWebView(): WebView? = _ui.value.activeTabId?.let { views[it] }

    fun isDesktopMode(): Boolean = _ui.value.activeTab?.record?.desktop == true

    /**
     * Flips the active tab between the mobile and the desktop site.
     *
     * The flag lives in [TabRecord], which the UI already observes, so the menu row ("Request
     * desktop site" / "Request mobile site") flips on the same frame — and because the record is
     * persisted, a tab that was left in desktop mode comes back in desktop mode instead of
     * starting every launch as mobile and letting the site renegotiate its layout.
     *
     * The choice is also remembered for the host it was made on (see [DesktopSites]), which is
     * what makes it survive the tab: the next visit to that site — in another tab, or after a
     * restart — is requested as the desktop site from the first byte, without the round trip
     * through the mobile layout. Switching back to mobile forgets the host, so the site starts
     * over from the default rather than being stuck in desktop mode for good.
     */
    fun toggleDesktopMode() {
        val tabId = _ui.value.activeTabId ?: return
        val view = views[tabId] ?: return
        val enabled = !isDesktopMode()
        updateTab(tabId) { it.copy(record = it.record.copy(desktop = enabled)) }
        persistTabs()
        if (!incognito) {
            val url = view.url ?: _ui.value.activeTab?.page?.url
            store.rememberDesktopSite(DesktopSites.hostOf(url), enabled)
        }
        BrowseWebView.applyUserAgent(context, view, settingsRepo.current, enabled)
        // Ask the network for the switched mode's document instead of accepting the one cached
        // under the other mode; see [freshResponseTabs].
        freshResponseTabs += tabId
        view.settings.cacheMode = WebSettings.LOAD_NO_CACHE
        view.reload()
    }

    // -------------------------------------------------------------- navigation

    /** Turns address-bar text into a URL, searching when it cannot be a host. */
    fun normalize(input: String): String = AddressInput.normalize(
        input = input,
        httpsOnly = settingsRepo.current.httpsOnly,
        search = searchEngine()::searchUrl,
    )

    fun loadInput(input: String) {
        val url = normalize(input)
        if (url.isEmpty()) return
        _linkTarget.value = null
        _imageTarget.value = null
        val tabId = _ui.value.activeTabId ?: run {
            newTab(url)
            return
        }
        updateTab(tabId) {
            it.copy(
                record = it.record.copy(url = url),
                page = it.page.copy(url = url, loading = true, progress = 0, error = null),
            )
        }
        val view = views[tabId]
        if (view != null) {
            // A site the user asked for in desktop mode opens that way from the address bar too.
            applyRememberedDesktop(tabId, url)
            view.loadUrl(url)
        } else {
            createView(tabId)
        }
        persistTabs()
    }

    fun goBack() {
        activeWebView()?.let { if (it.canGoBack()) it.goBack() }
    }

    fun goForward() {
        activeWebView()?.let { if (it.canGoForward()) it.goForward() }
    }

    fun reload() {
        activeWebView()?.reload()
    }

    fun stopLoading() {
        activeWebView()?.stopLoading()
    }

    fun goHome() {
        val tabId = _ui.value.activeTabId ?: return
        views[tabId]?.let { view ->
            runCatching {
                view.stopLoading()
                view.loadUrl("about:blank")
            }
        }
        // The start page has no login form, so nothing is left to fill there.
        _fillOffer.value = null
        updateTab(tabId) {
            it.copy(record = it.record.copy(url = null, title = ""), page = PageState())
        }
        persistTabs()
    }

    /**
     * Opens the find bar for the active tab.
     *
     * The bar is per-view state, not per-tab: closing it clears the highlights, and the
     * counter starts empty until the engine reports a count for the query.
     */
    fun openFind() {
        if (_find.value.active) return
        _find.value = FindState(active = true)
    }

    fun closeFind() = endFind()

    /**
     * Drops the find bar and the highlights it left behind.
     *
     * `clearMatches` has to reach the view that is still showing them, so this runs before the
     * active tab pointer moves (see [selectTab]).
     */
    private fun endFind() {
        if (!_find.value.active) return
        activeWebView()?.clearMatches()
        _find.value = FindState()
    }

    fun setFindQuery(query: String) {
        // Counts are dropped on every keystroke: `findAllAsync` answers asynchronously, and the
        // previous query's "7 of 312" next to new text reads as a result for that text.
        _find.value = _find.value.copy(query = query, current = 0, total = 0)
        val view = activeWebView() ?: return
        if (query.isEmpty()) {
            view.clearMatches()
            return
        }
        view.findAllAsync(query)
    }

    /** Moves to the next (or previous) match, wrapping around at either end. */
    fun findNext(reverse: Boolean = false) {
        val view = activeWebView() ?: return
        if (_find.value.total == 0) return
        view.findNext(!reverse)
    }

    fun toggleBookmark(): Boolean {
        val page = _ui.value.activeTab?.page ?: return false
        val url = page.url?.takeIf { it.startsWith("http") } ?: return false
        return store.toggleBookmark(url, page.title)
    }

    fun frequentSites(limit: Int = 6): List<Pair<String, String>> =
        if (incognito) emptyList() else store.frequentSites(limit)

    // ------------------------------------------------------------------ links

    override fun onLinkLongPressed(tabId: String, url: String, text: String) {
        // A background tab's bridge must not open a sheet over the page the user is looking at.
        if (tabId != _ui.value.activeTabId) return
        _imageTarget.value = null
        _linkTarget.value = LinkTarget(url, text)
    }

    override fun onImageLongPressed(
        tabId: String,
        src: String,
        link: String?,
        alt: String,
        dataUrl: String?,
    ) {
        if (tabId != _ui.value.activeTabId) return
        _linkTarget.value = null
        _imageTarget.value = ImageTarget(src, link, alt, dataUrl)
    }

    fun dismissLinkTarget() {
        _linkTarget.value = null
    }

    fun dismissImageTarget() {
        _imageTarget.value = null
    }

    /** Opens [url] in a new tab and switches to it, like the tab switcher's "+". */
    fun openLinkInNewTab(url: String) {
        _linkTarget.value = null
        newTab(url = normalize(url))
    }

    /** Opens the long-pressed image on its own, which is what "open image in new tab" means. */
    fun openImageInNewTab(url: String) {
        _imageTarget.value = null
        newTab(url = url)
    }

    /**
     * Hands the long-pressed image to DownloadManager.
     *
     * Returns false when the request is rejected, so the sheet can say so instead of closing on
     * an action that did nothing. The image is fetched with the tab's own user agent, because a
     * CDN that served the picture to the page will refuse a bare browser-version request.
     */
    fun downloadImage(url: String): Boolean {
        _imageTarget.value = null
        val userAgent = activeWebView()?.settings?.userAgentString
        val id = Downloads.enqueue(appContext, url, userAgent, null, null) ?: return false
        if (incognito) return true
        store.addDownload(
            DownloadEntry(
                id = id,
                url = url,
                fileName = Downloads.fileName(url, null, null),
                mimeType = ImageTransfer.guessMimeType(url),
                status = DownloadManager.STATUS_PENDING,
                bytesDownloaded = 0L,
                totalBytes = 0L,
                startedAt = System.currentTimeMillis(),
            )
        )
        return true
    }

    /** The user agent the active tab sends; image fetches must match the page's own requests. */
    fun userAgent(): String? = activeWebView()?.settings?.userAgentString

    /** URL of the page on screen, used as the `Referer` for image fetches. */
    fun currentUrl(): String? = _ui.value.activeTab?.page?.url

    // ---------------------------------------------------------------- autofill

    /**
     * Called from the page when a login form appears or its password box takes focus.
     *
     * The page only reports the event; whether anything is offered is decided here, from the
     * vault and the setting, so a page cannot ask for credentials by claiming to have a form.
     */
    fun onLoginFieldDetected(tabId: String) {
        if (tabId != _ui.value.activeTabId) return
        _fillOffer.value = offerForActiveTab()
    }

    /**
     * Called from the page when the login form it reported has left the document.
     *
     * This is the half that keeps the bar honest on single-page sites: signing in swaps the login
     * view for a dashboard without a navigation, so nothing else would ever take the offer away.
     * A tab that is not on screen cannot hide the bar of the tab that is.
     */
    fun onLoginFieldGone(tabId: String) {
        if (tabId != _ui.value.activeTabId) return
        _fillOffer.value = null
    }

    /**
     * Drops the fill bar and asks the tab on screen whether *it* has a login form.
     *
     * The offer is derived state — the vault plus this document — so it cannot travel: not from
     * one tab to the next, and not from one page in a tab to the next. Asking the page is what
     * makes the bar come back when the user returns to a sign-in page they left: the script
     * answers with what is on screen now, not with what it saw when the document first loaded.
     */
    private fun reofferFillForActiveTab() {
        _fillOffer.value = null
        if (incognito) return
        if (!settingsRepo.current.autofillPasswords) return
        val view = activeWebView() ?: return
        BrowseWebView.probeLoginForm(view)
    }

    private fun offerForActiveTab(): FillOffer? {
        if (incognito) return null
        if (!settingsRepo.current.autofillPasswords) return null
        val store = vault ?: return null
        val tabId = _ui.value.activeTabId ?: return null
        val url = views[tabId]?.url ?: _ui.value.activeTab?.page?.url ?: return null
        if (!url.startsWith("http")) return null
        val matches = store.entries.value.filter { it.isUsable && LoginOrigin.matches(url, it.url) }
        if (matches.isEmpty()) return null
        return FillOffer(host = LoginOrigin.host(url).orEmpty(), credentials = matches)
    }

    /**
     * Writes [credential] into the page's login form, and signs in when the user asked for it.
     *
     * The origin is checked again here rather than trusted from the offer: a redirect or a
     * `history.pushState` between the tap and this call would otherwise fill the credentials
     * into whatever document happened to be on screen.
     *
     * `submit` is read from the settings at this moment, not passed in by the bar: the press is
     * the part with consequences, so the decision stays next to the code that performs it.
     */
    fun fillCredential(credential: Credential) {
        _fillOffer.value = null
        val view = activeWebView() ?: return
        val url = view.url ?: return
        if (!LoginOrigin.matches(url, credential.url)) return
        // JSONObject.quote escapes the values as JavaScript string literals, so quotes,
        // backslashes and newlines in a password cannot break out of the call.
        val script = "(function(){try{var f=window.__browseAutofillFill;return f?f(" +
            JSONObject.quote(credential.username) + "," +
            JSONObject.quote(credential.password) + "," +
            (if (settingsRepo.current.signInAfterFill) "true" else "false") +
            "):false;}catch(e){return false;}})();"
        view.evaluateJavascript(script, null)
    }

    fun dismissFillOffer() {
        _fillOffer.value = null
    }

    // ------------------------------------------------------------------ saving

    /**
     * Called from the page when a login form is submitted.
     *
     * The page hands over the pair; nothing is kept unless the user says so, and the rules that
     * decide whether the question is even worth asking live in [SaveProposalRules]. The question
     * is filed against the tab, so the redirect that follows a successful sign-in cannot dismiss
     * it — see [SaveOffers].
     */
    fun onCredentialsSubmitted(tabId: String, username: String, password: String) {
        if (tabId != _ui.value.activeTabId) return
        if (incognito) return
        val vaultStore = vault ?: return
        val url = views[tabId]?.url ?: _ui.value.activeTab?.page?.url
        val proposal = SaveProposalRules.decide(
            pageUrl = url,
            username = username,
            password = password,
            enabled = settingsRepo.current.savePasswordPrompts,
            existing = vaultStore.entries.value,
            declinedHosts = store.declinedSaveHosts.value,
        ) ?: return
        saveOffers.put(tabId, proposal)
        publishSaveOffer()
    }

    /**
     * Writes the offered login into the vault.
     *
     * An existing login for the same site and username is updated in place, so a changed
     * password replaces the old one instead of adding a second entry that would fill the same
     * form twice. The URL stored is the page's origin rather than its full address: the login
     * belongs to `https://example.com`, not to the sign-in page's query string.
     */
    fun saveOfferedPassword() {
        val tabId = _ui.value.activeTabId ?: return
        val offer = saveOffers.take(tabId) ?: return
        publishSaveOffer()
        val vaultStore = vault ?: return
        if (incognito) return
        val existing = vaultStore.entries.value.firstOrNull { entry ->
            entry.isUsable && entry.username == offer.username &&
                LoginOrigin.matches(offer.origin, entry.url)
        }
        val credential = existing?.copy(
            password = offer.password,
            url = offer.origin,
            updatedAt = System.currentTimeMillis(),
        ) ?: Credential(
            id = UUID.randomUUID().toString(),
            title = offer.host,
            username = offer.username,
            password = offer.password,
            url = offer.origin,
        )
        vaultStore.upsert(credential)
    }

    /** "Never for this site": remembered, so the prompt cannot nag on every sign-in. */
    fun declinePasswordSave() {
        val tabId = _ui.value.activeTabId ?: return
        val offer = saveOffers.take(tabId) ?: return
        publishSaveOffer()
        store.declineSaveOn(offer.host)
    }

    fun dismissSaveOffer() {
        val tabId = _ui.value.activeTabId ?: return
        saveOffers.forget(tabId)
        publishSaveOffer()
    }

    /** Shows the save prompt that belongs to the tab on screen, if it has one open. */
    private fun publishSaveOffer() {
        _saveOffer.value = _ui.value.activeTabId?.let { saveOffers.of(it) }
    }

    // ---------------------------------------------------------------- WebViews

    /** Called from the AndroidView factory; reuses the tab's WebView across recompositions. */
    fun attachWebView(tabId: String): WebView {
        val view = views[tabId] ?: createView(tabId)
        (view.parent as? ViewGroup)?.removeView(view)
        view.onResume()
        return view
    }

    fun detachWebView(tabId: String, view: WebView) {
        runCatching {
            (view.parent as? ViewGroup)?.removeView(view)
            view.onPause()
        }
    }

    @Suppress("DEPRECATION")
    private fun createView(tabId: String): WebView {
        val record = _ui.value.tabs.firstOrNull { it.record.id == tabId }?.record
        // A restored tab re-asks the network for its document instead of taking whatever is
        // cached under that URL. The cache is keyed by URL, not by user agent, so a tab that was
        // switched to the desktop site and back can hold the *desktop* document for a URL it now
        // wants as mobile — which is what replayed the desktop layout for a moment on the first
        // launch after a mode switch. Subresources still come from the cache; this is one
        // document per tab the user actually opens.
        val target = record?.url?.takeIf { it.isNotBlank() }
        val freshStart = target != null
        val view = BrowseWebView.create(
            context = context,
            settings = settingsRepo.current,
            desktopMode = record?.desktop == true,
            client = BrowseClient(tabId, this),
            chromeClient = chromeClient,
            downloadListener = { url, userAgent, contentDisposition, mimeType, contentLength ->
                onDownload(tabId, url, userAgent, contentDisposition, mimeType, contentLength)
            },
            onLinkLongPress = { url, text -> onLinkLongPressed(tabId, url, text) },
            onImageLongPress = { src, link, alt, bytes ->
                onImageLongPressed(tabId, src, link, alt, bytes)
            },
            onLoginFieldDetected = { onLoginFieldDetected(tabId) },
            onLoginFieldGone = { onLoginFieldGone(tabId) },
            onCredentialsSubmitted = { username, password ->
                onCredentialsSubmitted(tabId, username, password)
            },
            onPageTouch = { _pageTouch.tryEmit(Unit) },
        )
        // Only the tab on screen owns the counter: a background tab finishing a load must not
        // overwrite the count for the page the user is looking at.
        view.setFindListener { matchIndex, matchesCount, _ ->
            if (tabId != _ui.value.activeTabId) return@setFindListener
            val total = matchesCount.coerceAtLeast(0)
            _find.value = _find.value.copy(
                current = if (total == 0) 0 else (matchIndex + 1).coerceIn(1, total),
                total = total,
            )
        }
        views[tabId] = view
        if (freshStart) {
            freshResponseTabs += tabId
            view.settings.cacheMode = WebSettings.LOAD_NO_CACHE
        }
        target?.let { view.loadUrl(it) }
        return view
    }

    /** Creates a tab and its WebView for `window.open` / `target=_blank`. */
    private fun openPopup(): WebView {
        // A pinned web app has no tab strip, so a `window.open` target reuses its one window
        // instead of creating a tab the user would have no way to reach.
        if (startUrl != null) {
            views[_ui.value.activeTabId]?.let { return it }
        }
        val record = TabRecord(id = UUID.randomUUID().toString(), url = null)
        _ui.value = _ui.value.copy(
            tabs = _ui.value.tabs + TabUi(record, PageState()),
            activeTabId = record.id,
        )
        val view = createView(record.id)
        persistTabs()
        return view
    }

    // ------------------------------------------------------------- PageHost

    override fun currentSettings(): AppSettings = settingsRepo.current

    override fun onNavigationIntent(tabId: String, url: String) {
        applyRememberedDesktop(tabId, url)
    }

    /**
     * Applies the remembered desktop choice for [url]'s host to [tabId]; true when it changed.
     *
     * Only the "desktop" choice is remembered, so a host with no entry inherits whatever the tab
     * is already showing — following a link inside one site keeps the mode you chose for it, and
     * a link to a different site starts from that site's own default.
     */
    private fun applyRememberedDesktop(tabId: String, url: String): Boolean {
        if (incognito) return false
        val host = DesktopSites.hostOf(url) ?: return false
        if (!store.desktopSites.value.contains(host)) return false
        val record = _ui.value.tabs.firstOrNull { it.record.id == tabId }?.record ?: return false
        if (record.desktop) return false
        updateTab(tabId) { it.copy(record = it.record.copy(desktop = true)) }
        views[tabId]?.let { BrowseWebView.applyUserAgent(context, it, settingsRepo.current, true) }
        return true
    }

    override fun onPageStarted(tabId: String, url: String) {
        if (!url.startsWith("http")) return
        updateTab(tabId) {
            it.copy(
                record = it.record.copy(url = url),
                page = it.page.copy(url = url, loading = true, progress = 0, error = null),
            )
        }
        // A server redirect, a form post or a script navigation never passes through
        // shouldOverrideUrlLoading, so the remembered desktop choice is applied here as well. The
        // document has already been requested under the old identity, so it is asked for again
        // once — the flag is written before the reload, which is what stops that from looping.
        if (applyRememberedDesktop(tabId, url)) {
            views[tabId]?.let { view ->
                freshResponseTabs += tabId
                view.settings.cacheMode = WebSettings.LOAD_NO_CACHE
                view.loadUrl(url)
            }
        }
        // The match counter described the previous document; keeping it while the new one loads
        // would show "7 of 312" for a page that has not been searched yet.
        if (tabId == _ui.value.activeTabId && _find.value.active) {
            _find.value = _find.value.copy(current = 0, total = 0)
        }
        // The offers belonged to the document that is being replaced — except the save prompt,
        // which belongs to the tab: a login that works is followed by a redirect, and dropping the
        // question on that navigation is how the Save button used to vanish before it was read.
        if (tabId == _ui.value.activeTabId) {
            _fillOffer.value = null
        }
    }

    override fun onPageCommitted(tabId: String, view: WebView, url: String) {
        updateTab(tabId) {
            it.copy(page = it.page.copy(url = url, loading = true, error = null))
        }
        endFreshResponse(tabId)
    }

    override fun onPageFinished(tabId: String, view: WebView, url: String) {
        val title = view.title.orEmpty()
        updateTab(tabId) {
            val nextUrl = if (url.startsWith("http")) url else it.record.url
            it.copy(
                record = it.record.copy(url = nextUrl, title = title.ifBlank { it.record.title }),
                page = it.page.copy(
                    url = url,
                    title = title.ifBlank { it.page.title },
                    loading = false,
                    progress = 100,
                    canGoBack = view.canGoBack(),
                    canGoForward = view.canGoForward(),
                ),
            )
        }
        if (!incognito && settingsRepo.current.saveBrowsingData && url.startsWith("http")) {
            store.addHistory(url, title.ifBlank { url })
        }
        // A navigation inside the same tab replaces the document, and with it every highlight.
        // Re-running the query keeps the bar's counter true to what is on screen.
        if (tabId == _ui.value.activeTabId && _find.value.active) {
            _find.value.query.takeIf { it.isNotEmpty() }?.let { view.findAllAsync(it) }
        }
        // The bar is asked again for the document that just arrived, which is what brings the
        // login offer back when the user returns to a sign-in page by Back, a reload or a
        // redirect — none of which re-raises it on their own, because the report that did came
        // from a document that is now gone.
        if (tabId == _ui.value.activeTabId) reofferFillForActiveTab()
        endFreshResponse(tabId)
        persistTabs()
    }

    override fun onHistoryChanged(tabId: String, view: WebView, url: String) {
        updateTab(tabId) {
            it.copy(
                record = if (url.startsWith("http")) it.record.copy(url = url) else it.record,
                page = it.page.copy(
                    url = url,
                    canGoBack = view.canGoBack(),
                    canGoForward = view.canGoForward(),
                ),
            )
        }
    }

    override fun onLoadError(tabId: String, error: PageError) {
        updateTab(tabId) {
            it.copy(page = it.page.copy(loading = false, error = error))
        }
        endFreshResponse(tabId)
    }

    override fun onRenderProcessGone(tabId: String) {
        // The renderer died (usually OOM). Drop the dead view; the generation bump makes
        // Compose attach a fresh one, which reloads the tab's URL.
        views.remove(tabId)?.let { view ->
            (view.parent as? ViewGroup)?.removeView(view)
            runCatching { view.destroy() }
        }
        _generation.value += 1
    }

    override fun onExternalScheme(url: String): Boolean {
        val intent = runCatching {
            if (url.startsWith("intent:")) {
                Intent.parseUri(url, Intent.URI_INTENT_SCHEME)
            } else {
                Intent(Intent.ACTION_VIEW, Uri.parse(url))
            }
        }.getOrNull() ?: return false
        return runCatching {
            launchIntent(intent)
            true
        }.getOrDefault(false)
    }

    override fun onDownload(
        tabId: String,
        url: String,
        userAgent: String?,
        contentDisposition: String?,
        mimeType: String?,
        contentLength: Long,
    ) {
        val id = Downloads.enqueue(appContext, url, userAgent, contentDisposition, mimeType) ?: return
        if (incognito) return
        store.addDownload(
            DownloadEntry(
                id = id,
                url = url,
                fileName = Downloads.fileName(url, contentDisposition, mimeType),
                mimeType = mimeType,
                status = DownloadManager.STATUS_PENDING,
                bytesDownloaded = 0L,
                totalBytes = contentLength.coerceAtLeast(0L),
                startedAt = System.currentTimeMillis(),
            )
        )
    }

    override fun cosmeticCssFor(url: String): String {
        val settings = settingsRepo.current
        if (!settings.cosmeticFiltering) return ""
        return FilterLists.cosmeticCss(url, settings.blockAds, settings.blockTrackers)
    }


    fun searchEngineName(): String = searchEngine().name

    private fun searchEngine() = SearchEngines.byId(settingsRepo.current.searchEngineId)


    // ----------------------------------------------------------------- groups

    fun createGroup(name: String, colorIndex: Int): String {
        val group = TabGroup(
            id = UUID.randomUUID().toString(),
            name = name.ifBlank { "Group ${_ui.value.groups.size + 1}" },
            colorIndex = colorIndex,
        )
        _ui.value = _ui.value.copy(groups = _ui.value.groups + group)
        persistGroups()
        return group.id
    }

    fun assignGroup(tabId: String, groupId: String?) {
        updateTab(tabId) { it.copy(record = it.record.copy(groupId = groupId)) }
        persistTabs()
    }

    fun removeGroup(groupId: String) {
        _ui.value = _ui.value.copy(
            groups = _ui.value.groups.filterNot { it.id == groupId },
            tabs = _ui.value.tabs.map { tab ->
                if (tab.record.groupId == groupId) tab.copy(record = tab.record.copy(groupId = null)) else tab
            },
        )
        persistGroups()
        persistTabs()
    }

    // ------------------------------------------------------------------ data

    fun clearHistory() = store.clearHistory()

    fun removeHistory(id: String) = store.removeHistory(id)

    fun clearBookmarks() = store.clearBookmarks()

    fun removeBookmark(id: String) = store.removeBookmark(id)

    fun refreshDownloads() {
        if (incognito) return
        scope.launch {
            val current = store.downloads.value
            if (current.isEmpty()) return@launch
            val updated = withContext(Dispatchers.IO) { Downloads.refresh(appContext, current) }
            store.updateDownloads(updated)
        }
    }

    fun openDownload(entry: DownloadEntry) = Downloads.open(context, entry)

    fun removeDownload(id: Long) = store.removeDownload(id)

    // --------------------------------------------------------------- previews

    /** Captures a small preview of every live tab for the tab switcher. */
    @Suppress("DEPRECATION")
    suspend fun capturePreviews() {
        if (views.isEmpty()) return
        withContext(Dispatchers.Main) {
            val dir = File(appContext.cacheDir, "previews").apply { mkdirs() }
            views.forEach { (tabId, view) ->
                if (view.width <= 0 || view.height <= 0) return@forEach
                runCatching {
                    val targetWidth = 360
                    val scale = targetWidth.toFloat() / view.width
                    val height = (view.height * scale).toInt().coerceAtLeast(1)
                    val bitmap = Bitmap.createBitmap(targetWidth, height, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(bitmap)
                    canvas.scale(scale, scale)
                    view.draw(canvas)
                    val file = File(dir, "$tabId.webp")
                    FileOutputStream(file).use { out ->
                        val format = if (Build.VERSION.SDK_INT >= 30) {
                            Bitmap.CompressFormat.WEBP_LOSSY
                        } else {
                            Bitmap.CompressFormat.WEBP
                        }
                        bitmap.compress(format, 60, out)
                    }
                    bitmap.recycle()
                    updateTab(tabId) { it.copy(record = it.record.copy(previewPath = file.absolutePath)) }
                }
            }
            persistTabs()
        }
    }

    // -------------------------------------------------------------- settings

    private fun onSettingsChanged(settings: AppSettings) {
        if (settings.webLanguage != appliedLanguage) {
            appliedLanguage = settings.webLanguage
            // Accept-Language is fixed when a WebView is created, so install the new
            // default locale and rebuild; the tabs reload with the new header.
            BrowserLocale.apply(BrowserLocale.resolve(settings.webLanguage))
            rebuildViews()
            return
        }
        val signature = settings.fingerprintSignature()
        if (signature != appliedSignature) {
            appliedSignature = signature
            rebuildViews()
            return
        }
        if (settings.autofillPasswords != appliedAutofill ||
            settings.savePasswordPrompts != appliedSavePassword
        ) {
            appliedAutofill = settings.autofillPasswords
            appliedSavePassword = settings.savePasswordPrompts
            if (settings.autofillPasswords || settings.savePasswordPrompts) {
                // Views created while both settings were off never ran the login-form script.
                views.values.forEach { BrowseWebView.applyAutofillScript(it) }
            } else {
                _fillOffer.value = null
                saveOffers.clear()
                publishSaveOffer()
            }
        }
        views.values.forEach { view ->
            BrowseWebView.applyCookiePolicy(view, settings)
            BrowseWebView.applySafeBrowsing(view, settings)
            BrowseWebView.applyTheme(view, settings)
        }
    }

    /**
     * Recreates every WebView so the new UA/client hints/document-start scripts apply.
     * The old views are retired for a moment instead of destroyed immediately: Compose is
     * still laying them out in this frame, and destroying a view mid-layout crashes.
     */
    private fun rebuildViews() {
        retired += views.values
        views.clear()
        _generation.value += 1
        scope.launch {
            delay(400)
            retired.forEach { view ->
                (view.parent as? ViewGroup)?.removeView(view)
                runCatching { view.destroy() }
            }
            retired.clear()
        }
    }

    // -------------------------------------------------------------- helpers

    private fun updateTab(tabId: String, transform: (TabUi) -> TabUi) {
        _ui.value = _ui.value.copy(
            tabs = _ui.value.tabs.map { if (it.record.id == tabId) transform(it) else it },
        )
    }

    /**
     * Ends the cache bypass installed for a mode switch, so the rest of that tab's browsing —
     * subresources, back and forward, every later page — is served from the disk cache again.
     * The commit, finish and error callbacks all call it; whichever arrives first wins.
     */
    private fun endFreshResponse(tabId: String) {
        if (freshResponseTabs.remove(tabId)) {
            views[tabId]?.settings?.cacheMode = WebSettings.LOAD_DEFAULT
        }
    }

    private fun persistTabs() {
        if (incognito || startUrl != null) return
        if (!settingsRepo.current.saveBrowsingData) return
        store.saveTabs(_ui.value.tabs.map { it.record })
    }

    private fun persistGroups() {
        if (incognito || startUrl != null) return
        store.saveGroups(_ui.value.groups)
    }
}
