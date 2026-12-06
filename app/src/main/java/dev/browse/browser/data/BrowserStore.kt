package dev.browse.browser.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Persists browsing state (tabs, groups, history, bookmarks, download records).
 *
 * History and bookmarks are exposed as [StateFlow]s so screens update live. The payloads
 * are small JSON documents written with `SharedPreferences.apply()`; all mutations happen
 * on the main thread alongside the WebView callbacks that produce them.
 */
class BrowserStore(context: Context, private val persistent: Boolean = true) {

    private val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    private val _history = MutableStateFlow(if (persistent) loadHistory() else emptyList())
    val history: StateFlow<List<HistoryEntry>> = _history.asStateFlow()

    private val _bookmarks = MutableStateFlow(if (persistent) loadBookmarks() else emptyList())
    val bookmarks: StateFlow<List<BookmarkEntry>> = _bookmarks.asStateFlow()

    private val _downloads = MutableStateFlow(if (persistent) loadDownloads() else emptyList())
    val downloads: StateFlow<List<DownloadEntry>> = _downloads.asStateFlow()

    // -------------------------------------------------------------- site memory

    /**
     * Hosts the user asked to see as the desktop site; see [DesktopSites].
     *
     * Held here rather than in settings because it is per-host browsing state, not a preference:
     * it is written while browsing, it belongs with the tabs, and incognito — which has no
     * persistent store at all — remembers nothing.
     */
    private val _desktopSites = MutableStateFlow(
        if (persistent) DesktopSites.decodeHosts(prefs.getString(KEY_DESKTOP_SITES, null)) else emptySet()
    )
    val desktopSites: StateFlow<Set<String>> = _desktopSites.asStateFlow()

    /**
     * Hosts the user told the save-password prompt never to ask about again.
     *
     * Same list shape as [desktopSites]: a small, ordered, bounded set of hosts.
     */
    private val _declinedSaveHosts = MutableStateFlow(
        if (persistent) DesktopSites.decodeHosts(prefs.getString(KEY_SAVE_DECLINED, null)) else emptySet()
    )
    val declinedSaveHosts: StateFlow<Set<String>> = _declinedSaveHosts.asStateFlow()

    /** Applies [desktop] to [host] and persists the choice. */
    fun rememberDesktopSite(host: String?, desktop: Boolean) {
        val next = DesktopSites.remember(_desktopSites.value, host, desktop)
        if (next == _desktopSites.value) return
        _desktopSites.value = next
        if (persistent) {
            prefs.edit().putString(KEY_DESKTOP_SITES, DesktopSites.encodeHosts(next)).apply()
        }
    }

    /** Stops the save prompt for [host] until the vault's own screen forgets it. */
    fun declineSaveOn(host: String?) {
        val next = DesktopSites.remember(_declinedSaveHosts.value, host, true)
        if (next == _declinedSaveHosts.value) return
        _declinedSaveHosts.value = next
        if (persistent) {
            prefs.edit().putString(KEY_SAVE_DECLINED, DesktopSites.encodeHosts(next)).apply()
        }
    }

    // ------------------------------------------------------------------- tabs

    fun loadTabs(): List<TabRecord> =
        TabCodec.decode(prefs.getString(KEY_TABS, "[]") ?: "[]")

    fun saveTabs(tabs: List<TabRecord>) {
        if (!persistent) return
        prefs.edit().putString(KEY_TABS, TabCodec.encode(tabs)).apply()
    }

    // ----------------------------------------------------------------- groups

    fun loadGroups(): List<TabGroup> = runCatching {
        val array = JSONArray(prefs.getString(KEY_GROUPS, "[]") ?: "[]")
        (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            TabGroup(
                id = o.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null,
                name = o.optString("name"),
                colorIndex = o.optInt("colorIndex", 0),
            )
        }
    }.getOrDefault(emptyList())

    fun saveGroups(groups: List<TabGroup>) {
        if (!persistent) return
        val array = JSONArray()
        groups.forEach { group ->
            array.put(
                JSONObject().apply {
                    put("id", group.id)
                    put("name", group.name)
                    put("colorIndex", group.colorIndex)
                }
            )
        }
        prefs.edit().putString(KEY_GROUPS, array.toString()).apply()
    }

    // ---------------------------------------------------------------- history

