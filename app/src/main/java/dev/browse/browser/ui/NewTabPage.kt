package dev.browse.browser.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.browse.browser.data.AppSettings
import dev.browse.browser.data.Shortcut
import dev.browse.browser.ui.theme.ElevationLevels
import dev.browse.browser.ui.theme.Emphasized
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val DefaultShortcuts = listOf(
    Shortcut("Wikipedia", "https://en.wikipedia.org"),
    Shortcut("YouTube", "https://m.youtube.com"),
    Shortcut("GitHub", "https://github.com"),
    Shortcut("Reddit", "https://www.reddit.com"),
    Shortcut("Hacker News", "https://news.ycombinator.com"),
    Shortcut("Mastodon", "https://mastodon.social"),
)

private fun greeting(): String {
    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    return when {
        hour < 5 -> "Good night"
        hour < 12 -> "Good morning"
        hour < 18 -> "Good afternoon"
        else -> "Good evening"
    }
}

/** "Good morning, Alex" — one line, because the name belongs to the greeting, not to a heading. */
private fun greetingLine(name: String): String {
    val trimmed = name.trim()
    return if (trimmed.isEmpty()) greeting() else "${greeting()}, $trimmed"
}

/** The one line here the user did not type: today's date, in the locale's own long form. */
private fun today(): String =
    SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(Date())

/**
 * A stable colour per shortcut.
 *
 * The grid used to be nine white initials on nine identical tiles; a colour derived from the
 * label makes each site recognisable at a glance, and deriving it (rather than fetching a favicon)
 * keeps the start page free of network requests — the privacy pitch of the whole app would not
 * survive a start page that phones home for icons.
 */
private fun accentFor(label: String): Color {
    val seed = label.fold(0) { hash, ch -> (hash * 31 + ch.code) and 0x7FFFFFFF }
    return Color.hsl(hue = (seed % 360).toFloat(), saturation = 0.45f, lightness = 0.42f)
}

/**
 * The start page: greeting and date, search box, shortcuts and most-visited sites.
 *
 * It is drawn with its own gradient rather than Material surfaces because it stands in
 * for a web page, not for app chrome. The type still comes from the M3 scale — the greeting and
 * the section labels use the emphasized variants — and the tiles use the M3 shape scale, so the
 * page reads as part of the app even though its background is not a theme surface.
 *
 * Nothing here reaches the network: the shortcut initials are coloured from their labels rather
 * than from favicons, so opening a tab tells nobody which sites the user keeps on their start page.
 */
@Composable
fun NewTabPage(
    settings: AppSettings,
    incognito: Boolean,
    frequent: List<Pair<String, String>>,
    searchEngineName: String,
    onSearch: (String) -> Unit,
    onOpen: (String) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val gradient = when (settings.newTabStyleId) {
        "mesh" -> listOf(Color(0xFF12232E), Color(0xFF1F3B4D), Color(0xFF2C5364))
        "plain" -> listOf(Color(0xFF1F2A30), Color(0xFF1F2A30))
        else -> listOf(Color(0xFF123C69), Color(0xFF1F6F8B), Color(0xFF2E9E9E))
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(gradient))
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            greetingLine(settings.greetingName),
            style = Emphasized.headlineMedium,
            color = Color.White,
            textAlign = TextAlign.Center,
        )
        Text(
            today(),
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White.copy(alpha = 0.72f),
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp),
        )
        if (incognito) {
            Row(
                modifier = Modifier
                    .padding(top = 12.dp)
                    .background(Color.White.copy(alpha = 0.14f), MaterialTheme.shapes.extraLarge)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    Icons.Filled.VisibilityOff,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(16.dp),
                )
                Text("Incognito", style = Emphasized.labelLarge, color = Color.White)
            }
        }

        Spacer(Modifier.height(24.dp))
        SearchField(
            query = query,
            onQueryChange = { query = it },
            engine = searchEngineName,
            onGo = { if (query.isNotBlank()) onSearch(query) },
        )

        if (settings.showShortcuts) {
            val shortcuts = settings.customShortcuts.ifEmpty { DefaultShortcuts }
            if (shortcuts.isNotEmpty()) {
                Spacer(Modifier.height(28.dp))
                shortcuts.chunked(3).forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        row.forEach { shortcut ->
                            ShortcutTile(
                                shortcut = shortcut,
                                modifier = Modifier.weight(1f),
                                onClick = { onOpen(shortcut.url) },
                            )
                        }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }

        if (settings.showFrequentSites && frequent.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(
                "Frequently visited",
                style = Emphasized.labelLarge,
                color = Color.White.copy(alpha = 0.7f),
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            )
            frequent.forEach { (host, title) ->
                FrequentRow(host = host, title = title, onClick = { onOpen("https://$host") })
            }
        }

        Spacer(Modifier.height(28.dp))
        Text(
            if (incognito) {
                "History, cookies and downloads are discarded when you close incognito."
            } else {
                "Ads and trackers are blocked by default."
            },
            style = MaterialTheme.typography.bodySmall,
            color = Color.White.copy(alpha = 0.6f),
            textAlign = TextAlign.Center,
        )
    }
}


@Composable
private fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    engine: String,
    onGo: () -> Unit,
) {
    // page-content styling (a light container on the gradient), but the M3 search geometry:
    // the extra-large shape and the elevation that makes it float over the page.
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = Color.White.copy(alpha = 0.94f),
        shadowElevation = ElevationLevels.level2,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.height(56.dp).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Search, contentDescription = null, tint = Color(0xFF1F6F8B))
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = Color(0xFF102027)),
                cursorBrush = SolidColor(Color(0xFF1F6F8B)),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onGo() }),
                modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
                decorationBox = { inner ->
                    Box {
                        if (query.isEmpty()) {
                            Text(
                                "Search with $engine",
                                style = MaterialTheme.typography.bodyLarge,
                                color = Color(0xFF5F6B70),
                            )
                        }
                        inner()
                    }
                },
            )
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(Icons.Filled.Close, contentDescription = "Clear", tint = Color(0xFF5F6B70))
                }
            }
        }
    }
}

@Composable
private fun ShortcutTile(
    shortcut: Shortcut,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = Color.White.copy(alpha = 0.12f),
        modifier = modifier,
        onClick = onClick,
    ) {
        Column(
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // The initial sits in the site's own colour: a tile is recognised by shape and colour
            // before its label is read, which is the point of a shortcut grid.
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .background(accentFor(shortcut.label), MaterialTheme.shapes.extraLarge),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    shortcut.label.take(1).uppercase(),
                    style = Emphasized.titleMedium,
                    color = Color.White,
                )
            }
            Text(
                shortcut.label,
                style = Emphasized.labelMedium,
                color = Color.White.copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/**
 * One frequently-visited site.
 *
 * The whole row is the control: an "Open" pill inside a row that goes nowhere splits one target
 * into two, and the pill is the smaller half. A chevron says the row is a way in without adding a
 * second hit area to maintain.
 */
@Composable
private fun FrequentRow(host: String, title: String, onClick: () -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = Color.White.copy(alpha = 0.10f),
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    host,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.7f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.7f),
            )
        }
    }
}
