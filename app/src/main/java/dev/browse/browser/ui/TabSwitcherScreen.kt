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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
        actions = {
            IconButton(onClick = onNewTab) {
                Icon(Icons.Filled.Add, contentDescription = "New tab")
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(vertical = 8.dp),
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
                    )
                }
            }
        }
    }
}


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
) {
    val preview = rememberPreview(tab.record.previewPath)
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        shape = RoundedCornerShape(18.dp),
        color = if (active) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
        },
        onClick = onSelect,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(12.dp))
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
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = tab.record.title.ifBlank { "New tab" },
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = tab.record.url?.let { hostOf(it) } ?: "Start page",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box {
                IconButton(onClick = onOpenOptions) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "Tab options")
                }
                DropdownMenu(expanded = optionsOpen, onDismissRequest = onDismissOptions) {
                    DropdownMenuItem(text = { Text("Move to group") }, onClick = onGroup)
                    if (tab.record.groupId != null) {
                        DropdownMenuItem(text = { Text("Remove from group") }, onClick = onUngroup)
                    }
                }
            }
            IconButton(onClick = onClose) {
                Icon(Icons.Filled.Close, contentDescription = "Close tab")
            }
        }
    }
}

@Composable
private fun GroupHeader(name: String, color: Color?, count: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 4.dp),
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
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.weight(1f))
        Text(
            count.toString(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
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
