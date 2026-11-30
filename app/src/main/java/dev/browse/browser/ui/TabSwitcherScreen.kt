package dev.browse.browser.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.browse.browser.data.BrowserUi
import dev.browse.browser.data.TabGroup
import dev.browse.browser.data.TabGroupColors
import dev.browse.browser.data.TabUi
import dev.browse.browser.ui.theme.ElevationLevels
import dev.browse.browser.ui.theme.Emphasized
import dev.browse.browser.ui.theme.ExpressiveMotion
import java.net.URI

fun groupColor(group: TabGroup): Color {
    val palette = TabGroupColors.all
    val index = ((group.colorIndex % palette.size) + palette.size) % palette.size
    return Color(palette[index].toInt())
}

fun hostOf(url: String?): String {
    if (url.isNullOrBlank()) return ""
    return runCatching { URI(url).host?.removePrefix("www.") }
        .getOrNull()
        ?.takeIf { it.isNotBlank() }
        ?: url
}


/** Full-screen tab list, grouped the same way [BrowserUi.groups] is persisted. */
@Composable
fun TabSwitcherScreen(
    ui: BrowserUi,
    onBack: () -> Unit,
    onSelect: (String) -> Unit,
    onClose: (String) -> Unit,
    onNewTab: () -> Unit,
    onGroupTab: (String) -> Unit,
    onUngroupTab: (String) -> Unit,
) {
    var optionsFor by remember { mutableStateOf<String?>(null) }

    PanelScaffold(
        title = if (ui.tabs.size == 1) "1 tab" else "${ui.tabs.size} tabs",
        onBack = onBack,
        floatingActionButton = {
            FloatingActionButton(
                onClick = onNewTab,
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ) {
                Icon(Icons.Filled.Add, contentDescription = "New tab")
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            // The bottom inset clears the FAB, which floats over the last rows.
            contentPadding = PaddingValues(top = 8.dp, bottom = 88.dp),
        ) {
            val ungrouped = ui.tabs.filter { it.record.groupId == null }
            if (ungrouped.isNotEmpty()) {
                item(key = "header-ungrouped") {
                    GroupHeader("Ungrouped", null, ungrouped.size)
                }
                items(ungrouped, key = { it.record.id }) { tab ->
                    TabCard(
                        tab = tab,
                        active = tab.record.id == ui.activeTabId,
                        optionsOpen = optionsFor == tab.record.id,
                        onOpenOptions = { optionsFor = tab.record.id },
                        onDismissOptions = { optionsFor = null },
                        onSelect = { onSelect(tab.record.id) },
                        onClose = { onClose(tab.record.id) },
                        onGroup = { optionsFor = null; onGroupTab(tab.record.id) },
                        onUngroup = { optionsFor = null; onUngroupTab(tab.record.id) },
                        modifier = animateTab(),
                    )
                }
            }

            ui.groups.forEach { group ->
                val members = ui.tabs.filter { it.record.groupId == group.id }
                if (members.isEmpty()) return@forEach
                item(key = "header-${group.id}") {
                    GroupHeader(group.name, groupColor(group), members.size)
                }
                items(members, key = { it.record.id }) { tab ->
                    TabCard(
                        tab = tab,
                        active = tab.record.id == ui.activeTabId,
                        optionsOpen = optionsFor == tab.record.id,
                        onOpenOptions = { optionsFor = tab.record.id },
                        onDismissOptions = { optionsFor = null },
                        onSelect = { onSelect(tab.record.id) },
                        onClose = { onClose(tab.record.id) },
                        onGroup = { optionsFor = null; onGroupTab(tab.record.id) },
                        onUngroup = { optionsFor = null; onUngroupTab(tab.record.id) },
                        modifier = animateTab(),
                    )
                }
            }

            val known = ui.groups.map { it.id }.toSet()
            val orphans = ui.tabs.filter { it.record.groupId != null && it.record.groupId !in known }
            if (orphans.isNotEmpty()) {
                item(key = "header-orphans") { GroupHeader("Other", null, orphans.size) }
                items(orphans, key = { it.record.id }) { tab ->
                    TabCard(
                        tab = tab,
                        active = tab.record.id == ui.activeTabId,
                        optionsOpen = optionsFor == tab.record.id,
                        onOpenOptions = { optionsFor = tab.record.id },
                        onDismissOptions = { optionsFor = null },
                        onSelect = { onSelect(tab.record.id) },
                        onClose = { onClose(tab.record.id) },
                        onGroup = { optionsFor = null; onGroupTab(tab.record.id) },
                        onUngroup = { optionsFor = null; onUngroupTab(tab.record.id) },
                        modifier = animateTab(),
                    )
                }
            }
        }
    }
}


/**
 * One tab row.
 *
 * The active tab is a `secondary container` card with a resting elevation; the rest are
 * `surface container low`. Using container roles instead of a translucent `surfaceVariant` keeps
 * the selected tab reading as "filled" in both themes — and because the fill is a container
 * role, the row's text uses the paired `on secondary container` colour instead of `on surface`.
 *
 * The row itself is a Material 3 [ListItem]: thumbnail in the leading slot, title and host in the
 * headline/supporting slots, and the two actions in the trailing slot. That keeps the 72dp
 * two-line geometry and inset alignment of every other list in the app. The title switches to the
 * emphasized style only when active, so the selection is carried by weight as well as by colour.
 */
@Composable
private fun TabCard(
    tab: TabUi,
    active: Boolean,
    optionsOpen: Boolean,
    onOpenOptions: () -> Unit,
    onDismissOptions: () -> Unit,
    onSelect: () -> Unit,
    onClose: () -> Unit,
    onGroup: () -> Unit,
    onUngroup: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val preview = rememberPreview(tab.record.previewPath)
    // Selected rows pair `secondary container` with `on secondary container`; unselected ones
    // use `on surface` for the headline and `on surface variant` for supporting text and icons.
    val headlineColor = if (active) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val supportingColor = if (active) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        shape = MaterialTheme.shapes.large,
        color = if (active) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        tonalElevation = if (active) ElevationLevels.level1 else 0.dp,
        onClick = onSelect,
    ) {
        ListItem(
            leadingContent = {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(MaterialTheme.shapes.small)
                        .background(MaterialTheme.colorScheme.surface),
                    contentAlignment = Alignment.Center,
                ) {
                    if (preview != null) {
                        Image(
                            bitmap = preview,
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop,
                        )
                    } else {
                        Text(
                            tab.record.title.ifBlank { "B" }.take(1).uppercase(),
                            style = Emphasized.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            },
            headlineContent = {
                Text(
                    text = tab.record.title.ifBlank { "New tab" },
                    style = if (active) Emphasized.titleMedium else MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            supportingContent = {
                Text(
                    text = tab.record.url?.let { hostOf(it) } ?: "Start page",
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            trailingContent = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box {
                        IconButton(onClick = onOpenOptions) {
                            Icon(
                                Icons.Filled.MoreVert,
                                contentDescription = "Tab options",
                                tint = supportingColor,
                            )
                        }
                        DropdownMenu(
                            expanded = optionsOpen,
                            onDismissRequest = onDismissOptions,
                            shape = MaterialTheme.shapes.extraSmall,
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            tonalElevation = ElevationLevels.level2,
                            shadowElevation = ElevationLevels.level3,
                        ) {
                            DropdownMenuItem(
                                text = { Text("Move to group") },
                                onClick = onGroup,
                            )
                            if (tab.record.groupId != null) {
                                DropdownMenuItem(
                                    text = { Text("Remove from group") },
                                    onClick = onUngroup,
                                )
                            }
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant,
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        "Close tab",
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                },
                                onClick = onClose,
                            )
                        }
                    }
                    IconButton(onClick = onClose) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = "Close tab",
                            tint = supportingColor,
                        )
                    }
                }
            },
            colors = ListItemDefaults.colors(
                containerColor = Color.Transparent,
                headlineColor = headlineColor,
                supportingColor = supportingColor,
            ),
        )
    }
}

