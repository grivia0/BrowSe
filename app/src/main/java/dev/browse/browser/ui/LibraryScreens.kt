package dev.browse.browser.ui

import android.app.DownloadManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.browse.browser.data.BookmarkEntry
import dev.browse.browser.data.DownloadEntry
import dev.browse.browser.data.HistoryEntry
import dev.browse.browser.ui.theme.Emphasized

@Composable
fun HistoryScreen(
    entries: List<HistoryEntry>,
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    onRemove: (String) -> Unit,
    onClear: () -> Unit,
) {
    PanelScaffold(
        title = "History",
        onBack = onBack,
        actions = {
            IconButton(onClick = onClear, enabled = entries.isNotEmpty()) {
                Icon(Icons.Filled.Delete, contentDescription = "Clear history")
            }
        },
    ) { padding ->
        if (entries.isEmpty()) {
            Column(Modifier.fillMaxSize().padding(padding)) {
                EmptyState("No history yet", "Pages you visit show up here.", Icons.Filled.History)
            }
        } else {
            val grouped = entries.groupBy { dayLabel(it.visitedAt) }
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                grouped.forEach { (day, dayEntries) ->
                    item(key = "day-$day") { DayHeader(day) }
                    items(dayEntries, key = { it.id }) { entry ->
                        ListRow(
                            title = entry.title,
                            subtitle = hostOf(entry.url),
                            trailing = timeLabel(entry.visitedAt),
                            onClick = { onOpen(entry.url) },
                            onDelete = { onRemove(entry.id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun BookmarksScreen(
    entries: List<BookmarkEntry>,
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    onRemove: (String) -> Unit,
    onClear: () -> Unit,
) {
    PanelScaffold(
        title = "Bookmarks",
        onBack = onBack,
        actions = {
            IconButton(onClick = onClear, enabled = entries.isNotEmpty()) {
                Icon(Icons.Filled.Delete, contentDescription = "Clear bookmarks")
            }
        },
    ) { padding ->
        if (entries.isEmpty()) {
            Column(Modifier.fillMaxSize().padding(padding)) {
                EmptyState(
                    "No bookmarks yet",
                    "Tap the star in the toolbar to save a page.",
                    Icons.Filled.Bookmarks,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                items(entries, key = { it.id }) { entry ->
                    ListRow(
                        title = entry.title,
                        subtitle = hostOf(entry.url),
                        trailing = null,
                        onClick = { onOpen(entry.url) },
                        onDelete = { onRemove(entry.id) },
                    )
                }
            }
        }
    }
}

@Composable
fun DownloadsScreen(
    entries: List<DownloadEntry>,
    onBack: () -> Unit,
    onOpen: (DownloadEntry) -> Unit,
    onRemove: (Long) -> Unit,
    onRefresh: () -> Unit,
) {
    LaunchedEffect(Unit) { onRefresh() }

    PanelScaffold(
        title = "Downloads",
        onBack = onBack,
        actions = {
            IconButton(onClick = onRefresh) {
                Icon(Icons.Filled.Download, contentDescription = "Refresh downloads")
            }
        },
    ) { padding ->
        if (entries.isEmpty()) {
            Column(Modifier.fillMaxSize().padding(padding)) {
                EmptyState(
                    "No downloads",
                    "Files you save from a page are listed here.",
                    Icons.Filled.Download,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                items(entries, key = { it.id }) { entry ->
                    DownloadRow(
                        entry = entry,
                        onOpen = { onOpen(entry) },
                        onRemove = { onRemove(entry.id) },
                    )
                }
            }
        }
    }
}

/**
 * Day separator in the history list.
 *
 * Uses the emphasized label style at `primary`: it is the only place in the list where color
 * carries structure, because days are the one grouping the user scans for.
 */
@Composable
private fun DayHeader(day: String) {
    Text(
        text = day,
        style = Emphasized.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, top = 16.dp, bottom = 4.dp),
    )
}

/** Shared history/bookmark row: title, host, optional time and a delete button. */
@Composable
private fun ListRow(
    title: String,
    subtitle: String,
    trailing: String?,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClick = onClick)
            .padding(start = 20.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = Emphasized.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle.ifBlank { title },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            Text(
                trailing,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onDelete) {
            Icon(Icons.Filled.Delete, contentDescription = "Remove")
        }
    }
}

@Composable
private fun DownloadRow(
    entry: DownloadEntry,
    onOpen: () -> Unit,
    onRemove: () -> Unit,
) {
    val fraction = if (entry.totalBytes > 0) {
        (entry.bytesDownloaded.toFloat() / entry.totalBytes.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(start = 20.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    entry.fileName,
                    style = Emphasized.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    downloadStatus(entry),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (entry.status == DownloadManager.STATUS_SUCCESSFUL) {
                TextButton(onClick = onOpen) { Text("Open", style = Emphasized.labelLarge) }
            }
            IconButton(onClick = onRemove) {
                Icon(Icons.Filled.Delete, contentDescription = "Remove")
            }
        }
        if (entry.status == DownloadManager.STATUS_RUNNING) {
            LinearProgressIndicator(
                progress = { fraction },
                color = MaterialTheme.colorScheme.primary,
                trackColor = Color.Transparent,
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp, end = 16.dp),
            )
        }
        HorizontalDivider(Modifier.padding(top = 10.dp))
    }
}

private fun downloadStatus(entry: DownloadEntry): String = when (entry.status) {
    DownloadManager.STATUS_PENDING -> "Queued"
    DownloadManager.STATUS_RUNNING ->
        if (entry.totalBytes > 0) {
            "${entry.bytesDownloaded * 100 / entry.totalBytes}% of ${entry.totalBytes / 1024} KB"
        } else {
            "Downloading"
        }
    DownloadManager.STATUS_PAUSED -> "Paused"
    DownloadManager.STATUS_SUCCESSFUL -> "Complete"
    DownloadManager.STATUS_FAILED -> "Failed"
    else -> "Waiting"
}
