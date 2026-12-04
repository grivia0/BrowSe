package dev.browse.browser.ui

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.Build
import android.os.Message
import android.view.ViewGroup
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import dev.browse.browser.data.AppSettings
import dev.browse.browser.data.BookmarkEntry
import dev.browse.browser.data.BrowserStore
import dev.browse.browser.data.BrowserUi
import dev.browse.browser.data.DownloadEntry
import dev.browse.browser.data.HistoryEntry
import dev.browse.browser.data.PageError
import dev.browse.browser.data.PageState
import dev.browse.browser.data.SearchEngines
import dev.browse.browser.data.SettingsRepository
import dev.browse.browser.data.TabGroup
import dev.browse.browser.data.TabRecord
import dev.browse.browser.data.TabUi
import dev.browse.browser.filter.FilterLists
import dev.browse.browser.web.BrowseClient
import dev.browse.browser.web.BrowseWebView
import dev.browse.browser.web.BrowserLocale
import dev.browse.browser.web.Downloads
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
) : PageHost {

    /** Non-null in a pinned web app: the single URL it renders, or null in the tabbed browser. */
    private val startUrl: String? = standaloneUrl

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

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
        _linkTarget.value = null
        val now = System.currentTimeMillis()
        _ui.value = _ui.value.copy(
            tabs = _ui.value.tabs.map {
                if (it.record.id == tabId) it.copy(record = it.record.copy(lastActiveAt = now)) else it
            },
            activeTabId = tabId,
        )
        persistTabs()
    }

    fun closeTab(tabId: String) {
        val closing = views.remove(tabId)
        freshResponseTabs -= tabId

        val remaining = _ui.value.tabs.filterNot { it.record.id == tabId }
        if (remaining.isEmpty()) {
            _ui.value = _ui.value.copy(tabs = emptyList(), activeTabId = null)
            newTab(url = null)
        } else {
            val activeId = if (_ui.value.activeTabId == tabId) {
                remaining.last().record.id
            } else {
                _ui.value.activeTabId
            }
            _ui.value = _ui.value.copy(tabs = remaining, activeTabId = activeId)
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
     */
    fun toggleDesktopMode() {
        val tabId = _ui.value.activeTabId ?: return
        val view = views[tabId] ?: return
        val enabled = !isDesktopMode()
        updateTab(tabId) { it.copy(record = it.record.copy(desktop = enabled)) }
        persistTabs()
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
        if (view != null) view.loadUrl(url) else createView(tabId)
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
        updateTab(tabId) {
            it.copy(record = it.record.copy(url = null, title = ""), page = PageState())
        }
        persistTabs()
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
        _linkTarget.value = LinkTarget(url, text)
    }

    fun dismissLinkTarget() {
        _linkTarget.value = null
    }

    /** Opens [url] in a new tab and switches to it, like the tab switcher's "+". */
    fun openLinkInNewTab(url: String) {
        _linkTarget.value = null
        newTab(url = normalize(url))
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
            onPageTouch = { _pageTouch.tryEmit(Unit) },
        )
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

    override fun onPageStarted(tabId: String, url: String) {
        if (!url.startsWith("http")) return
        updateTab(tabId) {
            it.copy(
                record = it.record.copy(url = url),
                page = it.page.copy(url = url, loading = true, progress = 0, error = null),
            )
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
