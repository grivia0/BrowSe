package dev.browse.browser.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.AddToHomeScreen
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.browse.browser.data.PageError
import dev.browse.browser.data.PageState
import dev.browse.browser.data.SettingsRepository
import dev.browse.browser.data.TabUi
import dev.browse.browser.data.vault.PasswordVault
import dev.browse.browser.filter.FilterLists
import dev.browse.browser.ui.theme.BrowSeTheme
import dev.browse.browser.ui.theme.ElevationLevels
import dev.browse.browser.ui.theme.Emphasized
import dev.browse.browser.ui.theme.ExpressiveMotion
import dev.browse.browser.web.ImageTransfer
import dev.browse.browser.web.WebAppShortcuts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.URI

/** Secondary screens that render on top of the browser chrome. */
enum class Panel { TABS, SETTINGS, HISTORY, BOOKMARKS, DOWNLOADS, PASSWORDS }

/** Address-bar text: host, unless the user asked for full URLs. */
fun displayUrl(url: String?, full: Boolean): String {
    if (url.isNullOrBlank()) return ""
    if (full) return url
    val host = runCatching { URI(url).host }.getOrNull() ?: return url
    return host.removePrefix("www.")
}

fun shareLink(context: Context, url: String?) {
    if (url.isNullOrBlank()) return
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, url)
    }
    runCatching { context.startActivity(Intent.createChooser(intent, "Share link")) }
}

/**
 * Copies [url] to the clipboard.
 *
 * Android 13 and newer draw their own "copied" confirmation next to the clipboard overlay, so
 * the toast is only added below that — otherwise the user sees the same message twice.
 */
fun copyLink(context: Context, url: String?) {
    if (url.isNullOrBlank()) return
    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText("Link", url))
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        Toast.makeText(context, "Link copied", Toast.LENGTH_SHORT).show()
    }
}


