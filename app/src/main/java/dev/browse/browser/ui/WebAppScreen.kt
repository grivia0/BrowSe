package dev.browse.browser.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.browse.browser.MainActivity
import dev.browse.browser.data.PageError
import dev.browse.browser.data.PageState
import dev.browse.browser.ui.theme.BrowSeTheme
import dev.browse.browser.ui.theme.Emphasized


/**
 * The chrome for a pinned web app.
 *
 * Deliberately smaller than the browser's: no address field, no tab counter, no bookmark star.
 * A web app is one destination, so the bar carries only what a destination needs — where you are,
 * back through the site's history, reload, and a way to hand the page to the full browser or
 * close the app. Anything more would put the browser back in front of the page.
 */
@Composable
fun WebAppScreen(
    controller: BrowserController,
    label: String,
    onClose: () -> Unit,
) {
    val ui by controller.ui.collectAsState()
    val settings by controller.settings.collectAsState()
    val generation by controller.generation.collectAsState()
    val linkTarget by controller.linkTarget.collectAsState()
    val context = LocalContext.current
    var menuOpen by remember { mutableStateOf(false) }

    val active = ui.activeTab
    val page = active?.page ?: PageState()

    // Back walks the site's own history first; with nothing to go back to, the activity's
    // default handler closes the app.
    BackHandler(enabled = page.canGoBack) { controller.goBack() }

    BrowSeTheme(settings.themeMode, settings.dynamicColor) {
        Column(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        ) {
            WebAppBar(
                title = page.title.ifBlank {
                    label.ifBlank { displayUrl(page.url, full = false) }
                },
                host = displayUrl(page.url, full = false),
                canGoBack = page.canGoBack,
                loading = page.loading,
                menuOpen = menuOpen,
                onMenuOpenChange = { menuOpen = it },
                onBack = controller::goBack,
                onReload = { if (page.loading) controller.stopLoading() else controller.reload() },
                onShare = { shareLink(context, page.url) },
                onOpenInBrowser = {
                    val url = page.url
                    if (url != null) {
                        openInBrowser(context, url)
                        onClose()
                    }
                },
                onClose = onClose,
            )
            Box(Modifier.fillMaxSize()) {
                if (active == null) {
                    EmptyState("Nothing to show", "This web app has not loaded a page yet.")
                } else {
                    WebContent(controller = controller, tab = active, generation = generation)
                }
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
                    WebAppError(error = error, onRetry = controller::reload)
                }
            }
        }

        linkTarget?.let { target ->
            LinkMenuSheet(
                target = target,
                onDismiss = controller::dismissLinkTarget,
                onOpen = { url ->
                    controller.dismissLinkTarget()
                    controller.loadInput(url)
                },
                // There are no tabs here, so "open in a new tab" hands the link to the browser.
                onOpenInNewTab = { url ->
                    controller.dismissLinkTarget()
                    openInBrowser(context, url)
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
    }
}

/**
 * The web app's top bar: title and host, back, reload, and an overflow with the two ways out.
 *
 * It is a plain row rather than a `TopAppBar` because the title is not the subject here — the page
 * is — and the bar only has to be unmistakably present so the app never becomes a WebView with no
 * way back to the browser.
 */
@Composable
private fun WebAppBar(
    title: String,
    host: String,
    canGoBack: Boolean,
    loading: Boolean,
    menuOpen: Boolean,
    onMenuOpenChange: (Boolean) -> Unit,
    onBack: () -> Unit,
    onReload: () -> Unit,
    onShare: () -> Unit,
    onOpenInBrowser: () -> Unit,
    onClose: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (canGoBack) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            }
            Column(
                Modifier
                    .weight(1f)
                    .padding(start = if (canGoBack) 0.dp else 16.dp),
            ) {
                Text(
                    text = title,
                    style = Emphasized.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (host.isNotBlank()) {
                    Text(
                        text = host,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            IconButton(onClick = onReload) {
                Icon(
                    if (loading) Icons.Filled.Close else Icons.Filled.Refresh,
                    contentDescription = if (loading) "Stop loading" else "Reload",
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
                        text = { Text("Share") },
                        leadingIcon = { Icon(Icons.Filled.Share, contentDescription = null) },
                        onClick = {
                            onMenuOpenChange(false)
                            onShare()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Open in BrowSe") },
                        leadingIcon = {
                            Icon(Icons.Filled.OpenInBrowser, contentDescription = null)
                        },
                        onClick = {
                            onMenuOpenChange(false)
                            onOpenInBrowser()
                        },
                    )
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text("Close app") },
                        leadingIcon = { Icon(Icons.Filled.Close, contentDescription = null) },
                        onClick = {
                            onMenuOpenChange(false)
                            onClose()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun WebAppError(error: PageError, onRetry: () -> Unit) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                Icons.Filled.Warning,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(40.dp),
            )
            Text(
                "This page could not load",
                style = Emphasized.titleMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 12.dp),
            )
            Text(
                "${error.description} (${error.code})",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 4.dp),
            )
            Button(onClick = onRetry, modifier = Modifier.padding(top = 16.dp)) {
                Text("Try again")
            }
        }
    }
}

/**
 * Hands [url] to the main browser.
 *
 * `NEW_TASK` is required when starting another activity from this task, and `CLEAR_TOP` with
 * MainActivity's `singleTop` launch mode means an already-running browser receives the URL
 * through `onNewIntent` instead of a second browser being stacked on top of the web app.
 */
private fun openInBrowser(context: Context, url: String?) {
    if (url.isNullOrBlank()) return
    val intent = Intent(context, MainActivity::class.java).apply {
        action = Intent.ACTION_VIEW
        data = Uri.parse(url)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }
    runCatching { context.startActivity(intent) }
}

