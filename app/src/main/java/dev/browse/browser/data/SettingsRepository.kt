package dev.browse.browser.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom

/**
 * Single source of truth for [AppSettings], backed by SharedPreferences.
 *
 * One instance lives in [dev.browse.browser.BrowSeApp], so every Compose screen and the
 * browser engine observe the same [StateFlow]. Writes happen synchronously in memory and
 * asynchronously on disk (`apply()`), which is all this data volume needs.
 */
class SettingsRepository(context: Context) {

    private val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    /** Latest snapshot for non-Compose callers. */
    val current: AppSettings get() = _settings.value

    init {
        if (!prefs.contains(KEY_FP_SEED)) {
            prefs.edit().putLong(KEY_FP_SEED, SecureRandom().nextLong()).apply()
        }
    }

    fun update(transform: (AppSettings) -> AppSettings) {
        synchronized(this) {
            val next = transform(_settings.value)
            persist(next)
            _settings.value = next
        }
    }

    fun setThemeMode(mode: ThemeMode) = update { it.copy(themeMode = mode) }
    fun setDynamicColor(enabled: Boolean) = update { it.copy(dynamicColor = enabled) }
    fun setSearchEngine(id: String) = update { it.copy(searchEngineId = id) }
    fun setWebLanguage(tag: String) = update { it.copy(webLanguage = tag) }
    fun setFingerprintMode(mode: FingerprintMode) = update { it.copy(fingerprintMode = mode) }
    fun setFingerprintDevice(index: Int) = update { it.copy(fingerprintDeviceIndex = index) }

    /** Re-rolls the seed and picks a different device, i.e. a brand new identity. */
    fun shuffleFingerprintIdentity() = update {
        it.copy(
            fingerprintSeed = SecureRandom().nextLong(),
            fingerprintDeviceIndex = SecureRandom().nextInt(1_000_000),
        )
    }

    fun resetAll() {
        synchronized(this) {
            prefs.edit().clear().apply()
            val fresh = AppSettings(fingerprintSeed = SecureRandom().nextLong())
            persist(fresh)
            _settings.value = fresh
        }
    }

    // ---------------------------------------------------------------- load/save