@Composable
fun BrowserScreen(
    controller: BrowserController,
    settingsRepo: SettingsRepository,
    /** Opens a new incognito session, starting at the given URL when one is provided. */
    onNewIncognito: ((String?) -> Unit)? = null,
    onCloseIncognito: (() -> Unit)? = null,
    /** Null in incognito, which must not touch stored credentials. */
    vault: PasswordVault? = null,
) {
    val ui by controller.ui.collectAsState()
    val settings by controller.settings.collectAsState()
    val generation by controller.generation.collectAsState()
    val bookmarks by controller.bookmarks.collectAsState()
    val history by controller.history.collectAsState()
    val downloads by controller.downloads.collectAsState()
    val linkTarget by controller.linkTarget.collectAsState()
    val imageTarget by controller.imageTarget.collectAsState()
    val fillOffer by controller.fillOffer.collectAsState()
    val saveOffer by controller.saveOffer.collectAsState()
    val find by controller.find.collectAsState()

    var panel by remember { mutableStateOf<Panel?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    var groupTarget by remember { mutableStateOf<String?>(null) }
    var confirmCloseIncognito by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()

    val active = ui.activeTab
    val page = active?.page ?: PageState()

    // Read through the collected bookmarks list rather than a store query: the star has to
    // flip on the same frame the bookmark is added or removed, and only flow-backed state
    // recomposes when the store changes.
    val bookmarked = page.url != null && bookmarks.any { it.url == page.url }

    /**
     * Runs one image-sheet action.
     *
     * "Copy image" and "Share image" need the bytes rather than the address, so they fetch
     * through [ImageTransfer] off the main thread — from the `src` for an http(s) or `data:`
     * image, and from the `data:` URL the page resolved a `blob:` to. Both degrade to the URL,
     * but only for an addressable image: an inline picture has no address to fall back to, so a
     * failed decode says so instead.
     */
    fun runImageAction(action: ImageAction, target: ImageTarget) {
        val link = target.link
        when (action) {
            ImageAction.OPEN_IN_NEW_TAB -> controller.openImageInNewTab(target.url)
            ImageAction.DOWNLOAD -> {
                if (!controller.downloadImage(target.url)) {
                    Toast.makeText(context, "This image cannot be downloaded", Toast.LENGTH_SHORT)
                        .show()
                }
            }
            ImageAction.COPY_ADDRESS -> {
                controller.dismissImageTarget()
                copyLink(context, target.url)
            }
            ImageAction.SEARCH_LENS -> {
                controller.dismissImageTarget()
                controller.openImageInNewTab(lensUrl(target.url))
            }
            ImageAction.OPEN_LINK -> link?.let {
                controller.dismissImageTarget()
                controller.loadInput(it)
            }
            ImageAction.OPEN_LINK_NEW_TAB -> link?.let {
                controller.dismissImageTarget()
                controller.openLinkInNewTab(it)
            }
            ImageAction.COPY_LINK -> link?.let {
                controller.dismissImageTarget()
                copyLink(context, it)
            }
            ImageAction.COPY_IMAGE, ImageAction.SHARE_IMAGE -> {
                val share = action == ImageAction.SHARE_IMAGE
                // An inline image is fed to the fetcher as its `data:` URL, which is the picture.
                val source = target.byteSource ?: return
                // A share sheet holding the address is still useful; one holding a `blob:` or a
                // megabyte of base64 is not, so only an http(s) image has that fallback.
                val address = target.url.takeIf { target.addressable }
                val userAgent = controller.userAgent()
                val referer = controller.currentUrl()
                controller.dismissImageTarget()
                scope.launch {
                    val image = withContext(Dispatchers.IO) {
                        ImageTransfer.fetch(context, source, userAgent, referer)
                    }
                    when {
                        image != null && share -> ImageTransfer.share(context, image)
                        image != null -> if (!ImageTransfer.copy(context, image)) {
                            Toast.makeText(context, "This image cannot be copied", Toast.LENGTH_SHORT)
                                .show()
                        }
                        share && address != null -> shareLink(context, address)
                        else -> Toast
                            .makeText(context, "This image cannot be copied", Toast.LENGTH_SHORT)
                            .show()
                    }
                }
            }
        }
    }

    BackHandler(enabled = panel != null) { panel = null }
    BackHandler(enabled = panel == null && page.canGoBack) { controller.goBack() }
    // Incognito has no tab to go back to: the last back press leaves the session.
    BackHandler(enabled = panel == null && !page.canGoBack && onCloseIncognito != null) {
        confirmCloseIncognito = true
    }
    // Registered last, so it wins over "back navigates the page" while the bar is open: the bar
    // is the top-most thing the user is working in.
    BackHandler(enabled = find.active) { controller.closeFind() }

    LaunchedEffect(panel) {
        if (panel == Panel.TABS) controller.capturePreviews()
    }

    // A tap on the page is invisible to Compose — the WebView consumes it — so the page reports
    // it instead. Closing search on that touch is what makes the field behave like an omnibox:
    // anything the user touches outside it ends the edit.
    LaunchedEffect(controller) {
        controller.pageTouch.collect { focusManager.clearFocus() }
    }

    BrowSeTheme(settings.themeMode, settings.dynamicColor) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                topBar = {
                    Column(Modifier.background(MaterialTheme.colorScheme.background)) {
                        BrowserTopBar(
                            page = page,
                            showFullUrl = settings.showFullUrl,
                            incognito = controller.incognito,
                            menuOpen = menuOpen,
                            onMenuOpenChange = { menuOpen = it },
                            onGo = controller::loadInput,
                            onReload = controller::reload,
                            onStop = controller::stopLoading,
                            isDesktop = active?.record?.desktop == true,
                            canIncognito = onNewIncognito != null,
                            onMenuAction = { action ->
                                menuOpen = false
                                when (action) {
                                    MenuAction.NEW_TAB -> controller.newTab()
                                    MenuAction.NEW_INCOGNITO -> onNewIncognito?.invoke(null)
                                    MenuAction.CLOSE_INCOGNITO -> confirmCloseIncognito = true
                                    MenuAction.BOOKMARKS -> panel = Panel.BOOKMARKS
                                    MenuAction.HISTORY -> panel = Panel.HISTORY
                                    MenuAction.DOWNLOADS -> panel = Panel.DOWNLOADS
                                    MenuAction.FIND_IN_PAGE -> controller.openFind()
                                    MenuAction.DESKTOP -> controller.toggleDesktopMode()
                                    MenuAction.ADD_TO_HOME -> {
                                        val url = page.url?.takeIf { it.startsWith("http") }
                                        if (url != null) {
                                            val message = when (
                                                WebAppShortcuts.pin(context, url, page.title)
                                            ) {
                                                WebAppShortcuts.Result.REQUESTED ->
                                                    "Confirm the shortcut on your home screen"
                                                WebAppShortcuts.Result.UNSUPPORTED ->
                                                    "This launcher does not support shortcuts"
                                                WebAppShortcuts.Result.INVALID ->
                                                    "This page cannot be added"
                                            }
                                            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                    MenuAction.SHARE -> shareLink(context, page.url)
                                    MenuAction.SETTINGS -> panel = Panel.SETTINGS
                                    MenuAction.CLOSE_TAB -> active?.let { controller.closeTab(it.record.id) }
                                }
                            },
                        )
                        if (find.active) {
                            FindBar(
                                state = find,
                                onQueryChange = controller::setFindQuery,
                                onPrevious = { controller.findNext(reverse = true) },
                                onNext = { controller.findNext() },
                                onClose = controller::closeFind,
                            )
                        }
                    }
                },
                bottomBar = {
                    Column {
                        saveOffer?.let { proposal ->
                            SavePasswordBar(
                                proposal = proposal,
                                onSave = controller::saveOfferedPassword,
                                onNever = controller::declinePasswordSave,
                                onDismiss = controller::dismissSaveOffer,
                            )
                        }
                        fillOffer?.let { offer ->
                            FillPasswordBar(
                                offer = offer,
                                onFill = controller::fillCredential,
                                onDismiss = controller::dismissFillOffer,
                                submitAfterFill = settings.signInAfterFill,
                            )
                        }
                        BrowserBottomBar(
                            page = page,
                            tabCount = ui.tabs.size,
                            bookmarked = bookmarked,
                            onBack = controller::goBack,
                            onForward = controller::goForward,
                            onHome = controller::goHome,
                            onTabs = { panel = Panel.TABS },
                            onBookmark = { controller.toggleBookmark() },
                        )
                    }
                },
            ) { padding ->
                // Both regions close an open address search on any tap: the page area (start
                // page, error overlay, download list) and the navigation bar. The tap still
                // reaches the button or row under the finger.
                Box(
                    Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .dismissTextFocusOnTap(),
                ) {
                    if (active == null) {
                        EmptyState("No tabs", "Open a tab to start browsing.")
                    } else if (active.record.url == null) {
                        NewTabPage(
                            settings = settings,
                            incognito = controller.incognito,
                            frequent = controller.frequentSites(),
                            searchEngineName = controller.searchEngineName(),
                            onSearch = controller::loadInput,
                            onOpen = { controller.loadInput(it) },
                        )
                    } else {
                        WebContent(controller = controller, tab = active, generation = generation)
                        if (page.loading) {
                            LinearProgressIndicator(
                                progress = { page.progress / 100f },
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = Color.Transparent,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .align(Alignment.TopCenter),
                            )
                        }
                        page.error?.let { error ->
                            ErrorOverlay(
                                error = error,
                                onRetry = controller::reload,
                                onHome = controller::goHome,
                            )
                        }
                    }
                }
            }

            when (panel) {
                Panel.TABS -> TabSwitcherScreen(
                    ui = ui,
                    onBack = { panel = null },
                    onSelect = {
                        controller.selectTab(it)
                        panel = null
                    },
                    onClose = controller::closeTab,
                    onNewTab = {
                        controller.newTab()
                        panel = null
                    },
                    onGroupTab = { groupTarget = it },
                    onUngroupTab = { controller.assignGroup(it, null) },
                )

                Panel.SETTINGS -> {
                    val filterStatus by FilterLists.status.collectAsState()
                    val blockedCount by FilterLists.blockedCount.collectAsState()
                    val filterRefresh by FilterLists.refresh.collectAsState()
                    SettingsScreen(
                        settings = settings,
                        repo = settingsRepo,
                        filterStatus = filterStatus,
                        blockedCount = blockedCount,
                        onBack = { panel = null },
                        onClearHistory = controller::clearHistory,
                        onClearBookmarks = controller::clearBookmarks,
                        onOpenHistory = { panel = Panel.HISTORY },
                        onOpenBookmarks = { panel = Panel.BOOKMARKS },
                        filterRefresh = filterRefresh,
                        onRefreshFilters = { FilterLists.requestRefresh(context) },
                        onRestoreFilters = { FilterLists.restoreBundled(context) },
                        onOpenPasswords = vault?.let { { panel = Panel.PASSWORDS } },
                    )
                }

                Panel.HISTORY -> HistoryScreen(
                    entries = history,
                    onBack = { panel = null },
                    onOpen = {
                        controller.loadInput(it)
                        panel = null
                    },
                    onRemove = controller::removeHistory,
                    onClear = controller::clearHistory,
                )

                Panel.BOOKMARKS -> BookmarksScreen(
                    entries = bookmarks,
                    onBack = { panel = null },
                    onOpen = {
                        controller.loadInput(it)
                        panel = null
                    },
                    onRemove = controller::removeBookmark,
                    onClear = controller::clearBookmarks,
                )

                Panel.DOWNLOADS -> DownloadsScreen(
                    entries = downloads,
                    onBack = { panel = null },
                    onOpen = controller::openDownload,
                    onRemove = controller::removeDownload,
                    onRefresh = controller::refreshDownloads,
                )

                Panel.PASSWORDS -> vault?.let { store ->
                    // The gate composes the vault only after the device unlock succeeds, and
                    // forgets it when the panel closes, so every visit asks again.
                    VaultUnlockGate(
                        enabled = settings.biometricVault,
                        onCancel = { panel = null },
                    ) {
                        PasswordScreen(vault = store, onBack = { panel = null })
                    }
                }

                null -> Unit
            }

            if (confirmCloseIncognito && onCloseIncognito != null) {
                AlertDialog(
                    onDismissRequest = { confirmCloseIncognito = false },
                    title = { Text("Close incognito?") },
                    text = {
                        Text("Tabs, cookies and site data from this session will be deleted.")
                    },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                confirmCloseIncognito = false
                                onCloseIncognito()
                            }
                        ) { Text("Close") }
                    },
                    dismissButton = {
                        TextButton(onClick = { confirmCloseIncognito = false }) {
                            Text("Cancel")
                        }
                    },
                )
            }

            groupTarget?.let { tabId ->
                GroupPickerDialog(
                    groups = ui.groups,
                    onDismiss = { groupTarget = null },
                    onPick = { groupId ->
                        controller.assignGroup(tabId, groupId)
                        groupTarget = null
                    },
                    onCreate = { name, colorIndex ->
                        val id = controller.createGroup(name, colorIndex)
                        controller.assignGroup(tabId, id)
                        groupTarget = null
                    },
                )
            }

            linkTarget?.let { target ->
                LinkMenuSheet(
                    target = target,
                    onDismiss = controller::dismissLinkTarget,
                    onOpen = { url ->
                        controller.dismissLinkTarget()
                        controller.loadInput(url)
                    },
                    onOpenInNewTab = controller::openLinkInNewTab,
                    onOpenIncognito = onNewIncognito?.let { open ->
                        { url ->
                            controller.dismissLinkTarget()
                            open(url)
                        }
                    },
                    onCopy = { url ->
                        controller.dismissLinkTarget()
                        copyLink(context, url)
                    },
                    onShare = { url ->
                        controller.dismissLinkTarget()
                        shareLink(context, url)
                    },
                )
            }

            imageTarget?.let { target ->
                ImageMenuSheet(
                    target = target,
                    pageHost = displayUrl(controller.currentUrl(), full = false),
                    onDismiss = controller::dismissImageTarget,
                    onAction = { action -> runImageAction(action, target) },
                )
            }
        }
    }
}

