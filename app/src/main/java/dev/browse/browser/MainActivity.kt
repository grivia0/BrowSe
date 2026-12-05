package dev.browse.browser

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.ValueCallback
import android.webkit.WebStorage
import android.webkit.WebViewDatabase
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import dev.browse.browser.ui.BrowserController
import dev.browse.browser.ui.BrowserScreen
import dev.browse.browser.ui.theme.applyBrowseWindowChrome

/** Normal browsing. One WebView-backed controller per activity. */
class MainActivity : ComponentActivity() {

    private lateinit var controller: BrowserController
    private var pendingFileCallback: ValueCallback<Array<Uri>>? = null

    private val filePicker = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val callback = pendingFileCallback ?: return@registerForActivityResult
        pendingFileCallback = null
        val data = result.data
        val uris = if (result.resultCode == Activity.RESULT_OK) {
            when {
                data?.clipData != null -> {
                    val clip = data.clipData!!
                    Array(clip.itemCount) { index -> clip.getItemAt(index).uri }
                }
                data?.data != null -> arrayOf(data.data!!)
                else -> emptyArray()
            }
        } else {
            null
        }
        callback.onReceiveValue(uris)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val app = application as BrowSeApp
        applyBrowseWindowChrome(app.settings.current)
        controller = BrowserController(
            context = this,
            settingsRepo = app.settings,
            store = app.store,
            incognito = false,
            launchIntent = { intent -> runCatching { startActivity(intent) } },
            fileChooser = { params, callback ->
                pendingFileCallback?.onReceiveValue(null)
                pendingFileCallback = callback
                val intent = runCatching { params.createIntent() }.getOrElse {
                    Intent(Intent.ACTION_GET_CONTENT).apply { type = "*/*" }
                }
                runCatching { filePicker.launch(intent) }.onFailure {
                    pendingFileCallback = null
                    callback.onReceiveValue(null)
                }
            },
            vault = app.vault,
        )
        openIntentUrl(intent)

        setContent {
            BrowserScreen(
                controller = controller,
                settingsRepo = app.settings,
                onNewIncognito = { url ->
                    val intent = Intent(this, IncognitoActivity::class.java)
                    // The incognito activity loads `intent.data`, so "open link in incognito"
                    // starts that session directly on the link instead of on the start page.
                    if (!url.isNullOrBlank()) intent.data = Uri.parse(url)
                    startActivity(intent)
                },
                vault = app.vault,
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        openIntentUrl(intent)
    }

    private fun openIntentUrl(intent: Intent?) {
        val fromData = intent?.data?.toString()
        val fromText = intent?.getStringExtra(Intent.EXTRA_TEXT)
            ?.trim()
            ?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
        val url = fromData ?: fromText ?: return
        controller.loadInput(url)
    }

    override fun onResume() {
        super.onResume()
        controller.onResume()
    }

    override fun onPause() {
        controller.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        if (isFinishing) {
            if ((application as BrowSeApp).settings.current.clearOnExit) clearBrowsingData()
            controller.dispose()
        }
        super.onDestroy()
    }

    private fun clearBrowsingData() {
        val app = application as BrowSeApp
        app.store.clearHistory()
        runCatching {
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
            // Form data lives in the WebStorage partition since API 26, so deleting the
            // storage covers what the deprecated WebViewDatabase.clearFormData() cleared.
            WebStorage.getInstance().deleteAllData()
            WebViewDatabase.getInstance(this).clearHttpAuthUsernamePassword()
        }
    }
}