    private fun load(): AppSettings {
        val d = AppSettings()
        return AppSettings(
            searchEngineId = prefs.getString(KEY_SEARCH, d.searchEngineId) ?: d.searchEngineId,
            restoreTabs = prefs.getBoolean(KEY_RESTORE, d.restoreTabs),
            showFullUrl = prefs.getBoolean(KEY_FULL_URL, d.showFullUrl),
            webLanguage = prefs.getString(KEY_LANGUAGE, d.webLanguage) ?: d.webLanguage,
            themeMode = enumOr(prefs.getString(KEY_THEME, null), d.themeMode),
            dynamicColor = prefs.getBoolean(KEY_DYNAMIC, d.dynamicColor),
            newTabStyleId = prefs.getString(KEY_NTP_STYLE, d.newTabStyleId) ?: d.newTabStyleId,
            greetingName = prefs.getString(KEY_GREETING, d.greetingName) ?: d.greetingName,
            showShortcuts = prefs.getBoolean(KEY_SHORTCUTS_ON, d.showShortcuts),
            showFrequentSites = prefs.getBoolean(KEY_FREQUENT, d.showFrequentSites),
            customShortcuts = decodeShortcuts(prefs.getString(KEY_SHORTCUTS, null)),
            blockAds = prefs.getBoolean(KEY_BLOCK_ADS, d.blockAds),
            blockTrackers = prefs.getBoolean(KEY_BLOCK_TRACKERS, d.blockTrackers),
            cosmeticFiltering = prefs.getBoolean(KEY_COSMETIC, d.cosmeticFiltering),
            blockThirdPartyCookies = prefs.getBoolean(KEY_THIRD_PARTY_COOKIES, d.blockThirdPartyCookies),
            httpsOnly = prefs.getBoolean(KEY_HTTPS_ONLY, d.httpsOnly),
            doNotTrack = prefs.getBoolean(KEY_DNT, d.doNotTrack),
            safeBrowsing = prefs.getBoolean(KEY_SAFE_BROWSING, d.safeBrowsing),
            javaScriptEnabled = prefs.getBoolean(KEY_JAVASCRIPT, d.javaScriptEnabled),
            autofillPasswords = prefs.getBoolean(KEY_AUTOFILL, d.autofillPasswords),
            autofillSubmit = prefs.getBoolean(KEY_AUTOFILL_SUBMIT, d.autofillSubmit),
            savePasswordPrompts = prefs.getBoolean(KEY_SAVE_PASSWORD, d.savePasswordPrompts),
            biometricVault = prefs.getBoolean(KEY_BIOMETRIC, d.biometricVault),
            scheduledFilterRefresh = prefs.getBoolean(KEY_FILTER_SCHEDULE, d.scheduledFilterRefresh),
            saveBrowsingData = prefs.getBoolean(KEY_SAVE_DATA, d.saveBrowsingData),
            clearOnExit = prefs.getBoolean(KEY_CLEAR_EXIT, d.clearOnExit),
            fingerprintMode = enumOr(prefs.getString(KEY_FP_MODE, null), d.fingerprintMode),
            fingerprintDeviceIndex = prefs.getInt(KEY_FP_DEVICE, d.fingerprintDeviceIndex),
            fingerprintSeed = prefs.getLong(KEY_FP_SEED, d.fingerprintSeed),
            spoofCanvas = prefs.getBoolean(KEY_FP_CANVAS, d.spoofCanvas),
            spoofAudio = prefs.getBoolean(KEY_FP_AUDIO, d.spoofAudio),
            spoofWebgl = prefs.getBoolean(KEY_FP_WEBGL, d.spoofWebgl),
            spoofScreen = prefs.getBoolean(KEY_FP_SCREEN, d.spoofScreen),
        )
    }

    private fun persist(s: AppSettings) {
        prefs.edit()
            .putString(KEY_SEARCH, s.searchEngineId)
            .putBoolean(KEY_RESTORE, s.restoreTabs)
            .putBoolean(KEY_FULL_URL, s.showFullUrl)
            .putString(KEY_LANGUAGE, s.webLanguage)
            .putString(KEY_THEME, s.themeMode.name)
            .putBoolean(KEY_DYNAMIC, s.dynamicColor)
            .putString(KEY_NTP_STYLE, s.newTabStyleId)
            .putString(KEY_GREETING, s.greetingName)
            .putBoolean(KEY_SHORTCUTS_ON, s.showShortcuts)
            .putBoolean(KEY_FREQUENT, s.showFrequentSites)
            .putString(KEY_SHORTCUTS, encodeShortcuts(s.customShortcuts))
            .putBoolean(KEY_BLOCK_ADS, s.blockAds)
            .putBoolean(KEY_BLOCK_TRACKERS, s.blockTrackers)
            .putBoolean(KEY_COSMETIC, s.cosmeticFiltering)
            .putBoolean(KEY_THIRD_PARTY_COOKIES, s.blockThirdPartyCookies)
            .putBoolean(KEY_HTTPS_ONLY, s.httpsOnly)
            .putBoolean(KEY_DNT, s.doNotTrack)
            .putBoolean(KEY_SAFE_BROWSING, s.safeBrowsing)
            .putBoolean(KEY_JAVASCRIPT, s.javaScriptEnabled)
            .putBoolean(KEY_AUTOFILL, s.autofillPasswords)
            .putBoolean(KEY_AUTOFILL_SUBMIT, s.autofillSubmit)
            .putBoolean(KEY_SAVE_PASSWORD, s.savePasswordPrompts)
            .putBoolean(KEY_BIOMETRIC, s.biometricVault)
            .putBoolean(KEY_FILTER_SCHEDULE, s.scheduledFilterRefresh)
            .putBoolean(KEY_SAVE_DATA, s.saveBrowsingData)
            .putBoolean(KEY_CLEAR_EXIT, s.clearOnExit)
            .putString(KEY_FP_MODE, s.fingerprintMode.name)
            .putInt(KEY_FP_DEVICE, s.fingerprintDeviceIndex)
            .putLong(KEY_FP_SEED, s.fingerprintSeed)
            .putBoolean(KEY_FP_CANVAS, s.spoofCanvas)
            .putBoolean(KEY_FP_AUDIO, s.spoofAudio)
            .putBoolean(KEY_FP_WEBGL, s.spoofWebgl)
            .putBoolean(KEY_FP_SCREEN, s.spoofScreen)
            .apply()
    }

