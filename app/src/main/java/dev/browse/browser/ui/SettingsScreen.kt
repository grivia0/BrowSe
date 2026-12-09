package dev.browse.browser.ui

import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.browse.browser.BuildConfig
import dev.browse.browser.data.AppSettings
import dev.browse.browser.data.FingerprintMode
import dev.browse.browser.data.SearchEngines
import dev.browse.browser.data.SettingsRepository
import dev.browse.browser.data.Shortcut
import dev.browse.browser.data.ThemeMode
import dev.browse.browser.data.vault.VaultLock
import dev.browse.browser.filter.FilterRefresh
import dev.browse.browser.filter.FilterRefreshSchedule
import dev.browse.browser.filter.FilterSources
import dev.browse.browser.filter.FilterStatus
import dev.browse.browser.ui.theme.Emphasized
import dev.browse.browser.web.BrowserLocale
import dev.browse.browser.web.FingerprintProfiles

private enum class SettingsDialog {
    SEARCH,
    LANGUAGE,
    THEME,
    START_PAGE,
    GREETING,
    DEVICE,
    SHORTCUT,
    FILTERS,
    RESET,
}

@Composable
private fun ChoiceDialog(
    title: String,
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = Emphasized.headlineSmall) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                options.forEachIndexed { index, label ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clickable { onSelect(index) }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = index == selectedIndex, onClick = null)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            label,
                            style = if (index == selectedIndex) {
                                Emphasized.bodyLarge
                            } else {
                                MaterialTheme.typography.bodyLarge
                            },
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

