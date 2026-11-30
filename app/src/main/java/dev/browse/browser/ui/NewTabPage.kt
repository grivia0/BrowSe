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
import androidx.compose.ui.unit.dp
import dev.browse.browser.data.AppSettings
import dev.browse.browser.data.Shortcut
import dev.browse.browser.ui.theme.ElevationLevels
import dev.browse.browser.ui.theme.Emphasized
import java.util.Calendar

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

/**
 * The start page: greeting, search box, shortcuts and most-visited sites.
 *
 * It is drawn with its own gradient rather than Material surfaces because it stands in
 * for a web page, not for app chrome. The type still comes from the M3 scale — the greeting and
 * the section labels use the emphasized variants — and the tiles use the M3 shape scale, so the
 * page reads as part of the app even though its background is not a theme surface.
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
            greeting(),
            style = Emphasized.headlineMedium,
            color = Color.White,
            textAlign = TextAlign.Center,
        )
        if (settings.greetingName.isNotBlank()) {
            Text(
                "Welcome back, ${settings.greetingName}",
                style = MaterialTheme.typography.bodyLarge,
                color = Color.White.copy(alpha = 0.8f),
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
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
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                shortcut.label.take(1).uppercase(),
                style = Emphasized.titleMedium,
                color = Color.White,
            )
            Text(
                shortcut.label,
                style = Emphasized.labelMedium,
                color = Color.White.copy(alpha = 0.85f),
                maxLines = 1,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun FrequentRow(host: String, title: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .background(Color.White.copy(alpha = 0.10f), MaterialTheme.shapes.large)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White,
                maxLines = 1,
            )
            Text(
                host,
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.7f),
                maxLines = 1,
            )
        }
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = Color.White.copy(alpha = 0.16f),
            onClick = onClick,
        ) {
            Text(
                "Open",
                style = Emphasized.labelLarge,
                color = Color.White,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
            )
        }
    }
}
