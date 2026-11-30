package dev.browse.browser.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.browse.browser.ui.theme.Emphasized
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * A titled, rounded group of rows, matching Material 3 preference lists.
 *
 * The group is a `surface container low` surface — a container role, not a translucent variant —
 * so it separates from the page in both light and dark themes without stacking alpha over an
 * already-tinted background. The header is a `title small` label in `primary` and sentence case:
 * M3 section headers rely on the role colour for grouping, and all-caps micro-labels make long
 * or translated titles hard to scan.
 */
@Composable
fun SectionCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 16.dp)) {
        Text(
            text = title,
            style = Emphasized.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 28.dp, end = 28.dp, bottom = 6.dp),
        )
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        ) {
            Column(Modifier.padding(vertical = 4.dp), content = content)
        }
    }
}

/**
 * Label + optional description with a trailing switch, as an M3 list item.
 *
 * `ListItem` is the component the spec builds settings rows from: it owns the 56dp single-line
 * and 72dp two-line heights, the 16dp insets and the headline/supporting type roles, so the rows
 * stay aligned with every other list in the app instead of re-deriving those numbers by hand.
 *
 * The row is the switch, not a container that happens to hold one: it carries `Role.Switch`
 * toggle semantics and the switch itself is indicator-only (`onCheckedChange = null`), so
 * TalkBack announces one control for the row instead of a label plus a second, duplicate switch.
 */
@Composable
fun SettingSwitch(
    title: String,
    description: String? = null,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    ListItem(
        headlineContent = {
            Text(
                title,
                style = Emphasized.bodyLarge,
                color = if (enabled) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurface.copy(alpha = DISABLED_ALPHA)
                },
            )
        },
        supportingContent = if (description != null) {
            { Text(description, style = MaterialTheme.typography.bodyMedium) }
        } else {
            null
        },
        trailingContent = {
            Switch(checked = checked, onCheckedChange = null, enabled = enabled)
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            ),
    )
}

/** Label + optional value with a chevron, for opening dialogs and sub-screens. */
@Composable
fun SettingRow(
    title: String,
    value: String? = null,
    description: String? = null,
    icon: ImageVector? = null,
    onClick: (() -> Unit)? = null,
) {
    ListItem(
        headlineContent = { Text(title, style = Emphasized.bodyLarge) },
        supportingContent = if (description != null) {
            { Text(description, style = MaterialTheme.typography.bodyMedium) }
        } else {
            null
        },
        leadingContent = if (icon != null) {
            {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            null
        },
        trailingContent = if (value != null || onClick != null) {
            {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (value != null) {
                        Text(
                            text = value,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 200.dp),
                        )
                    }
                    if (onClick != null) {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            null
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
    )
}

/** M3's disabled-content alpha, used to dim a row's headline without a custom content colour. */
private const val DISABLED_ALPHA = 0.38f

/**
 * Full-screen panel with a back arrow, used by every secondary screen.
 *
 * The bar is a flat `surface` bar with the emphasized title style rather than a tinted one: the
 * panel body already sits on `surface`, so tinting the bar would add a second tone with no
 * information in it. The scroll tint is `surface container` so the bar still separates from
 * content once it scrolls underneath.
 *
 * `floatingActionButton` is the screen's one primary action (the tab switcher's "new tab"), which
 * is where M3 puts it — a FAB, not a second app-bar icon, so the action stays reachable at the
 * bottom of a list.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PanelScaffold(
    title: String,
    onBack: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        floatingActionButton = floatingActionButton,
        topBar = {
            TopAppBar(
                title = { Text(title, style = Emphasized.titleLarge) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = actions,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
            )
        },
    ) { padding -> content(padding) }
}

/**
 * The "nothing here yet" state for lists.
 *
 * The glyph sits in a tonal pill so the state reads as a designed empty surface rather than a
 * stray icon: `secondary container` is the same accent the selected rows use, which keeps empty
 * and populated states in one visual family.
 */
@Composable
fun EmptyState(title: String, message: String, icon: ImageVector? = null) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (icon != null) {
            Surface(
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(72.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, modifier = Modifier.size(32.dp))
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        Text(title, style = Emphasized.titleMedium, textAlign = TextAlign.Center)
        Text(
            message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/** "Today", "Yesterday" or a short date, for history and download sections. */
fun dayLabel(millis: Long): String {
    val format = SimpleDateFormat("yyyyDDD", Locale.getDefault())
    val target = format.format(Date(millis))
    val calendar = Calendar.getInstance()
    if (target == format.format(calendar.time)) return "Today"
    calendar.add(Calendar.DAY_OF_YEAR, -1)
    if (target == format.format(calendar.time)) return "Yesterday"
    return SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(millis))
}

fun timeLabel(millis: Long): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(millis))

/**
 * Drops text-field focus — and with it the keyboard — when the user taps inside this region.
 *
 * Compose only moves focus to an element that asks for it, so a tap on the page, a list row or a
 * bar button leaves a focused search field and its keyboard on screen. Browsers close the search
 * instead, which is what this reproduces.
 *
 * The gesture is read in the [PointerEventPass.Initial] pass and consumes nothing, so the tap
 * still reaches whatever was hit. Reading the initial pass rather than the main pass is also what
 * makes it fire for taps on children that handle their own clicks — "tap anything, the search
 * closes" — which the main pass would swallow. Leaving it installed while nothing is focused is
 * harmless: clearing an empty focus is a no-op.
 */
@Composable
fun Modifier.dismissTextFocusOnTap(): Modifier {
    val focusManager = LocalFocusManager.current
    return pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            focusManager.clearFocus()
        }
    }
}
