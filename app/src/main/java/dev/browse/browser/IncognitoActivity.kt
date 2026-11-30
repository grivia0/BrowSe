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

/**
 * Incognito browsing, running in its own process (see the manifest) with a separate WebView
 * data directory. Nothing here is persisted: the store instance is in-memory only.
 */
class IncognitoActivity : ComponentActivity() {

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
            incognito = true,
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
        )
        intent?.data?.toString()?.let { controller.loadInput(it) }

        setContent {
            BrowserScreen(
                controller = controller,
                settingsRepo = app.settings,
                onNewIncognito = null,
                // Leaving the session is all this screen can do: finishing clears the
                // process' cookies, storage and history in onDestroy.
                onCloseIncognito = { finish() },
            )
        }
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
            controller.dispose()
            clearIncognitoData()
        }
        super.onDestroy()
    }

    private fun clearIncognitoData() {
        runCatching {
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
            WebStorage.getInstance().deleteAllData()
            WebViewDatabase.getInstance(this).clearHttpAuthUsernamePassword()
        }
    }
}