/**
 * Tab rows animate with the theme's motion tokens: placement uses the default spatial spring
 * (closing a tab makes the rows below slide up with a little energy), fading uses the effects
 * springs, which are critically damped because an opacity overshoot reads as a flicker.
 *
 * Called with the item scope as the implicit receiver — `animateTab()`, not
 * `Modifier.animateTab()` — because `animateItem` is a member extension of [LazyItemScope].
 */
private fun LazyItemScope.animateTab(): Modifier = Modifier.animateItem(
    fadeInSpec = ExpressiveMotion.defaultEffectsSpec(),
    placementSpec = ExpressiveMotion.defaultSpatialSpec(),
    fadeOutSpec = ExpressiveMotion.fastEffectsSpec(),
)

@Composable
private fun GroupHeader(name: String, color: Color?, count: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(8.dp)
                .background(color ?: MaterialTheme.colorScheme.outline, CircleShape)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            name,
            style = Emphasized.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.weight(1f))
        // The count sits in a small tonal pill so it reads as metadata attached to the group
        // header instead of as a stray number at the end of the row.
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Text(
                count.toString(),
                style = Emphasized.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
    }
}

@Composable
private fun rememberPreview(path: String?): ImageBitmap? = remember(path) {
    path?.let { runCatching { BitmapFactory.decodeFile(it)?.asImageBitmap() }.getOrNull() }
}


/** Picks an existing group or creates one while assigning the tab. */
@Composable
fun GroupPickerDialog(
    groups: List<TabGroup>,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
    onCreate: (String, Int) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var colorIndex by remember { mutableStateOf(0) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Move to group") },
        text = {
            Column(
                Modifier
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                groups.forEach { group ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPick(group.id) }
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(10.dp).background(groupColor(group), CircleShape))
                        Spacer(Modifier.width(10.dp))
                        Text(group.name, style = MaterialTheme.typography.bodyLarge)
                    }
                }
                if (groups.isNotEmpty()) HorizontalDivider(Modifier.padding(vertical = 8.dp))
                Text("New group", style = MaterialTheme.typography.labelLarge)
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    TabGroupColors.all.forEachIndexed { index, value ->
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(Color(value.toInt()))
                                .then(
                                    if (index == colorIndex) {
                                        Modifier.border(3.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                    } else {
                                        Modifier
                                    }
                                )
                                .clickable { colorIndex = index },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onCreate(name, colorIndex) }, enabled = name.isNotBlank()) {
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
