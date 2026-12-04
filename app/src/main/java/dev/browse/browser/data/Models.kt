package dev.browse.browser.data

/**
 * A tab as persisted between launches. `url == null` means the new tab page.
 * The live WebView is *not* persisted; it is rebuilt lazily and reloaded from `url`.
 */
data class TabRecord(
    val id: String,
    val url: String?,
    val title: String = "",
    val groupId: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val lastActiveAt: Long = createdAt,
    /** Absolute path of a saved WebP screenshot, or null before the first capture. */
    val previewPath: String? = null,
    /**
     * True when this tab asked for the desktop site.
     *
     * Persisted with the tab, not just held in memory: a desktop-only site renegotiates its
     * layout on every launch otherwise, so the tab came back mobile and the next request for
     * the desktop site started from a mobile URL — a site that remembers the switch itself
     * (YouTube does) then painted desktop first and corrected to mobile once the page's own
     * script ran, which is exactly the flash this flag removes.
     */
    val desktop: Boolean = false,
)

/** A user-created tab group. `colorIndex` indexes [TabGroupColors]. */
data class TabGroup(
    val id: String,
    val name: String,
    val colorIndex: Int,
)

data class HistoryEntry(
    val id: String,
    val url: String,
    val title: String,
    val visitedAt: Long,
)

data class BookmarkEntry(
    val id: String,
    val url: String,
    val title: String,
    val addedAt: Long,
)

/**
 * A download tracked by the system DownloadManager. `status` mirrors
 * `DownloadManager.STATUS_*` values so the list can refresh live.
 */
data class DownloadEntry(
    val id: Long,
    val url: String,
    val fileName: String,
    val mimeType: String?,
    val status: Int,
    val bytesDownloaded: Long,
    val totalBytes: Long,
    val startedAt: Long,
)

/** Per-tab UI state derived from WebView callbacks. */
data class PageState(
    val url: String? = null,
    val title: String = "",
    val progress: Int = 0,
    val loading: Boolean = false,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val error: PageError? = null,
)

data class PageError(val code: Int, val description: String, val failingUrl: String?)

data class TabUi(
    val record: TabRecord,
    val page: PageState,
)

data class BrowserUi(
    val tabs: List<TabUi> = emptyList(),
    val groups: List<TabGroup> = emptyList(),
    val activeTabId: String? = null,
) {
    val activeTab: TabUi? get() = tabs.firstOrNull { it.record.id == activeTabId }
}

/** Colours used for tab-group dots and headers; indices are persisted. */
object TabGroupColors {
    /** ARGB values, chosen to work on light and dark Material surfaces. */
    val all: List<Long> = listOf(
        0xFF3F7CAC, // blue
        0xFF4C9A6A, // green
        0xFFB56576, // rose
        0xFF8E6C88, // purple
        0xFFC9843A, // amber
        0xFF3E8E8E, // teal
    )
}
