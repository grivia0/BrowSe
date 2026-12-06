package dev.browse.browser.web

import android.app.Activity
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.WebChromeClient
import android.widget.FrameLayout
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/**
 * Hosts the full-screen video a page asks for through `WebChromeClient.onShowCustomView`.
 *
 * HTML5 fullscreen is a hand-off, not a layout change: the page builds a `View` for the video and
 * the embedder is expected to put it on screen itself. A WebView without that hook — which is what
 * BrowSe shipped — silently drops the request, so YouTube's fullscreen button (and every other
 * site's) did nothing, in both the mobile and the desktop layout.
 *
 * The view goes into a black container added on top of the window's decor, above the Compose
 * chrome: the video covers the address bar and the bottom bar exactly as it covers them in a
 * browser with a native player, and removing the container is all it takes to get them back.
 * System bars are hidden for the duration and the screen is kept awake, which is what watching a
 * video full-screen means on a phone.
 *
 * The callback is the page's own "I am leaving fullscreen" handle. It is only invoked when the
 * *browser* ends fullscreen (a tab switch, the activity closing) so the page can exit its state;
 * when the page ends it itself, Chromium calls `onHideCustomView` and the callback must not be
 * used again.
 */
class FullscreenVideo(private val activity: Activity) {

    private var overlay: FrameLayout? = null
    private var callback: WebChromeClient.CustomViewCallback? = null

    /** True while a page's video is covering the window. */
    val active: Boolean get() = overlay != null

    fun show(view: View, callback: WebChromeClient.CustomViewCallback?) {
        val window = activity.window
        val decor = window?.decorView as? ViewGroup
        if (decor == null) {
            callback?.onCustomViewHidden()
            return
        }
        if (overlay != null) {
            // A second request while one video is on screen: refuse it rather than stacking.
            callback?.onCustomViewHidden()
            return
        }
        val container = FrameLayout(activity).apply {
            setBackgroundColor(Color.BLACK)
            addView(
                view,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                ),
            )
        }
        decor.addView(
            container,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
        overlay = container
        this.callback = callback
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowInsetsControllerCompat(window, decor).apply {
            systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    /**
     * Ends fullscreen.
     *
     * @param notifyPage true when the browser is the one ending it; the page then gets the
     *   callback so it can leave its own fullscreen state.
     */
    fun hide(notifyPage: Boolean) {
        val container = overlay ?: return
        overlay = null
        val pending = callback
        callback = null
        val window = activity.window
        runCatching {
            // Detach the video view first: it belongs to the page, and the container only ever
            // held that one child.
            container.removeAllViews()
            (container.parent as? ViewGroup)?.removeView(container)
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            if (window != null) {
                WindowInsetsControllerCompat(window, window.decorView)
                    .show(WindowInsetsCompat.Type.systemBars())
            }
        }
        if (notifyPage) runCatching { pending?.onCustomViewHidden() }
    }
}
