package dev.browse.browser.ui.theme

import android.graphics.Color as AndroidColor
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.core.graphics.drawable.toDrawable
import dev.browse.browser.data.AppSettings
import dev.browse.browser.data.isDarkTheme
import dev.browse.browser.data.themeBackgroundArgb

/**
 * Edge-to-edge plus window background for the moment before Compose has drawn anything.
 *
 * [enableEdgeToEdge] without arguments decides the bar scrims and icon colours from the
 * *system* theme, which disagrees with BrowSe whenever the user pins the app to Light or
 * Dark. Resolving the theme from [settings] here means the first frame and the system bars
 * already use the app's palette; `BrowSeTheme` takes over once Compose is up.
 */
fun ComponentActivity.applyBrowseWindowChrome(settings: AppSettings) {
    val dark = isDarkTheme(this, settings.themeMode)
    window.setBackgroundDrawable(themeBackgroundArgb(this, settings.themeMode).toDrawable())
    enableEdgeToEdge(
        statusBarStyle = if (dark) {
            SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        } else {
            SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
        },
        navigationBarStyle = if (dark) {
            SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        } else {
            SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
        },
    )
}
