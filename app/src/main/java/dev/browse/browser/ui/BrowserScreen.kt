package dev.browse.browser.ui

import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.browse.browser.data.PageError
import dev.browse.browser.data.PageState
import dev.browse.browser.data.SettingsRepository
import dev.browse.browser.data.TabUi
import dev.browse.browser.filter.FilterLists
import dev.browse.browser.ui.theme.BrowSeTheme
import java.net.URI

/** Secondary screens that render on top of the browser chrome. */
enum class Panel { TABS, SETTINGS, HISTORY, BOOKMARKS, DOWNLOADS }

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


@Composable
fun BrowserScreen(
    controller: BrowserController,
    settingsRepo: SettingsRepository,
    onNewIncognito: (() -> Unit)? = null,
    onCloseIncognito: (() -> Unit)? = null,
) {
    val ui by controller.ui.collectAsState()
    val settings by controller.settings.collectAsState()
    val generation by controller.generation.collectAsState()
    val bookmarks by controller.bookmarks.collectAsState()
    val history by controller.history.collectAsState()
    val downloads by controller.downloads.collectAsState()

    var panel by remember { mutableStateOf<Panel?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    var groupTarget by remember { mutableStateOf<String?>(null) }
    var confirmCloseIncognito by remember { mutableStateOf(false) }
    val context = LocalContext.current

    val active = ui.activeTab
    val page = active?.page ?: PageState()

    BackHandler(enabled = panel != null) { panel = null }
    BackHandler(enabled = panel == null && page.canGoBack) { controller.goBack() }
    // Incognito has no tab to go back to: the last back press leaves the session.
    BackHandler(enabled = panel == null && !page.canGoBack && onCloseIncognito != null) {
        confirmCloseIncognito = true
    }

    LaunchedEffect(panel) {
        if (panel == Panel.TABS) controller.capturePreviews()
    }

    BrowSeTheme(settings.themeMode, settings.dynamicColor) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                topBar = {
                    BrowserTopBar(
                        page = page,
                        showFullUrl = settings.showFullUrl,
                        incognito = controller.incognito,
                        menuOpen = menuOpen,
                        onMenuOpenChange = { menuOpen = it },
                        onGo = controller::loadInput,
                        onReload = controller::reload,
                        onStop = controller::stopLoading,
                        isDesktop = controller.isDesktopMode(),
                        canIncognito = onNewIncognito != null,
                        onMenuAction = { action ->
                            menuOpen = false
                            when (action) {
                                MenuAction.NEW_TAB -> controller.newTab()
                                MenuAction.NEW_INCOGNITO -> onNewIncognito?.invoke()
                                MenuAction.CLOSE_INCOGNITO -> confirmCloseIncognito = true
                                MenuAction.BOOKMARKS -> panel = Panel.BOOKMARKS
                                MenuAction.HISTORY -> panel = Panel.HISTORY
                                MenuAction.DOWNLOADS -> panel = Panel.DOWNLOADS
                                MenuAction.DESKTOP -> controller.toggleDesktopMode()
                                MenuAction.SHARE -> shareLink(context, page.url)
                                MenuAction.SETTINGS -> panel = Panel.SETTINGS
                                MenuAction.CLOSE_TAB -> active?.let { controller.closeTab(it.record.id) }
                            }
                        },
                    )
                },
                bottomBar = {
                    BrowserBottomBar(
                        page = page,
                        tabCount = ui.tabs.size,
                        bookmarked = controller.isBookmarked(),
                        onBack = controller::goBack,
                        onForward = controller::goForward,
                        onHome = controller::goHome,
                        onTabs = { panel = Panel.TABS },
                        onBookmark = { controller.toggleBookmark() },
                    )
                },
            ) { padding ->
                Box(Modifier.fillMaxSize().padding(padding)) {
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
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(3.dp)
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
        }
    }
}

