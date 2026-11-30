package dev.browse.browser.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Request blocking, powered by a bundled filter list (`assets/adblock_hosts.txt`).
 *
 * The matcher is deliberately simple and conservative: exact host or parent-domain match
 * for known ad/tracking hosts, plus a small cosmetic CSS list. No regex path rules, so a
 * filter entry cannot accidentally block a page's main document.
 *
 * Host lists are split into "ads" and "trackers": the user can keep ads off while still
 * allowing first-party analytics the site needs to function, or block both.
 */
object AdBlocker {

    private var adHosts: Set<String> = emptySet()
    private var trackerHosts: Set<String> = emptySet()
    private var cosmeticCss: String = ""

    private val _blockedCount = MutableStateFlow(0)
    val blockedCount: StateFlow<Int> = _blockedCount.asStateFlow()

    fun init(context: Context) {
        if (adHosts.isNotEmpty() || trackerHosts.isNotEmpty()) return
        runCatching {
            val ads = mutableSetOf<String>()
            val trackers = mutableSetOf<String>()
            context.assets.open(HOSTS_ASSET).bufferedReader().useLines { lines ->
                lines.forEach { raw ->
                    val line = raw.trim()
                    if (line.isEmpty() || line.startsWith("#")) return@forEach
                    val parts = line.split('|', limit = 2)
                    if (parts.size != 2) return@forEach
                    val host = parts[1].trim().lowercase()
                    if (host.isBlank()) return@forEach
                    when (parts[0].trim()) {
                        "ads" -> ads += host
                        "trackers" -> trackers += host
                    }
                }
            }
            adHosts = ads
            trackerHosts = trackers
        }
        cosmeticCss = runCatching {
            context.assets.open(COSMETIC_ASSET).bufferedReader().use { it.readText() }
        }.getOrDefault("")
    }

    fun cosmeticCss(): String = cosmeticCss

    /** Called from `shouldInterceptRequest`; never blocks the main document. */
    fun shouldBlock(
        url: String,
        isMainFrame: Boolean,
        blockAds: Boolean,
        blockTrackers: Boolean,
    ): Boolean {
        if (isMainFrame) return false
        if (!blockAds && !blockTrackers) return false
        val host = hostOf(url) ?: return false
        if (host.isBlank()) return false

        val blocked = (blockAds && matches(host, adHosts)) ||
            (blockTrackers && matches(host, trackerHosts))
        if (blocked) _blockedCount.value += 1
        return blocked
    }

    fun resetSessionCount() {
        _blockedCount.value = 0
    }

    private fun matches(host: String, list: Set<String>): Boolean {
        if (list.contains(host)) return true
        var dot = host.indexOf('.')
        while (dot >= 0 && dot < host.length - 1) {
            if (list.contains(host.substring(dot + 1))) return true
            dot = host.indexOf('.', dot + 1)
        }
        return false
    }

    private fun hostOf(url: String): String? = runCatching {
        val uri = java.net.URI(url)
        uri.host?.lowercase()?.trimEnd('.')
    }.getOrNull()

    private const val HOSTS_ASSET = "adblock_hosts.txt"
    private const val COSMETIC_ASSET = "adblock_cosmetic.css"
}
