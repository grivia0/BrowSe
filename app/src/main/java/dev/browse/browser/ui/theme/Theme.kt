package dev.browse.browser.ui.theme

import android.os.Build
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.WindowCompat
import dev.browse.browser.data.ThemeMode

// The neutral ramp is expanded to the full set of surface roles: the app bars, cards and sheets
// depend on the container tones to separate themselves from the page, and the tonal steps below
// are a single teal-tinted neutral palette rather than ad-hoc alphas.
private val LightColors = lightColorScheme(
    primary = Color(0xFF16637A),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFBDE9F8),
    onPrimaryContainer = Color(0xFF001F28),
    inversePrimary = Color(0xFF82CFF0),
    secondary = Color(0xFF4B626B),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFCEE7F1),
    onSecondaryContainer = Color(0xFF061F27),
    tertiary = Color(0xFF5A5C7E),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFDFE0FF),
    onTertiaryContainer = Color(0xFF171A36),
    background = Color(0xFFF6FAFC),
    onBackground = Color(0xFF171C1F),
    surface = Color(0xFFF6FAFC),
    onSurface = Color(0xFF171C1F),
    surfaceVariant = Color(0xFFDBE4E8),
    onSurfaceVariant = Color(0xFF3F484B),
    surfaceTint = Color(0xFF16637A),
    surfaceBright = Color(0xFFF6FAFC),
    surfaceDim = Color(0xFFD5DBDE),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF0F4F6),
    surfaceContainer = Color(0xFFEAEFF1),
    surfaceContainerHigh = Color(0xFFE4EAEC),
    surfaceContainerHighest = Color(0xFFDEE4E6),
    inverseSurface = Color(0xFF2B3134),
    inverseOnSurface = Color(0xFFECF1F3),
    outline = Color(0xFF6F797C),
    outlineVariant = Color(0xFFBFC8CB),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    scrim = Color(0xFF000000),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF82CFF0),
    onPrimary = Color(0xFF003544),
    primaryContainer = Color(0xFF004E63),
    onPrimaryContainer = Color(0xFFBDE9F8),
    inversePrimary = Color(0xFF16637A),
    secondary = Color(0xFFB2CBD5),
    onSecondary = Color(0xFF1D343C),
    secondaryContainer = Color(0xFF334A53),
    onSecondaryContainer = Color(0xFFCEE7F1),
    tertiary = Color(0xFFC3C4EB),
    onTertiary = Color(0xFF2C2E4C),
    tertiaryContainer = Color(0xFF434465),
    onTertiaryContainer = Color(0xFFDFE0FF),
    background = Color(0xFF0E1417),
    onBackground = Color(0xFFDEE3E5),
    surface = Color(0xFF0E1417),
    onSurface = Color(0xFFDEE3E5),
    surfaceVariant = Color(0xFF3F484B),
    onSurfaceVariant = Color(0xFFBEC8CB),
    surfaceTint = Color(0xFF82CFF0),
    surfaceBright = Color(0xFF343A3D),
    surfaceDim = Color(0xFF0E1417),
    surfaceContainerLowest = Color(0xFF090F11),
    surfaceContainerLow = Color(0xFF161D20),
    surfaceContainer = Color(0xFF1A2124),
    surfaceContainerHigh = Color(0xFF242C2F),
    surfaceContainerHighest = Color(0xFF2F373A),
    inverseSurface = Color(0xFFDEE3E5),
    inverseOnSurface = Color(0xFF2B3134),
    outline = Color(0xFF899396),
    outlineVariant = Color(0xFF3F484B),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    scrim = Color(0xFF000000),
)

/**
 * BrowSe's Material 3 theme, tuned to the Expressive spec.
 *
 * Dynamic colour is opt-in (and only available on Android 12+); the static palette is a
 * teal/blue scheme picked to match the launcher icon.
 *
 * The expressive *theming* entry point (`MaterialExpressiveTheme` with its `MotionScheme`) is
 * internal in the material3 version this project builds against, so the expressive character is
 * supplied in two ways instead: the full ramp of surface-container roles below, which the
 * expressive layouts depend on for separation, and the spring tokens in [ExpressiveMotion],
 * which are passed to the individual transitions. The browser's animations (page swap, tab
 * switch, toolbar collapse) are gesture-driven and interruptible, which is exactly the case
 * springs handle better than fixed-duration curves.
 */
@Composable
fun BrowSeTheme(
    mode: ThemeMode,
    dynamicColor: Boolean,
    content: @Composable () -> Unit,
) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val context = LocalContext.current
    val scheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> DarkColors
        else -> LightColors
    }
    WindowChrome(background = scheme.background, dark = dark)
    MaterialTheme(
        colorScheme = scheme,
        content = content,
    )
}

/**
 * Keeps the window behind Compose in sync with the resolved palette.
 *
 * The XML theme can only follow the *system* night mode, so the window (visible for the
 * first frame of a cold start, while the keyboard resizes the window, and anywhere the
 * Compose surface does not reach) would otherwise flash the other palette — white in dark
 * mode — or, with dynamic colour, a slightly different shade. The status/navigation bar
 * icons are pinned to the same decision so a forced Light/Dark theme keeps readable icons.
 */
@Composable
private fun WindowChrome(background: Color, dark: Boolean) {
    val window = LocalActivity.current?.window ?: return
    val argb = background.toArgb()
    val nightFlag = if (dark) 1 else 0
    val applied = remember(window) { intArrayOf(Int.MIN_VALUE, Int.MIN_VALUE) }
    SideEffect {
        if (applied[0] != argb) {
            applied[0] = argb
            window.setBackgroundDrawable(argb.toDrawable())
        }
        if (applied[1] != nightFlag) {
            applied[1] = nightFlag
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.isAppearanceLightStatusBars = !dark
            controller.isAppearanceLightNavigationBars = !dark
        }
    }
}
