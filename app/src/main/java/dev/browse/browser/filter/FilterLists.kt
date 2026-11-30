package dev.browse.browser.filter

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Progress of the one-time filter-list load, for the settings screen. */
data class FilterStatus(
    val ready: Boolean = false,
    val failed: Boolean = false,
    val networkRules: Int = 0,
    val cosmeticSelectors: Int = 0,
    val elapsedMs: Long = 0,
)

/**
 * Owns the bundled filter lists and the compiled [FilterEngine]s.
 *
 * Ads and trackers are built as two independent engines so the two privacy toggles stay
 * meaningful: ads = EasyList + uBO filters, trackers = EasyPrivacy + uBO badware. Each
 * engine only holds its own rules, so splitting does not duplicate any rule - just the
 * small token index.
 *
 * Parsing ~10 MB of list text takes a few hundred milliseconds, so it runs once on
 * [Dispatchers.Default] after the app starts. Until it finishes every request is allowed
 * (fail-open): a slow phone must never show a blank page because of its ad blocker.
 */
object FilterLists {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val lock = Any()
    private var started = false

    @Volatile
    private var engines: Engines? = null

    @Volatile
    private var loadJob: Job? = null

    private val _status = MutableStateFlow(FilterStatus())
    val status: StateFlow<FilterStatus> = _status.asStateFlow()

    private val _blockedCount = MutableStateFlow(0)

    /** Requests blocked in this process, for the toolbar badge. */
    val blockedCount: StateFlow<Int> = _blockedCount.asStateFlow()

    /** Starts the background load; safe to call from every entry point. */
    fun init(context: Context) {
        val application = context.applicationContext
        synchronized(lock) {
            if (started) return
            started = true
            loadJob = scope.launch { load(application) }
        }
    }

    /** Suspends until the lists are ready; true when the engine can filter. */
    suspend fun await(context: Context): Boolean {
        init(context)
        loadJob?.join()
        return engines != null
    }

    /**
     * Called from `shouldInterceptRequest`.
     *
     * The main frame is never blocked: a site's own HTML is not an ad, and blocking it
     * would leave the user staring at an empty page with no way to notice why.
     */
    fun shouldBlock(
        url: String,
        documentUrl: String?,
        isForMainFrame: Boolean,
        accept: String? = null,
        blockAds: Boolean = true,
        blockTrackers: Boolean = true,
    ): Boolean {
        if (isForMainFrame) return false
        if (!blockAds && !blockTrackers) return false
        val current = engines ?: return false
        if (!url.startsWith("http")) return false

        val blocked = (blockAds && current.ads.shouldBlock(url, documentUrl, false, accept)) ||
            (blockTrackers && current.trackers.shouldBlock(url, documentUrl, false, accept))
        if (blocked) _blockedCount.value += 1
        return blocked
    }

    /** Element-hiding CSS for a page, or "" when nothing applies. */
    fun cosmeticCss(
        pageUrl: String,
        blockAds: Boolean = true,
        blockTrackers: Boolean = true,
    ): String {
        if (!blockAds && !blockTrackers) return ""
        val current = engines ?: return ""
        val ads = if (blockAds) current.ads.cosmeticCss(pageUrl) else ""
        val trackers = if (blockTrackers) current.trackers.cosmeticCss(pageUrl) else ""
        return when {
            ads.isEmpty() -> trackers
            trackers.isEmpty() -> ads
            else -> ads + trackers
        }
    }

    fun resetSessionCount() {
        _blockedCount.value = 0
    }

    private suspend fun load(context: Context) {
        val startedAt = System.currentTimeMillis()
        val result = runCatching {
            withContext(Dispatchers.IO) {
                val parsed = listOf(ADS_LISTS, TRACKER_LISTS)
                    .map { names -> async { names.map { parseAsset(context, it) } } }
                    .awaitAll()

                Engines(
                    ads = FilterEngine.build(parsed[0]),
                    trackers = FilterEngine.build(parsed[1]),
                )
            }
        }

        val built = result.getOrNull()
        if (built == null) {
            _status.value = FilterStatus(failed = true)
            return
        }
        engines = built
        _status.value = FilterStatus(
            ready = true,
            networkRules = built.ads.networkRuleCount + built.trackers.networkRuleCount,
            cosmeticSelectors = built.ads.cosmeticSelectorCount + built.trackers.cosmeticSelectorCount,
            elapsedMs = System.currentTimeMillis() - startedAt,
        )
    }

    private fun parseAsset(context: Context, name: String): ParsedFilters {
        val parser = FilterParser()
        return runCatching {
            context.assets.open(name).bufferedReader().useLines { lines -> parser.parseAll(lines) }
        }.getOrElse { ParsedFilters(emptyList(), emptyList(), 0) }
    }

    private class Engines(val ads: FilterEngine, val trackers: FilterEngine)

    private val ADS_LISTS = arrayOf("filters/easylist.txt", "filters/ublock-filters.txt")
    private val TRACKER_LISTS = arrayOf("filters/easyprivacy.txt", "filters/ublock-badware.txt")
}
