package dev.browse.browser.data

import android.content.Context
import android.content.res.Configuration
import android.net.Uri

/** How the app picks its colour palette. */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Chrome background of the light palette; keep in sync with `LightColors.background`. */
const val LIGHT_CHROME_BACKGROUND = 0xFFF6FAFC.toInt()

/** Chrome background of the dark palette; keep in sync with `DarkColors.background`. */
const val DARK_CHROME_BACKGROUND = 0xFF0E1417.toInt()

/** True when the device itself is in night mode, regardless of the app's setting. */
fun systemNightMode(context: Context): Boolean =
    (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
        Configuration.UI_MODE_NIGHT_YES

/** Resolves a [mode] against the device's night setting. */
fun isDarkTheme(context: Context, mode: ThemeMode): Boolean = when (mode) {
    ThemeMode.SYSTEM -> systemNightMode(context)
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

/**
 * Background colour behind the browser chrome for [mode]; used for the window itself so a
 * frame drawn before Compose starts already matches the app's theme instead of the system's.
 */
fun themeBackgroundArgb(context: Context, mode: ThemeMode): Int =
    if (isDarkTheme(context, mode)) DARK_CHROME_BACKGROUND else LIGHT_CHROME_BACKGROUND

/** How the browser presents itself to sites. */
enum class FingerprintMode { OFF, RANDOM, CUSTOM }

/** A user-defined new-tab shortcut. */
data class Shortcut(val label: String, val url: String)

/**
 * Every user-facing preference, in one immutable snapshot.
 *
 * Grouped the same way the settings UI is: general, appearance, privacy, data.
 * Defaults lean private (ad blocking on, third-party cookies off, HTTPS-only,
 * Do Not Track) while staying compatible with ordinary sites.
 */
data class AppSettings(
    // General
    val searchEngineId: String = "google",
    val restoreTabs: Boolean = true,
    val showFullUrl: Boolean = false,
    /** Language advertised to sites; empty means "follow the device language". */
    val webLanguage: String = "",

    // Appearance
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val newTabStyleId: String = "aurora",
    val greetingName: String = "",
    val showShortcuts: Boolean = true,
    val showFrequentSites: Boolean = true,
    val customShortcuts: List<Shortcut> = emptyList(),

    // Privacy & security
    val blockAds: Boolean = true,
    val blockTrackers: Boolean = true,
    val cosmeticFiltering: Boolean = true,
    val blockThirdPartyCookies: Boolean = true,
    val httpsOnly: Boolean = true,
    val doNotTrack: Boolean = true,
    val safeBrowsing: Boolean = false,
    val javaScriptEnabled: Boolean = true,
    /**
     * Offer saved logins on the sites their credentials were saved for.
     *
     * Off by default: a password manager that starts filling forms before the user asked for it
     * is a surprise in a browser whose pitch is not surprising them.
     */
    val autofillPasswords: Boolean = false,
    /**
     * Press the site's own sign-in control after a fill.
     *
     * A third opt-in, separate from reading the vault and from writing it: filling a form hands
     * the site its values, but pressing its button is the request the site actually acts on, so it
     * needs its own answer. Off by default, and only read when [autofillPasswords] is on — with
     * nothing filled there is nothing to submit. See [signInAfterFill].
     */
    val autofillSubmit: Boolean = false,
    /**
     * Offer to save a login the page just submitted.
     *
     * Also off by default, and separate from [autofillPasswords]: reading the vault and writing
     * to it are different levels of involvement, and a browser that starts collecting logins
     * without being told to is not the one this app is trying to be.
     */
    val savePasswordPrompts: Boolean = false,
    /**
     * Require the device's own unlock — fingerprint, face, or the PIN behind them — before the
     * password vault opens. Off by default, like every other vault gate here.
     */
    val biometricVault: Boolean = false,
    /**
     * Download the filter lists on a weekly schedule instead of only when asked.
     *
     * The one setting that lets BrowSe make a request on its own, so it is off until the user
     * turns it on, and the dialog that offers it says what it fetches.
     */
    val scheduledFilterRefresh: Boolean = false,

    // Data
    val saveBrowsingData: Boolean = true,
    val clearOnExit: Boolean = false,

    // Fingerprint faking
    val fingerprintMode: FingerprintMode = FingerprintMode.OFF,
    val fingerprintDeviceIndex: Int = 0,
    val fingerprintSeed: Long = 0L,
    val spoofCanvas: Boolean = true,
    val spoofAudio: Boolean = true,
    val spoofWebgl: Boolean = true,
    val spoofScreen: Boolean = true,
) {

    /**
     * True when a fill should also press the page's submit control.
     *
     * Both switches in one place: [autofillSubmit] is what the user asked for, while
     * [autofillPasswords] decides whether anything was filled at all. Reading this instead of the
     * raw flag keeps the settings row, the bar's label and the script call from drifting apart.
     */
    val signInAfterFill: Boolean get() = autofillPasswords && autofillSubmit

    /** True when the WebView must be rebuilt (UA, client hints, document scripts). */
    fun fingerprintSignature(): String =
        "$fingerprintMode|$fingerprintDeviceIndex|$fingerprintSeed|$spoofCanvas|" +
            "$spoofAudio|$spoofWebgl|$spoofScreen|$doNotTrack|$blockAds|$cosmeticFiltering"
}

/** A search provider shown on the new tab page and used for address-bar queries. */
data class SearchEngine(
    val id: String,
    val name: String,
    val description: String,
    /** `%s` is replaced with the percent-encoded query. */
    val template: String,
    val accent: Long,
) {
    fun searchUrl(query: String): String =
        template.replace("%s", Uri.encode(query.trim()))

    fun host(): String = runCatching { Uri.parse(template).host ?: name }.getOrDefault(name)
}

object SearchEngines {
    val all: List<SearchEngine> = listOf(
        SearchEngine(
            id = "google",
            name = "Google",
            description = "Most results, personalised by Google",
            template = "https://www.google.com/search?q=%s",
            accent = 0xFF4285F4,
        ),
        SearchEngine(
            id = "duckduckgo",
            name = "DuckDuckGo",
            description = "No tracking, no search history",
            template = "https://duckduckgo.com/?q=%s",
            accent = 0xFFDE5833,
        ),
        SearchEngine(
            id = "startpage",
            name = "Startpage",
            description = "Google results without the profiling",
            template = "https://www.startpage.com/sp/search?query=%s",
            accent = 0xFF6573FF,
        ),
        SearchEngine(
            id = "brave",
            name = "Brave Search",
            description = "Independent index, private by default",
            template = "https://search.brave.com/search?q=%s",
            accent = 0xFFFB542B,
        ),
        SearchEngine(
            id = "bing",
            name = "Bing",
            description = "Microsoft's search engine",
            template = "https://www.bing.com/search?q=%s",
            accent = 0xFF008373,
        ),
        SearchEngine(
            id = "ecosia",
            name = "Ecosia",
            description = "Search that plants trees",
            template = "https://www.ecosia.org/search?q=%s",
            accent = 0xFF2A6E3F,
        ),
    )

    fun byId(id: String): SearchEngine = all.firstOrNull { it.id == id } ?: all.first()
}
