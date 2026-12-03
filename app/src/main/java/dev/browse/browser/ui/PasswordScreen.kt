package dev.browse.browser.ui

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.PersistableBundle
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.browse.browser.data.vault.Credential
import dev.browse.browser.data.vault.PasswordVault
import dev.browse.browser.data.vault.VaultCrypto
import dev.browse.browser.ui.theme.Emphasized
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * The password vault: a searchable list, an editor, and encrypted import/export.
 *
 * The screen is explicit about what is protected and how, because the two halves differ: what
 * sits on the device is sealed with a key the user never sees, while an export is only as strong
 * as the passphrase typed into the export dialog. Pretending otherwise would be a false promise
 * in a privacy browser.
 */
@Composable
fun PasswordScreen(vault: PasswordVault, onBack: () -> Unit) {
    val entries by vault.entries.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var query by remember { mutableStateOf("") }
    var editorTarget by remember { mutableStateOf<Credential?>(null) }
    var editorOpen by remember { mutableStateOf(false) }
    var revealed by remember { mutableStateOf<Set<String>>(emptySet()) }
    var pendingImport by remember { mutableStateOf<String?>(null) }
    var importNeedsPassphrase by remember { mutableStateOf(false) }
    var importError by remember { mutableStateOf<String?>(null) }
    var exportPassphrase by remember { mutableStateOf<String?>(null) }
    var askExportPassphrase by remember { mutableStateOf(false) }

    fun report(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    /** Shared by both import paths: decrypt when needed, merge, then report what happened. */
    fun finishImport(contents: String, passphrase: CharArray?) {
        scope.launch {
            val outcome = withContext(Dispatchers.IO) {
                runCatching { vault.importFrom(contents, passphrase) }
            }
            passphrase?.fill('\u0000')
            outcome.fold(
                onSuccess = { count ->
                    pendingImport = null
                    importNeedsPassphrase = false
                    importError = null
                    report(
                        if (count == 0) {
                            "No logins found in that file"
                        } else {
                            "Imported $count ${if (count == 1) "login" else "logins"}"
                        }
                    )
                },
                onFailure = { error ->
                    // Keep the dialog open: a mistyped passphrase should not cost the user the
                    // file-selection step as well.
                    importError = error.message ?: "That file could not be imported"
                },
            )
        }
    }

    fun reportImport(count: Int) {
        report(
            if (count == 0) {
                "No logins found in that file"
            } else {
                "Imported $count ${if (count == 1) "login" else "logins"}"
            }
        )
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val contents = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()
            when {
                contents.isNullOrBlank() -> report("That file could not be read")
                VaultCrypto.isEnvelope(contents) -> {
                    // A BrowSe export: ask for the passphrase before touching the vault.
                    pendingImport = contents
                    importError = null
                    importNeedsPassphrase = true
                }
                else -> scope.launch {
                    val outcome = withContext(Dispatchers.IO) {
                        runCatching { vault.importFrom(contents, null) }
                    }
                    outcome.fold(
                        onSuccess = { count -> reportImport(count) },
                        onFailure = { report(it.message ?: "That file could not be imported") },
                    )
                }
            }
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val passphrase = exportPassphrase
        exportPassphrase = null
        if (uri != null && passphrase != null) {
            scope.launch {
                val outcome = withContext(Dispatchers.IO) {
                    runCatching {
                        val envelope = vault.export(passphrase.toCharArray())
                        val stream = context.contentResolver.openOutputStream(uri)
                            ?: error("That file could not be written")
                        stream.use { it.write(envelope.toByteArray(Charsets.UTF_8)) }
                    }
                }
                outcome.fold(
                    onSuccess = { report("Encrypted export saved") },
                    onFailure = { report(it.message ?: "The export failed") },
                )
            }
        }
    }

    val visible = entries.filter { entry ->
        query.isBlank() ||
            entry.displayTitle.contains(query, ignoreCase = true) ||
            entry.username.contains(query, ignoreCase = true)
    }

    PanelScaffold(
        title = "Passwords",
        onBack = onBack,
        actions = {
            IconButton(
                onClick = { importLauncher.launch(arrayOf("*/*")) }
            ) {
                Icon(Icons.Filled.FileDownload, contentDescription = "Import passwords")
            }
            IconButton(
                onClick = { askExportPassphrase = true },
                enabled = entries.isNotEmpty(),
            ) {
                Icon(Icons.Filled.FileUpload, contentDescription = "Export passwords")
            }
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    editorTarget = null
                    editorOpen = true
                }
            ) {
                Icon(Icons.Filled.Add, contentDescription = "Add password")
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                placeholder = { Text("Search passwords") },
                shape = MaterialTheme.shapes.extraLarge,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )
            Text(
                "Encrypted on this device with AES-256-GCM and a key held by the Android " +
                    "Keystore. An export is a file encrypted with the passphrase you choose.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp),
            )
            when {
                entries.isEmpty() -> EmptyState(
                    "No saved passwords",
                    "Add a login, or import a CSV or JSON export from another password manager.",
                    Icons.Filled.Lock,
                )
                visible.isEmpty() -> EmptyState(
                    "No matches",
                    "Nothing saved matches \"$query\".",
                    Icons.Filled.Search,
                )
                else -> LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
                    items(visible, key = { it.id }) { entry ->
                        CredentialRow(
                            credential = entry,
                            revealed = entry.id in revealed,
                            onOpen = {
                                editorTarget = entry
                                editorOpen = true
                            },
                            onToggleReveal = {
                                revealed = if (entry.id in revealed) {
                                    revealed - entry.id
                                } else {
                                    revealed + entry.id
                                }
                            },
                            onCopy = { copySecret(context, entry.password) },
                        )
                    }
                }
            }
        }
    }

    if (editorOpen) {
        PasswordEditorDialog(
            initial = editorTarget,
            onDismiss = { editorOpen = false },
            onSave = { credential ->
                vault.upsert(credential)
                editorOpen = false
            },
            onDelete = editorTarget?.let { entry ->
                {
                    vault.delete(entry.id)
                    editorOpen = false
                }
            },
        )
    }

    if (importNeedsPassphrase) {
        val contents = pendingImport
        PassphraseDialog(
            title = "Import passwords",
            description = "This is an encrypted BrowSe export. Enter the passphrase it was " +
                "created with.",
            confirmLabel = "Import",
            requireConfirmation = false,
            error = importError,
            onDismiss = {
                importNeedsPassphrase = false
                pendingImport = null
                importError = null
            },
            onConfirm = { passphrase ->
                if (contents != null) finishImport(contents, passphrase.toCharArray())
            },
        )
    }

    if (askExportPassphrase) {
        PassphraseDialog(
            title = "Export passwords",
            description = "The file is encrypted with this passphrase, which BrowSe does not " +
                "store. Without it the export cannot be opened again.",
            confirmLabel = "Choose file",
            requireConfirmation = true,
            minimumLength = MIN_EXPORT_PASSPHRASE,
            onDismiss = { askExportPassphrase = false },
            onConfirm = { passphrase ->
                exportPassphrase = passphrase
                askExportPassphrase = false
                exportLauncher.launch("browse-passwords.json")
            },
        )
    }
}

