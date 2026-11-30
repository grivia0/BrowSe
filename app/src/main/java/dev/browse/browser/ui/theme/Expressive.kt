package dev.browse.browser.ui.theme

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.spring
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The Material 3 Expressive motion scheme, expressed as the published spring tokens.
 *
 * Material 3 1.4 ships the `MotionScheme` interface and `MaterialExpressiveTheme` as internal
 * API (the expressive theming surface is public from 1.5.0-alpha), so the documented springs are
 * declared here and handed to the individual animation calls instead. The names, damping ratios
 * and stiffness values are the ones from `md.sys.motion.spring.*` in the expressive scheme, so
 * swapping to `MaterialTheme.motionScheme` later is a one-line change per call site.
 *
 * Spatial springs may overshoot — they are for position, size and corner radius, where a small
 * bounce reads as energy. Effects springs are critically damped, because a bouncing colour or
 * opacity reads as a glitch.
 */
object ExpressiveMotion {
    /** Default spatial: page and tab transitions, expanding containers, sheet entrances. */
    fun <T> defaultSpatialSpec(): FiniteAnimationSpec<T> =
        spring(dampingRatio = 0.8f, stiffness = 380f)

    /** Fast spatial: small, repeated movements such as the toolbar actions collapsing. */
    fun <T> fastSpatialSpec(): FiniteAnimationSpec<T> =
        spring(dampingRatio = 0.6f, stiffness = 800f)

    /** Slow spatial: large surfaces moving further, e.g. a full-screen sheet. */
    fun <T> slowSpatialSpec(): FiniteAnimationSpec<T> =
        spring(dampingRatio = 0.8f, stiffness = 200f)

    /** Default effects: the general-purpose fade. */
    fun <T> defaultEffectsSpec(): FiniteAnimationSpec<T> =
        spring(dampingRatio = 1f, stiffness = 1600f)

    /** Fast effects: content fading in place while something else moves. */
    fun <T> fastEffectsSpec(): FiniteAnimationSpec<T> =
        spring(dampingRatio = 1f, stiffness = 3800f)

    /** Slow effects: long, deliberate cross-fades between whole screens. */
    fun <T> slowEffectsSpec(): FiniteAnimationSpec<T> =
        spring(dampingRatio = 1f, stiffness = 800f)
}

/** M3 elevation levels: level 0–5 map to these heights. Surfaces use tone, not elevation. */
object ElevationLevels {
    val level0 = 0.dp
    val level1 = 1.dp
    val level2 = 3.dp
    val level3 = 6.dp
    val level4 = 8.dp
    val level5 = 12.dp
}

/**
 * The M3 Expressive *emphasized* type scale: identical size and line height to the baseline
 * styles, with a heavier weight and slightly adjusted tracking.
 *
 * Emphasized styles are opted into per element for hierarchy — headlines, selected rows, the
 * label of the one emphasized action on a screen. They are never a blanket replacement for the
 * baseline scale, so both are used together.
 */
object Emphasized {
    val displayLarge: TextStyle
        @Composable @ReadOnlyComposable
        get() = MaterialTheme.typography.displayLarge.copy(
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.sp,
        )

    val displayMedium: TextStyle
        @Composable @ReadOnlyComposable
        get() = MaterialTheme.typography.displayMedium.copy(
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.sp,
        )

    val displaySmall: TextStyle
        @Composable @ReadOnlyComposable
        get() = MaterialTheme.typography.displaySmall.copy(
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.sp,
        )

    val headlineLarge: TextStyle
        @Composable @ReadOnlyComposable
        get() = MaterialTheme.typography.headlineLarge.copy(
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.sp,
        )

    val headlineMedium: TextStyle
        @Composable @ReadOnlyComposable
        get() = MaterialTheme.typography.headlineMedium.copy(
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.sp,
        )

    val headlineSmall: TextStyle
        @Composable @ReadOnlyComposable
        get() = MaterialTheme.typography.headlineSmall.copy(
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.sp,
        )

    val titleLarge: TextStyle
        @Composable @ReadOnlyComposable
        get() = MaterialTheme.typography.titleLarge.copy(
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.sp,
        )

    val titleMedium: TextStyle
        @Composable @ReadOnlyComposable
        get() = MaterialTheme.typography.titleMedium.copy(
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.15.sp,
        )

    val titleSmall: TextStyle
        @Composable @ReadOnlyComposable
        get() = MaterialTheme.typography.titleSmall.copy(
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.1.sp,
        )

    val bodyLarge: TextStyle
        @Composable @ReadOnlyComposable
        get() = MaterialTheme.typography.bodyLarge.copy(
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.15.sp,
        )

    val bodyMedium: TextStyle
        @Composable @ReadOnlyComposable
        get() = MaterialTheme.typography.bodyMedium.copy(
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.25.sp,
        )

    val bodySmall: TextStyle
        @Composable @ReadOnlyComposable
        get() = MaterialTheme.typography.bodySmall.copy(
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.4.sp,
        )

    val labelLarge: TextStyle
        @Composable @ReadOnlyComposable
        get() = MaterialTheme.typography.labelLarge.copy(
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.1.sp,
        )

    val labelMedium: TextStyle
        @Composable @ReadOnlyComposable
        get() = MaterialTheme.typography.labelMedium.copy(
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.5.sp,
        )

    val labelSmall: TextStyle
        @Composable @ReadOnlyComposable
        get() = MaterialTheme.typography.labelSmall.copy(
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.5.sp,
        )
}
