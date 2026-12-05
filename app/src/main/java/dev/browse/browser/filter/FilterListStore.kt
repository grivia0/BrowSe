package dev.browse.browser.filter

import org.json.JSONObject
import java.io.File
import java.io.OutputStream

/**
 * One list BrowSe bundles, and the upstream file it can be refreshed from.
 *
 * The URLs are the projects' own published copies — EasyList's canonical text and uBlock
 * Origin's `uAssets` filters — so a refresh pulls the same rules the bundled files were cut
 * from, not a mirror somebody else maintains.
 */
data class FilterSource(val name: String, val assetPath: String, val url: String) {

    /** File name under the cache directory: the asset's last path segment. */
    val fileName: String get() = assetPath.substringAfterLast('/')
}

/** The lists BrowSe ships, grouped the same way [FilterLists] builds its two engines. */
object FilterSources {
    val ads = listOf(
        FilterSource(
            name = "EasyList",
            assetPath = "filters/easylist.txt",
            url = "https://easylist.to/easylist/easylist.txt",
        ),
        FilterSource(
            name = "uBlock filters",
            assetPath = "filters/ublock-filters.txt",
            url = "https://ublockorigin.github.io/uAssets/filters/filters.txt",
        ),
    )

    val trackers = listOf(
        FilterSource(
            name = "EasyPrivacy",
            assetPath = "filters/easyprivacy.txt",
            url = "https://easylist.to/easylist/easyprivacy.txt",
        ),
        FilterSource(
            name = "uBlock badware",
            assetPath = "filters/ublock-badware.txt",
            url = "https://ublockorigin.github.io/uAssets/filters/badware.txt",
        ),
    )

    val all: List<FilterSource> get() = ads + trackers
}

/**
 * The on-disk half of filter-list refresh: downloaded lists, and which copy to read.
 *
 * The layout is flat and boring on purpose: `<root>/<list>.txt` next to `<root>/meta.json`. A
 * downloaded list replaces the bundled asset for that one file only, so a refresh that fails
 * halfway through the four downloads leaves every other list working, and [clear] returns to
 * exactly what shipped in the APK.
 *
 * Every write goes through a `.part` file and a rename, which is atomic on the same filesystem:
 * a download killed mid-transfer can never be read back as a filter list.
 *
 * A copy is only trusted when it is large enough and starts like a filter list — that head check
 * is what stops a captive portal's HTML error page from being parsed into "no rules", which
 * would silently disable blocking until the next successful refresh.
 */
class FilterListStore(private val root: File) {

    private val metaFile = File(root, META_NAME)

    /** When the last successful save happened, or null when nothing has been downloaded. */
    fun lastUpdated(): Long? = runCatching {
        JSONObject(metaFile.readText()).optLong("updatedAt").takeIf { it > 0L }
    }.getOrNull()

    /** The downloaded copy of [source], when it exists and is worth reading. */
    fun cached(source: FilterSource): File? = fileFor(source).takeIf { isUsable(it) }

    /** True when at least one of [sources] is being served from the cache. */
    fun hasDownloaded(sources: List<FilterSource>): Boolean = sources.any { cached(it) != null }

    /**
     * Writes [source]'s new body through [write] and swaps it in.
     *
     * @return true when the file was replaced; false when the body was too small, looked like
     * something other than a filter list, or the rename failed.
     */
    fun save(
        source: FilterSource,
        at: Long = System.currentTimeMillis(),
        write: (OutputStream) -> Unit,
    ): Boolean {
        val target = fileFor(source)
        val directory = target.parentFile ?: return false
        if (!directory.isDirectory && !directory.mkdirs()) return false
        val temp = File(directory, "${target.name}$PART_SUFFIX")
        val bytes = runCatching {
            temp.outputStream().use(write)
            temp.length()
        }.getOrNull()
        if (bytes == null || !isUsable(temp)) {
            temp.delete()
            return false
        }
        target.delete()
        if (!temp.renameTo(target)) {
            temp.delete()
            return false
        }
        recordSaved(source, bytes, at)
        return true
    }

    /** Deletes every downloaded list, returning the app to the bundled assets. */
    fun clear(): Boolean = runCatching {
        root.listFiles()?.forEach { it.delete() }
        true
    }.getOrDefault(false)

    /** Bytes of the downloaded copy of [source], or 0 when there is none. */
    fun sizeOf(source: FilterSource): Long = cached(source)?.length() ?: 0L

    private fun fileFor(source: FilterSource): File = File(root, source.fileName)

    private fun recordSaved(source: FilterSource, bytes: Long, at: Long) {
        runCatching {
            if (!root.isDirectory) root.mkdirs()
            val previous = runCatching { JSONObject(metaFile.readText()) }.getOrNull() ?: JSONObject()
            val lists = previous.optJSONObject("lists") ?: JSONObject()
            lists.put(source.fileName, JSONObject().put("bytes", bytes).put("at", at))
            val payload = JSONObject()
                .put("version", META_VERSION)
                .put("updatedAt", at)
                .put("lists", lists)
                .toString()
            val temp = File(root, "$META_NAME$PART_SUFFIX")
            temp.writeText(payload)
            if (!temp.renameTo(metaFile)) {
                metaFile.writeText(payload)
                temp.delete()
            }
        }
    }

    companion object {
        /** Smallest file that could plausibly be a filter list; anything less is a failed fetch. */
        const val MIN_BYTES = 4_096L

        private const val META_NAME = "meta.json"
        private const val META_VERSION = 1
        private const val PART_SUFFIX = ".part"
        private const val HEAD_BYTES = 2_048

        /**
         * True when [file] is a plausible filter list.
         *
         * Size first (cheap, one stat), then the head: EasyList, EasyPrivacy and both uBlock
         * files open with a `[Adblock Plus …]` header or at least one `!` comment or `||` rule in
         * the first couple of kilobytes. HTML error pages and JSON error bodies match none of
         * those.
         */
        fun isUsable(file: File): Boolean {
            if (!file.isFile || file.length() < MIN_BYTES) return false
            val head = runCatching {
                file.inputStream().use { input ->
                    val buffer = ByteArray(HEAD_BYTES)
                    val read = input.read(buffer)
                    if (read <= 0) "" else String(buffer, 0, read, Charsets.UTF_8)
                }
            }.getOrNull() ?: return false
            // An error page can contain "!" and "||" inside inline scripts; the tag soup around
            // it is the tell.
            if (head.trimStart().startsWith("<")) return false
            if (head.contains("[Adblock")) return true
            return head.contains("||") || head.lineSequence().any { it.startsWith("!") }
        }
    }
}
