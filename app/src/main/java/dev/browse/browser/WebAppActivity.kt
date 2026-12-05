package dev.browse.browser

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.webkit.ValueCallback
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import dev.browse.browser.ui.BrowserController
import dev.browse.browser.ui.WebAppScreen
import dev.browse.browser.ui.theme.applyBrowseWindowChrome

/**
 * A page pinned to the home screen, rendered as its own app.
 *
 * It runs the same [BrowserController] as the browser — same filter engine, same fingerprint
 * profile, same settings — but with `standaloneUrl` set: one tab, no tab persistence, and no
 * address bar. The result is a web app that behaves like a web app (its own task, its own
 * launcher entry, back goes through the site's history) while staying under BrowSe's privacy
 * pipeline, which is exactly what a site-installed PWA would not do.
 *
 * `android:taskAffinity=""` in the manifest puts each web app in its own task, so two pinned
 * sites appear as two entries in Recents and closing one does not close the other.
 */
class WebAppActivity : ComponentActivity() {

    companion object {
        const val EXTRA_URL = "dev.browse.browser.extra.WEB_APP_URL"
        const val EXTRA_TITLE = "dev.browse.browser.extra.WEB_APP_TITLE"
    }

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

        val url = intent?.getStringExtra(EXTRA_URL) ?: intent?.dataString
        // Only a web page can become a web app; anything else closes the activity instead of
        // handing an arbitrary scheme to the WebView.
        if (url == null || !(url.startsWith("http://") || url.startsWith("https://"))) {
            finish()
            return
        }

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
                val picker = runCatching { params.createIntent() }.getOrElse {
                    Intent(Intent.ACTION_GET_CONTENT).apply { type = "*/*" }
                }
                runCatching { filePicker.launch(picker) }.onFailure {
                    pendingFileCallback = null
                    callback.onReceiveValue(null)
                }
            },
            standaloneUrl = url,
            vault = app.vault,
        )
        val label = intent?.getStringExtra(EXTRA_TITLE).orEmpty()

        setContent {
            WebAppScreen(
                controller = controller,
                label = label,
                onClose = { finish() },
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
        if (isFinishing) controller.dispose()
        super.onDestroy()
    }
}