private enum class MenuAction {
    NEW_TAB,
    NEW_INCOGNITO,
    CLOSE_INCOGNITO,
    BOOKMARKS,
    HISTORY,
    DOWNLOADS,
    DESKTOP,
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
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (incognito) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.padding(end = 6.dp).size(36.dp),
                ) {
                    IconButton(onClick = { onMenuAction(MenuAction.CLOSE_INCOGNITO) }) {
                        Icon(
                            Icons.Filled.VisibilityOff,
                            contentDescription = "Close incognito session",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
            AddressBar(
                fullUrl = page.url,
                display = displayUrl(page.url, showFullUrl),
                placeholder = "Search or type URL",
                onGo = onGo,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { if (page.loading) onStop() else onReload() }) {
                Icon(
                    if (page.loading) Icons.Filled.Close else Icons.Filled.Refresh,
                    contentDescription = if (page.loading) "Stop loading" else "Reload",
                )
            }
            Box {
                IconButton(onClick = { onMenuOpenChange(true) }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "Menu")
                }
                DropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { onMenuOpenChange(false) },
                ) {
                    DropdownMenuItem(
                        text = { Text("New tab") },
                        leadingIcon = { Icon(Icons.Filled.Add, contentDescription = null) },
                        onClick = { onMenuAction(MenuAction.NEW_TAB) },
                    )
                    if (canIncognito) {
                        DropdownMenuItem(
                            text = { Text("New incognito tab") },
                            leadingIcon = { Icon(Icons.Filled.VisibilityOff, contentDescription = null) },
                            onClick = { onMenuAction(MenuAction.NEW_INCOGNITO) },
                        )
                    }
                    if (incognito) {
                        DropdownMenuItem(
                            text = { Text("Close incognito") },
                            leadingIcon = { Icon(Icons.Filled.VisibilityOff, contentDescription = null) },
                            onClick = { onMenuAction(MenuAction.CLOSE_INCOGNITO) },
                        )
                    }
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text("Bookmarks") },
                        leadingIcon = { Icon(Icons.Filled.Bookmarks, contentDescription = null) },
                        onClick = { onMenuAction(MenuAction.BOOKMARKS) },
                    )
                    DropdownMenuItem(
                        text = { Text("History") },
                        leadingIcon = { Icon(Icons.Filled.History, contentDescription = null) },
                        onClick = { onMenuAction(MenuAction.HISTORY) },
                    )
                    DropdownMenuItem(
                        text = { Text("Downloads") },
                        leadingIcon = { Icon(Icons.Filled.Download, contentDescription = null) },
                        onClick = { onMenuAction(MenuAction.DOWNLOADS) },
                    )
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text(if (isDesktop) "Request mobile site" else "Request desktop site") },
                        leadingIcon = { Icon(Icons.Filled.DesktopWindows, contentDescription = null) },
                        onClick = { onMenuAction(MenuAction.DESKTOP) },
                    )
                    DropdownMenuItem(
                        text = { Text("Share") },
                        enabled = page.url?.startsWith("http") == true,
                        leadingIcon = { Icon(Icons.Filled.Share, contentDescription = null) },
                        onClick = { onMenuAction(MenuAction.SHARE) },
                    )
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text("Settings") },
                        leadingIcon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                        onClick = { onMenuAction(MenuAction.SETTINGS) },
                    )
                    DropdownMenuItem(
                        text = { Text("Close tab") },
                        leadingIcon = { Icon(Icons.Filled.Close, contentDescription = null) },
                        onClick = { onMenuAction(MenuAction.CLOSE_TAB) },
                    )
                }
            }
        }
    }
}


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
    Surface(tonalElevation = 3.dp) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack, enabled = page.canGoBack) {
                Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
            }
            IconButton(onClick = onForward, enabled = page.canGoForward) {
                Icon(Icons.Filled.ArrowForward, contentDescription = "Forward")
            }
            IconButton(onClick = onHome) {
                Icon(Icons.Filled.Home, contentDescription = "Start page")
            }
            IconButton(onClick = onBookmark, enabled = page.url?.startsWith("http") == true) {
                Icon(
                    if (bookmarked) Icons.Filled.Star else Icons.Filled.StarBorder,
                    contentDescription = if (bookmarked) "Remove bookmark" else "Add bookmark",
                )
            }
            IconButton(onClick = onTabs) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .border(2.dp, MaterialTheme.colorScheme.onSurface, RoundedCornerShape(6.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(tabCount.toString(), style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
private fun WebContent(controller: BrowserController, tab: TabUi, generation: Int) {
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
            modifier = Modifier.fillMaxSize().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                Icons.Filled.Warning,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(48.dp),
            )
            Text(
                "This page could not load",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 16.dp),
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
                modifier = Modifier.padding(top = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Button(onClick = onRetry) { Text("Try again") }
                OutlinedButton(onClick = onHome) { Text("Start page") }
            }
        }
    }
}