/** Everything in [AppSettings], grouped into General / Appearance / Privacy / Fingerprint / Data. */
@Composable
fun SettingsScreen(
    settings: AppSettings,
    repo: SettingsRepository,
    filterStatus: FilterStatus,
    blockedCount: Int,
    onBack: () -> Unit,
    onClearHistory: () -> Unit,
    onClearBookmarks: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenBookmarks: () -> Unit,
    /** Progress and outcome of the last filter-list refresh. */
    filterRefresh: FilterRefresh = FilterRefresh(),
    onRefreshFilters: () -> Unit = {},
    onRestoreFilters: () -> Unit = {},
    /** Null in incognito, which has no vault. */
    onOpenPasswords: (() -> Unit)? = null,
) {
    var dialog by remember { mutableStateOf<SettingsDialog?>(null) }
    var shortcutDraft by remember { mutableStateOf(Shortcut("", "")) }
    val context = LocalContext.current
    // What the vault gate can actually ask for on this device; the switch is meaningless when
    // there is no screen lock to confirm.
    val vaultGate = remember(context) {
        VaultLock.method(true, hasBiometricReader(context), deviceIsSecure(context))
    }

    PanelScaffold(title = "Settings", onBack = onBack) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp),
        ) {
            SectionCard("General") {
                SettingRow(
                    title = "Search engine",
                    value = SearchEngines.byId(settings.searchEngineId).name,
                    onClick = { dialog = SettingsDialog.SEARCH },
                )
                SettingSwitch(
                    title = "Restore tabs on launch",
                    checked = settings.restoreTabs,
                    onCheckedChange = { repo.update { s -> s.copy(restoreTabs = it) } },
                )
                SettingSwitch(
                    title = "Show full URL",
                    description = "Show the whole address instead of just the site name",
                    checked = settings.showFullUrl,
                    onCheckedChange = { repo.update { s -> s.copy(showFullUrl = it) } },
                )
                SettingRow(
                    title = "Language",
                    description = "Language requested from websites. Only the system " +
                        "language is used, never the region.",
                    value = BrowserLocale.describe(settings.webLanguage),
                    onClick = { dialog = SettingsDialog.LANGUAGE },
                )
            }

            SectionCard("Appearance") {
                SettingRow(
                    title = "Theme",
                    value = when (settings.themeMode) {
                        ThemeMode.SYSTEM -> "System"
                        ThemeMode.LIGHT -> "Light"
                        ThemeMode.DARK -> "Dark"
                    },
                    onClick = { dialog = SettingsDialog.THEME },
                )
                SettingSwitch(
                    title = "Dynamic colour",
                    description = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        "Use the wallpaper palette"
                    } else {
                        "Requires Android 12 or newer"
                    },
                    checked = settings.dynamicColor,
                    enabled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
                    onCheckedChange = { repo.update { s -> s.copy(dynamicColor = it) } },
                )
                SettingRow(
                    title = "Start page style",
                    value = when (settings.newTabStyleId) {
                        "mesh" -> "Midnight"
                        "plain" -> "Plain"
                        else -> "Aurora"
                    },
                    onClick = { dialog = SettingsDialog.START_PAGE },
                )
                SettingRow(
                    title = "Greeting name",
                    value = settings.greetingName.ifBlank { "Not set" },
                    onClick = { dialog = SettingsDialog.GREETING },
                )
                SettingSwitch(
                    title = "Show shortcuts",
                    checked = settings.showShortcuts,
                    onCheckedChange = { repo.update { s -> s.copy(showShortcuts = it) } },
                )
                SettingSwitch(
                    title = "Show frequently visited",
                    checked = settings.showFrequentSites,
                    onCheckedChange = { repo.update { s -> s.copy(showFrequentSites = it) } },
                )
            }

            SectionCard("Shortcuts") {
                settings.customShortcuts.forEach { shortcut ->
                    ListItem(
                        headlineContent = {
                            Text(shortcut.label, style = Emphasized.bodyLarge)
                        },
                        supportingContent = {
                            Text(
                                shortcut.url,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        trailingContent = {
                            IconButton(
                                onClick = {
                                    repo.update { s ->
                                        s.copy(customShortcuts = s.customShortcuts - shortcut)
                                    }
                                },
                            ) {
                                Icon(Icons.Filled.Delete, contentDescription = "Remove shortcut")
                            }
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                ListItem(
                    headlineContent = { Text("Add shortcut", style = Emphasized.bodyLarge) },
                    leadingContent = {
                        Icon(Icons.Filled.Add, contentDescription = null)
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            shortcutDraft = Shortcut("", "")
                            dialog = SettingsDialog.SHORTCUT
                        },
                )
                if (settings.customShortcuts.isEmpty()) {
                    Text(
                        "The default shortcuts are shown until you add your own.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                    )
                }
            }

            SectionCard("Privacy & security") {
                SettingSwitch(
                    title = "Block ads",
                    description = "EasyList and uBlock filter rules",
                    checked = settings.blockAds,
                    onCheckedChange = { repo.update { s -> s.copy(blockAds = it) } },
                )
                SettingSwitch(
                    title = "Block trackers",
                    description = "EasyPrivacy and malware hosts",
                    checked = settings.blockTrackers,
                    onCheckedChange = { repo.update { s -> s.copy(blockTrackers = it) } },
                )
                SettingSwitch(
                    title = "Hide ad elements",
                    description = "Inject the lists' cosmetic CSS",
                    checked = settings.cosmeticFiltering,
                    onCheckedChange = { repo.update { s -> s.copy(cosmeticFiltering = it) } },
                )
                SettingSwitch(
                    title = "Block third-party cookies",
                    checked = settings.blockThirdPartyCookies,
                    onCheckedChange = { repo.update { s -> s.copy(blockThirdPartyCookies = it) } },
                )
                SettingSwitch(
                    title = "HTTPS only",
                    description = "Upgrade insecure navigations",
                    checked = settings.httpsOnly,
                    onCheckedChange = { repo.update { s -> s.copy(httpsOnly = it) } },
                )
                SettingSwitch(
                    title = "Do Not Track",
                    description = "Advertise the preference to sites",
                    checked = settings.doNotTrack,
                    onCheckedChange = { repo.update { s -> s.copy(doNotTrack = it) } },
                )
                SettingSwitch(
                    title = "Safe Browsing",
                    description = "Send URLs to Google for reputation checks",
                    checked = settings.safeBrowsing,
                    onCheckedChange = { repo.update { s -> s.copy(safeBrowsing = it) } },
                )
                if (onOpenPasswords != null) {
                    SettingRow(
                        title = "Passwords",
                        description = "Encrypted vault with import and export",
                        icon = Icons.Filled.Lock,
                        onClick = onOpenPasswords,
                    )
                    SettingSwitch(
                        title = "Fill saved passwords",
                        description = "Offer a saved login when a site asks for one. " +
                            "Matching is done on this device and only the site the login " +
                            "was saved for is ever offered.",
                        checked = settings.autofillPasswords,
                        onCheckedChange = { repo.update { s -> s.copy(autofillPasswords = it) } },
                    )
                    SettingSwitch(
                        title = "Sign in after filling",
                        description = "Press the site's own login button once the form is " +
                            "filled. Off by default: filling leaves that press to you.",
                        checked = settings.autofillSubmit,
                        enabled = settings.autofillPasswords,
                        onCheckedChange = { repo.update { s -> s.copy(autofillSubmit = it) } },
                    )
                    SettingSwitch(
                        title = "Offer to save passwords",
                        description = "Ask before keeping the login a page just submitted. " +
                            "Only on https, and never again for a site you answered Never for.",
                        checked = settings.savePasswordPrompts,
                        onCheckedChange = { repo.update { s -> s.copy(savePasswordPrompts = it) } },
                    )
                    SettingSwitch(
                        title = "Unlock with your screen lock",
                        description = when (vaultGate) {
                            VaultLock.Method.BIOMETRIC ->
                                "Fingerprint or face before your saved logins open"
                            VaultLock.Method.DEVICE_CREDENTIAL ->
                                "Confirm your PIN or pattern before your saved logins open"
                            VaultLock.Method.NONE ->
                                "Set a screen lock on this device first"
                        },
                        checked = settings.biometricVault,
                        enabled = vaultGate != VaultLock.Method.NONE,
                        onCheckedChange = { repo.update { s -> s.copy(biometricVault = it) } },
                    )
                }
                SettingSwitch(
                    title = "Enable JavaScript",
                    checked = settings.javaScriptEnabled,
                    onCheckedChange = { repo.update { s -> s.copy(javaScriptEnabled = it) } },
                )
                SettingRow(
                    title = "Filter lists",
                    description = when {
                        filterStatus.failed -> "Could not load; requests are allowed"
                        filterStatus.ready ->
                            "${formatCount(filterStatus.networkRules)} network rules and " +
                                "${formatCount(filterStatus.cosmeticSelectors)} selectors " +
                                "in ${filterStatus.elapsedMs} ms"
                        else -> "Loading…"
                    },
                    value = when {
                        blockedCount > 0 -> "$blockedCount blocked"
                        filterStatus.downloadedLists > 0 -> "Downloaded"
                        else -> null
                    },
                    icon = Icons.Filled.Shield,
                    onClick = { dialog = SettingsDialog.FILTERS },
                )
            }

            SectionCard("Fingerprint spoofing") {
                Text(
                    "Presents a consistent phone identity. The user agent, client hints and " +
                        "JS values all come from one profile, so they never contradict each " +
                        "other. Requests are still made from this device.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                )
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FingerprintMode.values().forEach { mode ->
                        FilterChip(
                            selected = settings.fingerprintMode == mode,
                            onClick = { repo.setFingerprintMode(mode) },
                            label = {
                                Text(
                                    when (mode) {
                                        FingerprintMode.OFF -> "Off"
                                        FingerprintMode.RANDOM -> "Random"
                                        FingerprintMode.CUSTOM -> "Custom"
                                    },
                                    style = Emphasized.labelLarge,
                                )
                            },
                        )
                    }
                }
                SettingRow(
                    title = "Device",
                    value = FingerprintProfiles.deviceName(
                        FingerprintProfiles.currentDeviceIndex(settings)
                    ),
                    onClick = { dialog = SettingsDialog.DEVICE },
                )
                SettingRow(
                    title = "Shuffle identity",
                    description = "New seed and a different device",
                    icon = Icons.Filled.RestartAlt,
                    onClick = { repo.shuffleFingerprintIdentity() },
                )
                SettingSwitch(
                    title = "Canvas noise",
                    checked = settings.spoofCanvas,
                    onCheckedChange = { repo.update { s -> s.copy(spoofCanvas = it) } },
                )
                SettingSwitch(
                    title = "Audio noise",
                    checked = settings.spoofAudio,
                    onCheckedChange = { repo.update { s -> s.copy(spoofAudio = it) } },
                )
                SettingSwitch(
                    title = "WebGL strings",
                    checked = settings.spoofWebgl,
                    onCheckedChange = { repo.update { s -> s.copy(spoofWebgl = it) } },
                )
                SettingSwitch(
                    title = "Screen size",
                    checked = settings.spoofScreen,
                    onCheckedChange = { repo.update { s -> s.copy(spoofScreen = it) } },
                )
            }

            SectionCard("Data") {
                SettingSwitch(
                    title = "Save browsing data",
                    description = "Keep history, tabs and bookmarks",
                    checked = settings.saveBrowsingData,
                    onCheckedChange = { repo.update { s -> s.copy(saveBrowsingData = it) } },
                )
                SettingSwitch(
                    title = "Clear on exit",
                    description = "Drop history and cookies when BrowSe closes",
                    checked = settings.clearOnExit,
                    onCheckedChange = { repo.update { s -> s.copy(clearOnExit = it) } },
                )
                SettingRow(title = "History", onClick = onOpenHistory)
                SettingRow(title = "Bookmarks", onClick = onOpenBookmarks)
                SettingRow(
                    title = "Clear history",
                    icon = Icons.Filled.Delete,
                    onClick = onClearHistory,
                )
                SettingRow(
                    title = "Clear bookmarks",
                    icon = Icons.Filled.Delete,
                    onClick = onClearBookmarks,
                )
                SettingRow(
                    title = "Reset all settings",
                    icon = Icons.Filled.RestartAlt,
                    onClick = { dialog = SettingsDialog.RESET },
                )
            }

            SectionCard("About") {
                SettingRow(title = "BrowSe", value = "v${BuildConfig.VERSION_NAME}")
                SettingRow(title = "Engine", value = "Android WebView")
                SettingRow(
                    title = "Ads and trackers",
                    description = "Filtering runs on this device. No URL, history or page " +
                        "content is sent anywhere.",
                    icon = Icons.Filled.Info,
                )
            }
        }
    }

    when (dialog) {
        SettingsDialog.SEARCH -> ChoiceDialog(
            title = "Search engine",
            options = SearchEngines.all.map { it.name },
            selectedIndex = SearchEngines.all.indexOfFirst { it.id == settings.searchEngineId }
                .coerceAtLeast(0),
            onSelect = { index ->
                repo.setSearchEngine(SearchEngines.all[index].id)
                dialog = null
            },
            onDismiss = { dialog = null },
        )

        SettingsDialog.LANGUAGE -> ChoiceDialog(
            title = "Language",
            options = BrowserLocale.choices.map { choice -> BrowserLocale.describe(choice.tag) },
            selectedIndex = BrowserLocale.choices.indexOfFirst { it.tag == settings.webLanguage }
                .coerceAtLeast(0),
            onSelect = { index ->
                repo.setWebLanguage(BrowserLocale.choices[index].tag)
                dialog = null
            },
            onDismiss = { dialog = null },
        )

        SettingsDialog.THEME -> ChoiceDialog(
            title = "Theme",
            options = listOf("System", "Light", "Dark"),
            selectedIndex = when (settings.themeMode) {
                ThemeMode.SYSTEM -> 0
                ThemeMode.LIGHT -> 1
                ThemeMode.DARK -> 2
            },
            onSelect = { index ->
                repo.setThemeMode(
                    when (index) {
                        0 -> ThemeMode.SYSTEM
                        1 -> ThemeMode.LIGHT
                        else -> ThemeMode.DARK
                    }
                )
                dialog = null
            },
            onDismiss = { dialog = null },
        )

        SettingsDialog.START_PAGE -> ChoiceDialog(
            title = "Start page style",
            options = listOf("Aurora", "Midnight", "Plain"),
            selectedIndex = when (settings.newTabStyleId) {
                "mesh" -> 1
                "plain" -> 2
                else -> 0
            },
            onSelect = { index ->
                val id = when (index) {
                    1 -> "mesh"
                    2 -> "plain"
                    else -> "aurora"
                }
                repo.update { s -> s.copy(newTabStyleId = id) }
                dialog = null
            },
            onDismiss = { dialog = null },
        )

        SettingsDialog.GREETING -> GreetingDialog(
            initial = settings.greetingName,
            onDismiss = { dialog = null },
            onSave = { name ->
                repo.update { s -> s.copy(greetingName = name) }
                dialog = null
            },
        )

        SettingsDialog.DEVICE -> ChoiceDialog(
            title = "Device",
            options = FingerprintProfiles.devices.map { it.name },
            selectedIndex = FingerprintProfiles.currentDeviceIndex(settings),
            onSelect = { index ->
                repo.update {
                    it.copy(fingerprintMode = FingerprintMode.CUSTOM, fingerprintDeviceIndex = index)
                }
                dialog = null
            },
            onDismiss = { dialog = null },
        )

        SettingsDialog.SHORTCUT -> ShortcutDialog(
            initial = shortcutDraft,
            onDismiss = { dialog = null },
            onSave = { shortcut ->
                repo.update { s -> s.copy(customShortcuts = s.customShortcuts + shortcut) }
                dialog = null
            },
        )

        SettingsDialog.FILTERS -> FilterListsDialog(
            status = filterStatus,
            refresh = filterRefresh,
            scheduledRefresh = settings.scheduledFilterRefresh,
            onRefresh = onRefreshFilters,
            onRestore = onRestoreFilters,
            onScheduledRefreshChange = { enabled ->
                repo.update { s -> s.copy(scheduledFilterRefresh = enabled) }
                // The job follows the switch here, the same way it follows it at start-up.
                FilterRefreshSchedule.sync(context, enabled)
            },
            onDismiss = { dialog = null },
        )

        SettingsDialog.RESET -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text("Reset all settings?", style = Emphasized.headlineSmall) },
            text = { Text("Every preference returns to its default. History and bookmarks are kept.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        repo.resetAll()
                        dialog = null
                    }
                ) { Text("Reset") }
            },
            dismissButton = {
                TextButton(onClick = { dialog = null }) { Text("Cancel") }
            },
        )

        null -> Unit
    }
}