/**
 * Google Lens' reverse-image search, addressed by URL.
 *
 * Lens is the one image action that needs an outside service, which is why it sits last in the
 * sheet and is named after that service: the user who taps it knows where the picture's address
 * is going.
 */
internal fun lensUrl(imageUrl: String): String =
    "https://lens.google.com/uploadbyurl?url=" + Uri.encode(imageUrl)

private enum class MenuAction {
    NEW_TAB,
    NEW_INCOGNITO,
    CLOSE_INCOGNITO,
    BOOKMARKS,
    HISTORY,
    DOWNLOADS,
    FIND_IN_PAGE,
    DESKTOP,
    ADD_TO_HOME,
    SHARE,
    SETTINGS,
    CLOSE_TAB,
}

@Composable
private fun BrowserTopBar(
    page: PageState,
    showFullUrl: Boolean,
    incognito: Boolean,
    menuOpen: Boolean,
    onMenuOpenChange: (Boolean) -> Unit,
    onGo: (String) -> Unit,
    onReload: () -> Unit,
    onStop: () -> Unit,
    isDesktop: Boolean,
    canIncognito: Boolean,
    onMenuAction: (MenuAction) -> Unit,
) {
    // Painted explicitly instead of relying on the Scaffold: this strip must never show the
    // window (or WebView) background, not even for the frame where the IME resizes the window.
    Column(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
    ) {
        // The search bar grows into the space the page actions occupy while the field is
        // focused — that is the expressive search behaviour: the container widens instead of
        // being covered. Its 56dp height is constant in both states, so focusing cannot resize
        // the WebView vertically. Both transitions use the theme's spring specs: the width
        // change is spatial (it moves geometry) and the fade is an effects spring.
        var addressFocused by remember { mutableStateOf(false) }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (incognito) {
                FilledTonalIconButton(
                    onClick = { onMenuAction(MenuAction.CLOSE_INCOGNITO) },
                    modifier = Modifier.size(40.dp),
                ) {
                    Icon(
                        Icons.Filled.VisibilityOff,
                        contentDescription = "Close incognito session",
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            AddressBar(
                fullUrl = page.url,
                display = displayUrl(page.url, showFullUrl),
                placeholder = "Search or type URL",
                onGo = onGo,
                modifier = Modifier.weight(1f),
                onFocusChange = { addressFocused = it },
            )
            AnimatedVisibility(
                visible = !addressFocused,
                enter = fadeIn(ExpressiveMotion.defaultEffectsSpec()) +
                    expandHorizontally(ExpressiveMotion.defaultSpatialSpec()),
                exit = fadeOut(ExpressiveMotion.fastEffectsSpec()) +
                    shrinkHorizontally(ExpressiveMotion.fastSpatialSpec()),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    IconButton(onClick = { if (page.loading) onStop() else onReload() }) {
                        Icon(
                            if (page.loading) Icons.Filled.Close else Icons.Filled.Refresh,
                            contentDescription = if (page.loading) "Stop loading" else "Reload",
                        )
                    }
                    BrowserMenu(
                        page = page,
                        expanded = menuOpen,
                        onOpen = { onMenuOpenChange(true) },
                        onDismiss = { onMenuOpenChange(false) },
                        incognito = incognito,
                        isDesktop = isDesktop,
                        canIncognito = canIncognito,
                        onAction = onMenuAction,
                    )
                }
            }
        }
    }
}


/**
 * The overflow menu for the page and browser actions.
 *
 * Material guidance puts overflow *actions* in a menu rather than laying them out in the app
 * bar, so the bar itself carries only the address/search container plus two page actions:
 * reload/stop and this menu button. Both of them collapse when the address field takes focus,
 * which is the one moment the bar needs the full width for typing.
 */
@Composable
private fun BrowserMenu(
    page: PageState,
    expanded: Boolean,
    onOpen: () -> Unit,
    onDismiss: () -> Unit,
    incognito: Boolean,
    isDesktop: Boolean,
    canIncognito: Boolean,
    onAction: (MenuAction) -> Unit,
) {
    Box {
        IconButton(onClick = onOpen) {
            Icon(Icons.Filled.MoreVert, contentDescription = "Menu")
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = onDismiss,
            // The M3 menu roles spelled out: a `surface container` fill (tone, not elevation
            // overlay), the extra-small corner of the menu spec, and shadow for the floating
            // window. Grouping is carried by the dividers below.
            shape = MaterialTheme.shapes.extraSmall,
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            tonalElevation = ElevationLevels.level2,
            shadowElevation = ElevationLevels.level3,
        ) {
            DropdownMenuItem(
                text = { Text("New tab") },
                leadingIcon = { Icon(Icons.Filled.Add, contentDescription = null) },
                onClick = { onAction(MenuAction.NEW_TAB) },
            )
            if (canIncognito) {
                DropdownMenuItem(
                    text = { Text("New incognito tab") },
                    leadingIcon = { Icon(Icons.Filled.VisibilityOff, contentDescription = null) },
                    onClick = { onAction(MenuAction.NEW_INCOGNITO) },
                )
            }
            if (incognito) {
                DropdownMenuItem(
                    text = { Text("Close incognito") },
                    leadingIcon = { Icon(Icons.Filled.VisibilityOff, contentDescription = null) },
                    onClick = { onAction(MenuAction.CLOSE_INCOGNITO) },
                )
            }
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text("Bookmarks") },
                leadingIcon = { Icon(Icons.Filled.Bookmarks, contentDescription = null) },
                onClick = { onAction(MenuAction.BOOKMARKS) },
            )
            DropdownMenuItem(
                text = { Text("History") },
                leadingIcon = { Icon(Icons.Filled.History, contentDescription = null) },
                onClick = { onAction(MenuAction.HISTORY) },
            )
            DropdownMenuItem(
                text = { Text("Downloads") },
                leadingIcon = { Icon(Icons.Filled.Download, contentDescription = null) },
                onClick = { onAction(MenuAction.DOWNLOADS) },
            )
            DropdownMenuItem(
                text = { Text("Find in page") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                enabled = page.url?.startsWith("http") == true,
                onClick = { onAction(MenuAction.FIND_IN_PAGE) },
            )
            HorizontalDivider()
            DropdownMenuItem(
                text = {
                    Text(if (isDesktop) "Request mobile site" else "Request desktop site")
                },
                // The icon carries the state as well as the label: a phone glyph next to
                // "Request mobile site" makes the way back obvious without reading the row.
                leadingIcon = {
                    Icon(
                        if (isDesktop) Icons.Filled.Smartphone else Icons.Filled.DesktopWindows,
                        contentDescription = null,
                    )
                },
                enabled = page.url?.startsWith("http") == true,
                onClick = { onAction(MenuAction.DESKTOP) },
            )
            DropdownMenuItem(
                text = { Text("Add to home screen") },
                leadingIcon = {
                    Icon(Icons.AutoMirrored.Filled.AddToHomeScreen, contentDescription = null)
                },
                enabled = page.url?.startsWith("http") == true,
                onClick = { onAction(MenuAction.ADD_TO_HOME) },
            )
            DropdownMenuItem(
                text = { Text("Share") },
                enabled = page.url?.startsWith("http") == true,
                leadingIcon = { Icon(Icons.Filled.Share, contentDescription = null) },
                onClick = { onAction(MenuAction.SHARE) },
            )
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text("Settings") },
                leadingIcon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                onClick = { onAction(MenuAction.SETTINGS) },
            )
            DropdownMenuItem(
                text = { Text("Close tab") },
                leadingIcon = { Icon(Icons.Filled.Close, contentDescription = null) },
                onClick = { onAction(MenuAction.CLOSE_TAB) },
            )
        }
    }
}

