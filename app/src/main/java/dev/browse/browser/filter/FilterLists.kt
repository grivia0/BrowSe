package dev.browse.browser.filter

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CancellationException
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
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Progress of the one-time filter-list load, for the settings screen. */
data class FilterStatus(
    val ready: Boolean = false,
    val failed: Boolean = false,
    val networkRules: Int = 0,
    val cosmeticSelectors: Int = 0,
    val elapsedMs: Long = 0,
    /** When the lists were last downloaded, or null when the app is on the bundled copies. */
    val lastUpdated: Long? = null,
    /** How many of the four lists are being served from the cache rather than the APK. */
    val downloadedLists: Int = 0,
)

/**
 * Outcome of the last refresh attempt, for the settings dialog.
 *
 * `running` is the only field that matters while a download is in flight; the rest describe the
 * completed attempt, so the dialog can say "updated 4 lists" or "no list could be downloaded"
 * instead of leaving the user to guess whether the button did anything.
 */
data class FilterRefresh(
    val running: Boolean = false,
    val finishedAt: Long = 0,
    val updated: Int = 0,
    val error: String? = null,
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

    private val _refresh = MutableStateFlow(FilterRefresh())

    /** Progress and outcome of the last refresh, for the settings dialog. */
    val refresh: StateFlow<FilterRefresh> = _refresh.asStateFlow()

    /** Downloaded copies of the lists; null until [init] has run. */
    @Volatile
    private var store: FilterListStore? = null

    /** Starts the background load; safe to call from every entry point. */
    fun init(context: Context) {
        val application = context.applicationContext
        synchronized(lock) {
            if (started) return
            started = true
            store = FilterListStore(File(application.filesDir, FILTER_DIR))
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

    // ---------------------------------------------------------------- refresh

    /**
     * Downloads the current upstream copy of every list and rebuilds the engines.
     *
     * A refresh only ever replaces files it fully downloaded: each list is validated, written to
     * a temp file and renamed, so a flaky connection costs nothing — the previous copy (or the
     * bundled asset) stays in place. The engine is rebuilt only once at least one list landed,
     * and if that rebuild fails the old engine keeps filtering.
     */
    fun requestRefresh(context: Context) {
        val application = context.applicationContext
        scope.launch { refreshNow(application) }
    }

    /**
     * One refresh attempt, suspending until it is over.
     *
     * The settings dialog uses the fire-and-forget [requestRefresh] and watches [refresh]; the
     * scheduled worker needs the result, because a worker has to answer WorkManager with success
     * or retry.
     */
    suspend fun refreshNow(context: Context): FilterRefresh {
        val application = context.applicationContext
        synchronized(lock) {
            if (_refresh.value.running) return _refresh.value
            _refresh.value = FilterRefresh(running = true)
        }
        return try {
            refresh(application)
            _refresh.value
        } catch (error: Exception) {
            // Cancellation is WorkManager stopping the job (battery saver, a new schedule), not a
            // failed refresh: let it through so the worker reports the truth.
            if (error is CancellationException) throw error
            Log.w(TAG, "The filter refresh stopped unexpectedly", error)
            FilterRefresh(
                finishedAt = System.currentTimeMillis(),
                error = "The refresh stopped unexpectedly. The previous rules are still active.",
            ).also { _refresh.value = it }
        }
    }

    /** Deletes the downloaded lists and rebuilds from the copies bundled in the APK. */
    fun restoreBundled(context: Context) {
        val application = context.applicationContext
        synchronized(lock) {
            if (_refresh.value.running) return
            _refresh.value = FilterRefresh(running = true)
        }
        scope.launch {
            runCatching {
                init(application)
                loadJob?.join()
                val target = store
                withContext(Dispatchers.IO) { target?.clear() }
                load(application)
            }.onFailure { error ->
                Log.w(TAG, "Could not restore the bundled lists", error)
            }
            // Whatever happened, the dialog gets a finished state instead of a spinner forever.
            _refresh.value = FilterRefresh(finishedAt = System.currentTimeMillis())
        }
    }

    private suspend fun refresh(context: Context) {
        init(context)
        loadJob?.join()
        val target = store ?: run {
            _refresh.value = FilterRefresh(
                finishedAt = System.currentTimeMillis(),
                error = "Filter storage is unavailable",
            )
            return
        }
        val startedAt = System.currentTimeMillis()
        val saved = withContext(Dispatchers.IO) {
            FilterSources.all.map { source -> async { download(source, target) } }.awaitAll()
        }
        val updated = saved.count { it }
        if (updated == 0) {
            _refresh.value = FilterRefresh(
                finishedAt = System.currentTimeMillis(),
                error = "No list could be downloaded. Check the connection and try again.",
            )
            return
        }
        val rebuilt = build(context, target)
        if (rebuilt == null) {
            _refresh.value = FilterRefresh(
                finishedAt = System.currentTimeMillis(),
                updated = updated,
                error = "The downloaded lists could not be read; the previous rules stay active.",
            )
            return
        }
        engines = rebuilt
        publish(rebuilt, startedAt, target)
        _refresh.value = FilterRefresh(finishedAt = System.currentTimeMillis(), updated = updated)
    }

    /**
     * Fetches one list into [target]. Blocking: called from [Dispatchers.IO].
     *
     * The body is capped, so a redirect to something enormous cannot fill the disk before the
     * store's own validation gets a look at it.
     */
    private fun download(source: FilterSource, target: FilterListStore): Boolean {
        val connection = runCatching { URL(source.url).openConnection() as HttpURLConnection }
            .getOrNull() ?: return false
        return try {
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            connection.instanceFollowRedirects = true
            connection.setRequestProperty("User-Agent", REQUEST_USER_AGENT)
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                false
            } else {
                target.save(source) { output ->
                    connection.inputStream.use { input ->
                        val buffer = ByteArray(64 * 1024)
                        var total = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            total += read
                            if (total > MAX_LIST_BYTES) error("The list is larger than the cap")
                            output.write(buffer, 0, read)
                        }
                    }
                }
            }
        } catch (error: Exception) {
            Log.w(TAG, "Could not refresh ${source.name}", error)
            false
        } finally {
            connection.disconnect()
        }
    }

    private suspend fun load(context: Context) {
        val startedAt = System.currentTimeMillis()
        val target = store
        if (target == null) {
            _status.value = FilterStatus(failed = true)
            return
        }
        val built = build(context, target)
        if (built == null) {
            _status.value = FilterStatus(failed = true)
            return
        }
        engines = built
        publish(built, startedAt, target)
    }

    private fun publish(built: Engines, startedAt: Long, target: FilterListStore) {
        _status.value = FilterStatus(
            ready = true,
            networkRules = built.ads.networkRuleCount + built.trackers.networkRuleCount,
            cosmeticSelectors = built.ads.cosmeticSelectorCount + built.trackers.cosmeticSelectorCount,
            elapsedMs = System.currentTimeMillis() - startedAt,
            lastUpdated = target.lastUpdated(),
            downloadedLists = FilterSources.all.count { target.cached(it) != null },
        )
    }

    private suspend fun build(context: Context, target: FilterListStore): Engines? =
        withContext(Dispatchers.IO) {
            runCatching {
                val parsed = listOf(FilterSources.ads, FilterSources.trackers)
                    .map { sources -> async { sources.map { parse(context, it, target) } } }
                    .awaitAll()
                Engines(
                    ads = FilterEngine.build(parsed[0]),
                    trackers = FilterEngine.build(parsed[1]),
                )
            }.getOrNull()
        }

    /**
     * Parses one list: the downloaded copy when it is usable and yields rules, otherwise the
     * bundled asset.
     *
     * The fallback is per list, not global: a damaged EasyPrivacy download must not disable the
     * ad rules that came out of the same refresh fine.
     */
    private fun parse(
        context: Context,
        source: FilterSource,
        target: FilterListStore,
    ): ParsedFilters {
        val cached = target.cached(source)
        if (cached != null) {
            // A fresh parser per attempt: `parseAll` accumulates into the instance it is called
            // on, so reusing one would append the bundled rules to a half-read downloaded list.
            val fromCache = runCatching {
                val parser = FilterParser()
                cached.bufferedReader().useLines { parser.parseAll(it) }
            }.getOrNull()
            if (fromCache != null && fromCache.network.isNotEmpty()) return fromCache
        }
        return runCatching {
            val parser = FilterParser()
            context.assets.open(source.assetPath).bufferedReader().useLines { parser.parseAll(it) }
        }.getOrElse { ParsedFilters(emptyList(), emptyList(), 0) }
    }

    private class Engines(val ads: FilterEngine, val trackers: FilterEngine)

    private const val TAG = "FilterLists"
    private const val FILTER_DIR = "filters"
    private const val CONNECT_TIMEOUT_MS = 20_000
    private const val READ_TIMEOUT_MS = 30_000
    private const val MAX_LIST_BYTES = 8L * 1024 * 1024
    private const val REQUEST_USER_AGENT = "BrowSe (filter-list refresh)"
}
