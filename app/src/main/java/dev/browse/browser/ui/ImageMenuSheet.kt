package dev.browse.browser.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.browse.browser.ui.theme.Emphasized
import kotlinx.coroutines.launch

/** The actions the image sheet can run; the caller owns what each one does. */
enum class ImageAction {
    OPEN_IN_NEW_TAB,
    DOWNLOAD,
    COPY_IMAGE,
    SHARE_IMAGE,
    COPY_ADDRESS,
    SEARCH_LENS,
    OPEN_LINK,
    OPEN_LINK_NEW_TAB,
    COPY_LINK,
}

/**
 * Actions for a long-pressed image, as a modal bottom sheet.
 *
 * The sheet mirrors [LinkMenuSheet] — same container, same 56dp rows, same rule that a side
 * effect ("open") never sits inside the list of safe actions — because a long press on a
 * picture and a long press on a link are the same gesture asking the same question.
 *
 * The rows are grouped by what they touch: the image itself (open, download), then the things
 * that leave the app or the clipboard (copy, share, copy address, Lens), and finally the link
 * the picture was wrapped in, when there is one. Blocks are separated by dividers, so the one
 * destructive-ish choice — sending the URL to Google — is not adjacent to "download".
 *
 * A row is only shown when it can work. An image whose `src` is a `data:` URL (or a `blob:` the
 * page resolved to one) has bytes but no address, so it offers copy and share and nothing that
 * needs a URL: no new tab, no download, no Lens query. Showing a row that is certain to fail
 * would be worse than leaving it out.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImageMenuSheet(
    target: ImageTarget,
    pageHost: String,
    onDismiss: () -> Unit,
    onAction: (ImageAction) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

    // A `data:` image — or a `blob:` the page resolved to one — has bytes but no address, so the
    // rows that need a URL (new tab, download, Lens) are left out instead of failing on tap.
    val addressable = target.addressable
    val readable = target.byteSource != null

    // The sheet finishes its exit spring before the action runs, so the page never changes
    // underneath a sheet that is still visible.
    fun close(action: () -> Unit) {
        scope.launch {
            sheetState.hide()
            action()
            onDismiss()
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
            Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 8.dp)) {
                Text(
                    text = target.alt.ifBlank {
                        fileNameOf(target.url).ifBlank { if (addressable) "Image" else "Inline image" }
                    },
                    style = Emphasized.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = when {
                        pageHost.isNotBlank() -> "Image on $pageHost"
                        addressable -> hostOf(target.url).ifBlank { target.url }
                        else -> "Inline image"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            if (addressable) {
                ImageActionRow("Open image in new tab", Icons.AutoMirrored.Filled.OpenInNew) {
                    close { onAction(ImageAction.OPEN_IN_NEW_TAB) }
                }
                ImageActionRow("Download image", Icons.Filled.Download) {
                    close { onAction(ImageAction.DOWNLOAD) }
                }
            }
            if (addressable && readable) {
                HorizontalDivider(Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
            }
            if (readable) {
                ImageActionRow("Copy image", Icons.Filled.ContentCopy) {
                    close { onAction(ImageAction.COPY_IMAGE) }
                }
                ImageActionRow("Share image", Icons.Filled.Share) {
                    close { onAction(ImageAction.SHARE_IMAGE) }
                }
            }
            if (addressable && readable) {
                HorizontalDivider(Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
            }
            if (addressable) {
                ImageActionRow("Copy image address", Icons.Filled.Link) {
                    close { onAction(ImageAction.COPY_ADDRESS) }
                }
                ImageActionRow("Search image with Google Lens", Icons.Filled.ImageSearch) {
                    close { onAction(ImageAction.SEARCH_LENS) }
                }
            }
            if (target.link != null) {
                if (addressable || readable) {
                    HorizontalDivider(Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
                }
                ImageActionRow("Open link", Icons.Filled.OpenInBrowser) {
                    close { onAction(ImageAction.OPEN_LINK) }
                }
                ImageActionRow("Open link in new tab", Icons.Filled.Add) {
                    close { onAction(ImageAction.OPEN_LINK_NEW_TAB) }
                }
                ImageActionRow("Copy link address", Icons.Filled.Link) {
                    close { onAction(ImageAction.COPY_LINK) }
                }
            }
        }
    }
}

/** One sheet row: the same 56dp list row used by [LinkMenuSheet] and the app menus. */
@Composable
private fun ImageActionRow(label: String, icon: ImageVector, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(label, style = MaterialTheme.typography.bodyLarge) },
        leadingContent = {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    )
}

/**
 * Last path segment of [url], used as the sheet's title when the image has no alt text.
 *
 * A bare `abc123.jpg` says more than a 400-character signed CDN URL, and the URL itself is
 * still shown under the title. An inline image has no path to take a name from — the last
 * segment of a `data:` URL is base64 — so it contributes nothing and the caller falls back.
 */
private fun fileNameOf(url: String): String {
    if (url.startsWith("data:", ignoreCase = true) || url.startsWith("blob:", ignoreCase = true)) {
        return ""
    }
    return url.substringBefore('?').substringBefore('#').trimEnd('/').substringAfterLast('/')
        .ifBlank { hostOf(url) }
}