    fun addHistory(url: String, title: String) {
        if (!url.startsWith("http://") && !url.startsWith("https://")) return
        val entry = HistoryEntry(
            id = UUID.randomUUID().toString(),
            url = url,
            title = title.ifBlank { url },
            visitedAt = System.currentTimeMillis(),
        )
        // Chrome-style: a revisited URL moves to the top instead of duplicating.
        val next = buildList {
            add(entry)
            _history.value.filterNot { it.url == url }.take(MAX_HISTORY - 1).forEach { add(it) }
        }
        _history.value = next
        persistHistory(next)
    }

    fun removeHistory(id: String) {
        val next = _history.value.filterNot { it.id == id }
        _history.value = next
        persistHistory(next)
    }

    fun clearHistory() {
        _history.value = emptyList()
        persistHistory(emptyList())
    }

    /** Hosts ordered by visit count, used for the new tab page's frequent sites. */
    fun frequentSites(limit: Int = 6): List<Pair<String, String>> {
        val grouped = _history.value
            .filter { it.url.startsWith("http") }
            .groupBy { hostOf(it.url) }
            .filterKeys { it.isNotBlank() }
        return grouped.entries
            .sortedByDescending { it.value.size }
            .take(limit)
            .map { (host, visits) -> host to (visits.firstOrNull()?.title?.ifBlank { host } ?: host) }
    }

    private fun persistHistory(entries: List<HistoryEntry>) {
        if (!persistent) return
        val array = JSONArray()
        entries.forEach { e ->
            array.put(
                JSONObject().apply {
                    put("id", e.id)
                    put("url", e.url)
                    put("title", e.title)
                    put("visitedAt", e.visitedAt)
                }
            )
        }
        prefs.edit().putString(KEY_HISTORY, array.toString()).apply()
    }

    private fun loadHistory(): List<HistoryEntry> = runCatching {
        val array = JSONArray(prefs.getString(KEY_HISTORY, "[]") ?: "[]")
        (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            val url = o.optString("url")
            if (url.isBlank()) return@mapNotNull null
            HistoryEntry(
                id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                url = url,
                title = o.optString("title", url),
                visitedAt = o.optLong("visitedAt", 0L),
            )
        }
    }.getOrDefault(emptyList())

    // -------------------------------------------------------------- bookmarks

    /** Adds or removes [url]; returns true when it is now bookmarked. */
    fun toggleBookmark(url: String, title: String): Boolean {
        val existing = _bookmarks.value.firstOrNull { it.url == url }
        val next = if (existing != null) {
            _bookmarks.value.filterNot { it.url == url }
        } else {
            listOf(
                BookmarkEntry(
                    id = UUID.randomUUID().toString(),
                    url = url,
                    title = title.ifBlank { url },
                    addedAt = System.currentTimeMillis(),
                )
            ) + _bookmarks.value
        }
        _bookmarks.value = next
        persistBookmarks(next)
        return existing == null
    }

    fun removeBookmark(id: String) {
        val next = _bookmarks.value.filterNot { it.id == id }
        _bookmarks.value = next
        persistBookmarks(next)
    }

    fun clearBookmarks() {
        _bookmarks.value = emptyList()
        persistBookmarks(emptyList())
    }

    private fun persistBookmarks(entries: List<BookmarkEntry>) {
        if (!persistent) return
        val array = JSONArray()
        entries.forEach { e ->
            array.put(
                JSONObject().apply {
                    put("id", e.id)
                    put("url", e.url)
                    put("title", e.title)
                    put("addedAt", e.addedAt)
                }
            )
        }
        prefs.edit().putString(KEY_BOOKMARKS, array.toString()).apply()
    }

    private fun loadBookmarks(): List<BookmarkEntry> = runCatching {
        val array = JSONArray(prefs.getString(KEY_BOOKMARKS, "[]") ?: "[]")
        (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            val url = o.optString("url")
            if (url.isBlank()) return@mapNotNull null
            BookmarkEntry(
                id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                url = url,
                title = o.optString("title", url),
                addedAt = o.optLong("addedAt", 0L),
            )
        }
    }.getOrDefault(emptyList())

    // -------------------------------------------------------------- downloads

    fun addDownload(entry: DownloadEntry) {
        val next = (listOf(entry) + _downloads.value.filterNot { it.id == entry.id })
            .take(MAX_DOWNLOADS)
        _downloads.value = next
        persistDownloads(next)
    }