/**
 * The page actions, as a Material 3 bottom app bar.
 *
 * The bar belongs to the navigation region, so it takes the `surface container` role across the
 * full window width: a container tone is what separates navigation from content, and a
 * full-bleed bar keeps the chrome reading as the frame around the page instead of a pill
 * hovering over it. The actions are weighted evenly, and the tab counter is the single
 * emphasized action (tonal icon button) so the row has one focal point rather than five
 * equally weighted buttons.
 */
@Composable
private fun BrowserBottomBar(
    page: PageState,
    tabCount: Int,
    bookmarked: Boolean,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onHome: () -> Unit,
    onTabs: () -> Unit,
    onBookmark: () -> Unit,
) {
    BottomAppBar(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = ElevationLevels.level1,
        contentPadding = PaddingValues(horizontal = 4.dp),
        modifier = Modifier.dismissTextFocusOnTap(),
    ) {
        BottomAction {
            IconButton(onClick = onBack, enabled = page.canGoBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
        }
        BottomAction {
            IconButton(onClick = onForward, enabled = page.canGoForward) {
                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Forward")
            }
        }
        BottomAction {
            IconButton(onClick = onHome) {
                Icon(Icons.Filled.Home, contentDescription = "Start page")
            }
        }
        BottomAction {
            IconButton(onClick = onBookmark, enabled = page.url?.startsWith("http") == true) {
                Icon(
                    if (bookmarked) Icons.Filled.Star else Icons.Filled.StarBorder,
                    contentDescription = if (bookmarked) "Remove bookmark" else "Add bookmark",
                )
            }
        }
        BottomAction {
            FilledTonalIconButton(onClick = onTabs) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .border(
                            2.dp,
                            MaterialTheme.colorScheme.onSecondaryContainer,
                            RoundedCornerShape(7.dp),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(tabCount.toString(), style = Emphasized.labelMedium)
                }
            }
        }
    }
}