    private inline fun <reified T : Enum<T>> enumOr(raw: String?, fallback: T): T =
        raw?.let { value -> runCatching { enumValueOf<T>(value) }.getOrNull() } ?: fallback

    private fun encodeShortcuts(shortcuts: List<Shortcut>): String {
        val array = JSONArray()
        shortcuts.forEach { s ->
            array.put(JSONObject().put("label", s.label).put("url", s.url))
        }
        return array.toString()
    }

    private fun decodeShortcuts(raw: String?): List<Shortcut> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { i ->
                val o = array.optJSONObject(i) ?: return@mapNotNull null
                val url = o.optString("url")
                if (url.isBlank()) null else Shortcut(o.optString("label", url), url)
            }
        }.getOrDefault(emptyList())
    }

    private companion object {
        const val PREF_NAME = "browse.settings"

        const val KEY_SEARCH = "search.engine"
        const val KEY_RESTORE = "general.restore_tabs"
        const val KEY_FULL_URL = "general.full_url"
        const val KEY_LANGUAGE = "general.language"
        const val KEY_THEME = "appearance.theme"
        const val KEY_DYNAMIC = "appearance.dynamic"
        const val KEY_NTP_STYLE = "appearance.ntp_style"
        const val KEY_GREETING = "appearance.greeting"
        const val KEY_SHORTCUTS_ON = "appearance.shortcuts_on"
        const val KEY_FREQUENT = "appearance.frequent"
        const val KEY_SHORTCUTS = "appearance.shortcuts"
        const val KEY_BLOCK_ADS = "privacy.block_ads"
        const val KEY_BLOCK_TRACKERS = "privacy.block_trackers"
        const val KEY_COSMETIC = "privacy.cosmetic"
        const val KEY_THIRD_PARTY_COOKIES = "privacy.third_party_cookies"
        const val KEY_HTTPS_ONLY = "privacy.https_only"
        const val KEY_DNT = "privacy.dnt"
        const val KEY_SAFE_BROWSING = "privacy.safe_browsing"
        const val KEY_JAVASCRIPT = "privacy.javascript"
        const val KEY_AUTOFILL = "privacy.autofill_passwords"
        const val KEY_AUTOFILL_SUBMIT = "privacy.autofill_submit"
        const val KEY_SAVE_PASSWORD = "privacy.save_password_prompts"
        const val KEY_BIOMETRIC = "privacy.biometric_vault"
        const val KEY_FILTER_SCHEDULE = "privacy.filter_schedule"
        const val KEY_SAVE_DATA = "data.save"
        const val KEY_CLEAR_EXIT = "data.clear_on_exit"
        const val KEY_FP_MODE = "fingerprint.mode"
        const val KEY_FP_DEVICE = "fingerprint.device"
        const val KEY_FP_SEED = "fingerprint.seed"
        const val KEY_FP_CANVAS = "fingerprint.canvas"
        const val KEY_FP_AUDIO = "fingerprint.audio"
        const val KEY_FP_WEBGL = "fingerprint.webgl"
        const val KEY_FP_SCREEN = "fingerprint.screen"
    }
}