    /** Replaces status/size fields from a live DownloadManager query. */
    fun updateDownloads(updates: List<DownloadEntry>) {
        if (updates.isEmpty()) return
        val byId = updates.associateBy { it.id }
        val next = _downloads.value.map { byId[it.id] ?: it }
        _downloads.value = next
        persistDownloads(next)
    }

    fun removeDownload(id: Long) {
        val next = _downloads.value.filterNot { it.id == id }
        _downloads.value = next
        persistDownloads(next)
    }

    fun clearDownloads() {
        _downloads.value = emptyList()
        persistDownloads(emptyList())
    }

    private fun persistDownloads(entries: List<DownloadEntry>) {
        if (!persistent) return
        val array = JSONArray()
        entries.forEach { e ->
            array.put(
                JSONObject().apply {
                    put("id", e.id)
                    put("url", e.url)
                    put("fileName", e.fileName)
                    put("mimeType", e.mimeType ?: JSONObject.NULL)
                    put("status", e.status)
                    put("bytes", e.bytesDownloaded)
                    put("total", e.totalBytes)
                    put("startedAt", e.startedAt)
                }
            )
        }
        prefs.edit().putString(KEY_DOWNLOADS, array.toString()).apply()
    }

    private fun loadDownloads(): List<DownloadEntry> = runCatching {
        val array = JSONArray(prefs.getString(KEY_DOWNLOADS, "[]") ?: "[]")
        (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optLong("id", -1L)
            if (id < 0) return@mapNotNull null
            DownloadEntry(
                id = id,
                url = o.optString("url"),
                fileName = o.optString("fileName"),
                mimeType = o.optString("mimeType").takeIf { it.isNotBlank() && it != "null" },
                status = o.optInt("status", 0),
                bytesDownloaded = o.optLong("bytes", 0L),
                totalBytes = o.optLong("total", 0L),
                startedAt = o.optLong("startedAt", 0L),
            )
        }
    }.getOrDefault(emptyList())

    // ---------------------------------------------------------------- helpers

    fun hostOf(url: String): String = runCatching {
        java.net.URI(url).host?.removePrefix("www.") ?: ""
    }.getOrDefault("")

    private companion object {
        const val PREF_NAME = "browse.state"
        const val KEY_TABS = "tabs"
        const val KEY_GROUPS = "tab_groups"
        const val KEY_HISTORY = "history"
        const val KEY_BOOKMARKS = "bookmarks"
        const val KEY_DOWNLOADS = "downloads"
        const val KEY_DESKTOP_SITES = "desktop_sites"
        const val KEY_SAVE_DECLINED = "save_password_declined"
        const val MAX_HISTORY = 1500
        const val MAX_DOWNLOADS = 200
    }
}

/**
 * JSON mapping for the tab list.
 *
 * Split out of [BrowserStore] so it can be tested without a `Context`: the persisted schema is
 * the one place a tab field can disappear silently across a relaunch — the desktop-site flag
 * did — and a round-trip test is the only thing that catches it.
 */
internal object TabCodec {

    fun encode(tabs: List<TabRecord>): String {
        val array = JSONArray()
        tabs.forEach { tab ->
            array.put(
                JSONObject().apply {
                    put("id", tab.id)
                    put("url", tab.url ?: JSONObject.NULL)
                    put("title", tab.title)
                    put("groupId", tab.groupId ?: JSONObject.NULL)
                    put("createdAt", tab.createdAt)
                    put("lastActiveAt", tab.lastActiveAt)
                    put("previewPath", tab.previewPath ?: JSONObject.NULL)
                    put("desktop", tab.desktop)
                }
            )
        }
        return array.toString()
    }

    /**
     * Reads defensively: one malformed row costs that tab and never the rest of the list, and a
     * record written before `desktop` existed reads as "mobile site" instead of failing.
     */
    fun decode(json: String): List<TabRecord> = runCatching {
        val array = JSONArray(json)
        (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            TabRecord(
                id = id,
                url = o.optString("url").takeIf { it.isNotBlank() && it != "null" },
                title = o.optString("title"),
                groupId = o.optString("groupId").takeIf { it.isNotBlank() && it != "null" },
                createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                lastActiveAt = o.optLong("lastActiveAt", o.optLong("createdAt")),
                previewPath = o.optString("previewPath").takeIf { it.isNotBlank() && it != "null" },
                desktop = o.optBoolean("desktop", false),
            )
        }
    }.getOrDefault(emptyList())
}