/** Exports shorter than this are rejected; the file is the only copy of the secret. */
private const val MIN_EXPORT_PASSPHRASE = 8

/** The list row: initial, title, username, and (when revealed) the password itself. */
@Composable
private fun CredentialRow(
    credential: Credential,
    revealed: Boolean,
    onOpen: () -> Unit,
    onToggleReveal: () -> Unit,
    onCopy: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(onClick = onOpen)
            .padding(start = 20.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.size(40.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(initialLetter(credential), style = Emphasized.titleMedium)
            }
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                credential.displayTitle,
                style = Emphasized.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                credential.username.ifBlank { "No username" },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (revealed && credential.password.isNotBlank()) {
                Text(
                    credential.password,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontFamily = FontFamily.Monospace,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (credential.password.isNotBlank()) {
            IconButton(onClick = onToggleReveal) {
                Icon(
                    if (revealed) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                    contentDescription = if (revealed) "Hide password" else "Show password",
                )
            }
            IconButton(onClick = onCopy) {
                Icon(Icons.Filled.ContentCopy, contentDescription = "Copy password")
            }
        }
    }
    HorizontalDivider(Modifier.padding(start = 76.dp))
}

/** Add/edit dialog for one login. Delete lives here so the list stays two buttons wide. */
@Composable
private fun PasswordEditorDialog(
    initial: Credential?,
    onDismiss: () -> Unit,
    onSave: (Credential) -> Unit,
    onDelete: (() -> Unit)?,
) {
    var title by remember { mutableStateOf(initial?.title.orEmpty()) }
    var username by remember { mutableStateOf(initial?.username.orEmpty()) }
    var password by remember { mutableStateOf(initial?.password.orEmpty()) }
    var visible by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (initial == null) "Add password" else "Edit password",
                style = Emphasized.headlineSmall,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    singleLine = true,
                    label = { Text("Site or app") },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    singleLine = true,
                    label = { Text("Username") },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    singleLine = true,
                    label = { Text("Password") },
                    visualTransformation = if (visible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        IconButton(onClick = { visible = !visible }) {
                            Icon(
                                if (visible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = if (visible) {
                                    "Hide password"
                                } else {
                                    "Show password"
                                },
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = username.isNotBlank() || password.isNotBlank(),
                onClick = {
                    val base = initial ?: Credential(
                        id = UUID.randomUUID().toString(),
                        title = "",
                        username = "",
                        password = "",
                    )
                    onSave(base.withEditedFields(title, username, password))
                },
            ) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (onDelete != null) {
                    TextButton(onClick = onDelete) {
                        Text("Delete", color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

/**
 * Applies the editor's three fields.
 *
 * Typing a URL into "Site or app" is the fast path, so it is understood: the full URL is kept
 * for matching and the title becomes the host, which is what the list should read.
 */
private fun Credential.withEditedFields(
    title: String,
    username: String,
    password: String,
): Credential {
    val trimmed = title.trim()
    val looksLikeUrl = trimmed.startsWith("http://") || trimmed.startsWith("https://")
    val host = if (looksLikeUrl) {
        runCatching { Uri.parse(trimmed).host }.getOrNull().orEmpty().removePrefix("www.")
    } else {
        ""
    }
    return copy(
        title = if (looksLikeUrl) host.ifBlank { trimmed } else trimmed,
        url = if (looksLikeUrl) trimmed else url,
        username = username.trim(),
        password = password,
    )
}

/**
 * Passphrase prompt shared by import and export.
 *
 * Export asks twice — a typo here means a file nobody can open — while import asks once, since
 * the file itself proves whether the passphrase was right. The eye button is the one affordance
 * a hidden field needs: passphrases are long, and typing blind on a phone is how typos happen.
 */
@Composable
private fun PassphraseDialog(
    title: String,
    description: String,
    confirmLabel: String,
    requireConfirmation: Boolean,
    minimumLength: Int = 0,
    error: String? = null,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var passphrase by remember { mutableStateOf("") }
    var repeated by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }

    val longEnough = minimumLength == 0 || passphrase.length >= minimumLength
    val matches = !requireConfirmation || passphrase == repeated

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = Emphasized.headlineSmall) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = passphrase,
                    onValueChange = { passphrase = it },
                    singleLine = true,
                    label = { Text("Passphrase") },
                    visualTransformation = if (visible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        IconButton(onClick = { visible = !visible }) {
                            Icon(
                                if (visible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = if (visible) {
                                    "Hide passphrase"
                                } else {
                                    "Show passphrase"
                                },
                            )
                        }
                    },
                    isError = error != null || (passphrase.isNotEmpty() && !longEnough),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (requireConfirmation) {
                    OutlinedTextField(
                        value = repeated,
                        onValueChange = { repeated = it },
                        singleLine = true,
                        label = { Text("Repeat passphrase") },
                        visualTransformation = if (visible) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        isError = repeated.isNotEmpty() && repeated != passphrase,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (minimumLength > 0) {
                    Text(
                        "At least $minimumLength characters.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (error != null) {
                    Text(
                        error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(passphrase) },
                enabled = passphrase.isNotEmpty() && longEnough && matches,
            ) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/**
 * Copies a secret, marked sensitive where the platform supports it.
 *
 * Android 13+ renders the clipboard preview in the system UI; flagging the clip as sensitive
 * keeps a copied password out of that preview, so it cannot be shoulder-surfed in the moment
 * after the copy.
 */
private fun copySecret(context: Context, secret: String) {
    if (secret.isBlank()) return
    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
    val clip = ClipData.newPlainText("Password", secret)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        clip.description.extras = PersistableBundle().apply {
            putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
        }
    }
    clipboard.setPrimaryClip(clip)
    Toast.makeText(context, "Password copied", Toast.LENGTH_SHORT).show()
}

private fun initialLetter(credential: Credential): String =
    credential.displayTitle.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"