@Composable
private fun GreetingDialog(initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Greeting name", style = Emphasized.headlineSmall) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                label = { Text("Name shown on the start page") },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = { TextButton(onClick = { onSave(name.trim()) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun ShortcutDialog(initial: Shortcut, onDismiss: () -> Unit, onSave: (Shortcut) -> Unit) {
    var label by remember { mutableStateOf(initial.label) }
    var url by remember { mutableStateOf(initial.url) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add shortcut", style = Emphasized.headlineSmall) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    singleLine = true,
                    label = { Text("Name") },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    singleLine = true,
                    label = { Text("https://example.com") },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(Shortcut(label.trim().ifBlank { url.trim() }, url.trim())) },
                enabled = url.isNotBlank(),
            ) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/**
 * The filter-list dialog: what is loaded, where it came from, and the two refresh actions.
 *
 * Refreshing is the one place BrowSe makes an outbound request of its own, so the dialog says
 * what it fetches and from where. "Use bundled lists" is the way back: it deletes the downloads
 * and rebuilds from the copies in the APK, which is also the escape hatch if a refresh lands bad
 * rules.
 */
@Composable
private fun FilterListsDialog(
    status: FilterStatus,
    refresh: FilterRefresh,
    scheduledRefresh: Boolean,
    onRefresh: () -> Unit,
    onRestore: () -> Unit,
    onScheduledRefreshChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Filter lists", style = Emphasized.headlineSmall) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(filterSummary(status), style = MaterialTheme.typography.bodyMedium)
                Text(
                    filterSourceLabel(status),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (refresh.running) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Text("Downloading and rebuilding…", style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (!refresh.running && refresh.finishedAt > 0L) {
                    val message = refresh.error ?: "Updated ${refresh.updated} of " +
                        "${FilterSources.all.size} lists."
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (refresh.error != null) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                Text(
                    "Refresh fetches the lists' current text from easylist.to and the uBlock " +
                        "Origin project. Nothing about your browsing is sent, and blocked " +
                        "requests are still decided on this device.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SettingSwitch(
                    title = "Update automatically",
                    description = "Pull the lists every " +
                        "${FilterRefreshSchedule.INTERVAL_DAYS} days, when a network is " +
                        "available. This is the only request BrowSe makes on its own.",
                    checked = scheduledRefresh,
                    onCheckedChange = onScheduledRefreshChange,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onRefresh, enabled = !refresh.running) { Text("Refresh now") }
        },
        dismissButton = {
            Row {
                TextButton(
                    onClick = onRestore,
                    enabled = !refresh.running && status.downloadedLists > 0,
                ) { Text("Use bundled") }
                TextButton(onClick = onDismiss) { Text("Close") }
            }
        },
    )
}

@Composable
private fun filterSummary(status: FilterStatus): String = when {
    status.failed -> "Could not load. Requests are allowed."
    status.ready -> "${formatCount(status.networkRules)} network rules and " +
        "${formatCount(status.cosmeticSelectors)} element selectors, compiled in " +
        "${status.elapsedMs} ms."
    else -> "Loading…"
}

@Composable
private fun filterSourceLabel(status: FilterStatus): String {
    val updated = status.lastUpdated
        ?: return "Using the lists that shipped with this version."
    return "Updated ${dayLabel(updated)} at ${timeLabel(updated)} · " +
        "${status.downloadedLists} of ${FilterSources.all.size} lists downloaded"
}

private fun formatCount(value: Int): String = "%,d".format(value)
