package dev.browse.browser

import android.app.Application
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import dev.browse.browser.data.BrowserStore
import dev.browse.browser.data.SettingsRepository
import dev.browse.browser.data.vault.PasswordVault
import dev.browse.browser.filter.FilterLists
import dev.browse.browser.filter.FilterRefreshSchedule
import dev.browse.browser.web.BrowserLocale

/**
 * Process-wide singletons for BrowSe.
 *
 * The manifest runs [IncognitoActivity] in `:incognito`, so this class is instantiated once
 * per process. That gives incognito its own [SettingsRepository] and an in-memory
 * [BrowserStore] while the filter lists are parsed independently in each process.
 */
class BrowSeApp : Application() {

    lateinit var settings: SettingsRepository
        private set

    lateinit var store: BrowserStore
        private set

    /**
     * The password vault, or null in the `:incognito` process.
     *
     * Incognito must not read or write stored secrets: a vault instance there would share the
     * same file with the main process and could overwrite it with stale data.
     */
    var vault: PasswordVault? = null
        private set

    /** True when this instance lives in the `:incognito` process. */
    val isIncognitoProcess: Boolean by lazy {
        getProcessName() == "$packageName:incognito"
    }

    override fun onCreate() {
        super.onCreate()
        if (isIncognitoProcess) {
            // Must run before the first WebView exists in this process: it moves cookies,
            // cache, localStorage and form data into a process-private directory.
            WebView.setDataDirectorySuffix("incognito")
            runCatching {
                CookieManager.getInstance().removeAllCookies(null)
                CookieManager.getInstance().flush()
                WebStorage.getInstance().deleteAllData()
            }
        }
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)
        settings = SettingsRepository(this)
        // Before the first WebView: Chromium snapshots the default locale for Accept-Language.
        BrowserLocale.apply(BrowserLocale.resolve(settings.current.webLanguage))
        store = BrowserStore(this, persistent = !isIncognitoProcess)
        if (!isIncognitoProcess) vault = PasswordVault(this)
        FilterLists.init(this)
        if (!isIncognitoProcess) {
            // The schedule follows the setting: enqueued when it is on, cancelled when it is off.
            // Done at every start so a job cannot outlive the switch that created it.
            FilterRefreshSchedule.sync(this, settings.current.scheduledFilterRefresh)
        }
    }
}