/**
 * One evenly weighted slot in the bottom app bar.
 *
 * The weight sits on a wrapper rather than on the icon button, so each action gets an equal
 * share of the width while the button keeps its 48dp touch target.
 */
@Composable
private fun RowScope.BottomAction(content: @Composable () -> Unit) {
    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { content() }
}

@Composable
internal fun WebContent(controller: BrowserController, tab: TabUi, generation: Int) {
    key(tab.record.id, generation) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { controller.attachWebView(tab.record.id) },
            onRelease = { controller.detachWebView(tab.record.id, it) },
        )
    }
}

@Composable
private fun ErrorOverlay(error: PageError, onRetry: () -> Unit, onHome: () -> Unit) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            // A tonal circle behind the icon: the error state is a hero moment, and the
            // container tone keeps the 48dp glyph from floating unanchored on the page.
            Surface(
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(96.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Filled.Warning,
                        contentDescription = null,
                        modifier = Modifier.size(40.dp),
                    )
                }
            }
            Text(
                "This page could not load",
                style = Emphasized.headlineSmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 24.dp),
            )
            Text(
                "${error.description} (${error.code})",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp),
            )
            error.failingUrl?.let { failed ->
                Text(
                    failed,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            Row(
                modifier = Modifier.padding(top = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Button(onClick = onRetry) { Text("Try again") }
                OutlinedButton(onClick = onHome) { Text("Start page") }
            }
        }
    }
}

