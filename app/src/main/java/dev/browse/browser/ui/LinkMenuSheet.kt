package dev.browse.browser.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VisibilityOff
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

/**
 * Actions for a long-pressed link, as a modal bottom sheet.
 *
 * A sheet is the M3 container for contextual actions on a single object: it keeps the page
 * visible behind the scrim, holds more than a tooltip can, and is the same surface the platform
 * uses for share targets. The link itself is the header — its label is what the user recognised
 * under their finger — with the URL as supporting text, since the host alone rarely identifies
 * the target.
 *
 * Navigation actions ("open") sit above the clipboard actions, separated by a divider: opening
 * leaves the current page, copying and sharing do not, and mixing the two would bury the one
 * action with a side effect inside a list of safe ones.
 *
 * "Open in incognito" is a separate session, so it is only offered when the caller can start one
 * (the incognito screen itself passes null and gets no such row).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LinkMenuSheet(
    target: LinkTarget,
    onDismiss: () -> Unit,
    onOpen: (String) -> Unit,
    onOpenInNewTab: (String) -> Unit,
    onOpenIncognito: ((String) -> Unit)? = null,
    onCopy: (String) -> Unit,
    onShare: (String) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

    // Let the sheet finish its exit spring before running the action, so the page never changes
    // underneath a sheet that is still visible. The action runs before the state is cleared:
    // clearing it removes this composable and cancels [scope].
    fun close(action: () -> Unit) {
        scope.launch {
            sheetState.hide()
            action()
            onDismiss()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
            Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 8.dp)) {
                Text(
                    text = target.text.ifBlank { hostOf(target.url) },
                    style = Emphasized.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = target.url,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            SheetAction("Open link", Icons.Filled.OpenInBrowser) {
                close { onOpen(target.url) }
            }
            SheetAction("Open in new tab", Icons.Filled.Add) {
                close { onOpenInNewTab(target.url) }
            }
            if (onOpenIncognito != null) {
                SheetAction("Open in incognito", Icons.Filled.VisibilityOff) {
                    close { onOpenIncognito(target.url) }
                }
            }
            HorizontalDivider(Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
            SheetAction("Copy link", Icons.Filled.ContentCopy) {
                close { onCopy(target.url) }
            }
            SheetAction("Share link", Icons.Filled.Share) {
                close { onShare(target.url) }
            }
        }
    }
}

/** One sheet row: the same 56dp list row used by the rest of the app's menus. */
@Composable
private fun SheetAction(label: String, icon: ImageVector, onClick: () -> Unit) {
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
