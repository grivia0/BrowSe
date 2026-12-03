package dev.browse.browser.web

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import dev.browse.browser.R
import dev.browse.browser.WebAppActivity
import dev.browse.browser.data.TabGroupColors
import kotlin.math.abs

/**
 * Pins a page to the home screen as a web app.
 *
 * A pinned shortcut is the platform's own mechanism (no extra permission, no service), and it
 * launches [WebAppActivity] — BrowSe's WebView, not the site's PWA. That is the point: the
 * shortcut keeps the filter engine, the fingerprint profile, HTTPS upgrading and third-party
 * cookie blocking, which a site-installed web app would not.
 *
 * The icon is generated from the host: a letter on a colour picked by the host's hash. Sites are
 * asked for nothing — fetching a favicon would leak that the shortcut exists before the user
 * opens it — and two pinned sites still look different on the launcher.
 */
object WebAppShortcuts {

    /** Distinct outcomes so the UI can say what actually happened. */
    enum class Result { REQUESTED, UNSUPPORTED, INVALID }

    private const val ID_PREFIX = "webapp-"
    private const val ICON_SIZE = 192
    private const val MAX_LABEL = 40

    fun pin(context: Context, url: String, title: String): Result {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return Result.INVALID
        val scheme = uri.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") return Result.INVALID
        val host = uri.host?.removePrefix("www.")?.takeIf { it.isNotBlank() } ?: return Result.INVALID
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) return Result.UNSUPPORTED

        val label = title.trim().ifBlank { host }.take(MAX_LABEL)
        val intent = Intent(context, WebAppActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = uri
            putExtra(WebAppActivity.EXTRA_URL, url)
            putExtra(WebAppActivity.EXTRA_TITLE, label)
        }
        val shortcut = ShortcutInfoCompat.Builder(context, shortcutId(url))
            .setShortLabel(label)
            .setLongLabel(label)
            .setIcon(monogram(context, host))
            .setIntent(intent)
            .build()
        return if (ShortcutManagerCompat.requestPinShortcut(context, shortcut, null)) {
            Result.REQUESTED
        } else {
            Result.UNSUPPORTED
        }
    }

    /** Stable per URL, so pinning the same page twice targets the same shortcut. */
    fun shortcutId(url: String): String = ID_PREFIX + Integer.toHexString(url.hashCode())

    private fun monogram(context: Context, host: String): IconCompat = runCatching {
        val bitmap = Bitmap.createBitmap(ICON_SIZE, ICON_SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val palette = TabGroupColors.all
        canvas.drawColor(palette[abs(host.hashCode()) % palette.size].toInt())
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = ICON_SIZE * 0.54f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        val letter = host.firstOrNull()?.uppercaseChar()?.toString() ?: "?"
        val baseline = ICON_SIZE / 2f - (paint.descent() + paint.ascent()) / 2f
        canvas.drawText(letter, ICON_SIZE / 2f, baseline, paint)
        IconCompat.createWithAdaptiveBitmap(bitmap)
    }.getOrElse {
        IconCompat.createWithResource(context, R.mipmap.ic_launcher)
    }
}
