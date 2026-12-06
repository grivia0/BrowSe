package dev.browse.browser.ui

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.browse.browser.data.vault.VaultLock
import dev.browse.browser.ui.theme.Emphasized

/** Feature strings; the constants for the first two arrive in API 29, the strings do not. */
private const val FEATURE_FACE = "android.hardware.biometrics.face"
private const val FEATURE_IRIS = "android.hardware.biometrics.iris"

/**
 * Puts the device's own unlock in front of the vault.
 *
 * The vault file is encrypted with a key the AndroidKeyStore holds, but nothing asked *who* is
 * opening it: anyone holding the unlocked phone could read every saved login. With this gate on,
 * the screen asks for the device unlock first — fingerprint or face, or the PIN/pattern behind
 * them — and the vault content is only composed once that succeeded. Leaving the panel forgets it,
 * so a second visit asks again.
 *
 * Which prompt is possible is [VaultLock.method]'s decision, and it is honest about a device with
 * no screen lock: there is nothing to ask for, so the gate does not pretend to be one.
 */
@Composable
fun VaultUnlockGate(
    enabled: Boolean,
    onCancel: () -> Unit,
    content: @Composable () -> Unit,
) {
    if (!enabled) {
        content()
        return
    }
    var unlocked by remember { mutableStateOf(false) }
    if (unlocked) {
        content()
        return
    }
    UnlockScreen(onUnlocked = { unlocked = true }, onCancel = onCancel)
}

@Composable
private fun UnlockScreen(onUnlocked: () -> Unit, onCancel: () -> Unit) {
    val context = LocalContext.current
    val method = remember(context) {
        VaultLock.method(true, hasBiometricReader(context), deviceIsSecure(context))
    }
    var message by remember { mutableStateOf<String?>(null) }
    var signal by remember { mutableStateOf<CancellationSignal?>(null) }

    val credentialPrompt = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            onUnlocked()
        } else {
            message = "The vault stays locked."
        }
    }

    /**
     * The system's own credential screen: PIN, pattern or password, biometric first on most phones.
     *
     * `createConfirmDeviceCredentialIntent` is deprecated in favour of `BiometricPrompt` with
     * `DEVICE_CREDENTIAL`, which would mean the biometric artifact, a `FragmentActivity` host and
     * a second prompt implementation — for a screen the platform already provides, on a device
     * class (API 28+) where the keyguard confirm flow is the one thing guaranteed to exist.
     */
    @Suppress("DEPRECATION")
    fun askForDeviceCredential() {
        val keyguard = context.getSystemService(KeyguardManager::class.java)
        val intent = runCatching {
            keyguard?.createConfirmDeviceCredentialIntent(
                "Unlock passwords",
                "Confirm it's you to open your saved logins",
            )
        }.getOrNull()
        if (intent == null) {
            message = "This device has no screen lock to confirm."
            return
        }
        // A phone that cannot start the prompt must not trap the user in the panel.
        runCatching { credentialPrompt.launch(intent) }.onFailure {
            message = "The unlock prompt could not be shown."
        }
    }

    fun askForBiometric() {
        val activity = context.findActivity() ?: context
        val executor = activity.mainExecutor
        val prompt = runCatching {
            BiometricPrompt.Builder(activity)
                .setTitle("Unlock passwords")
                .setSubtitle("Confirm it's you to open your saved logins")
                .setNegativeButton("Cancel", executor) { _, _ ->
                    message = "The vault stays locked."
                }
                .build()
        }.getOrNull()
        if (prompt == null) {
            askForDeviceCredential()
            return
        }
        val cancellation = CancellationSignal()
        signal = cancellation
        runCatching {
            prompt.authenticate(
                cancellation,
                executor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(
                        result: BiometricPrompt.AuthenticationResult?,
                    ) {
                        onUnlocked()
                    }
                    // A sensor that is present but has nothing enrolled — or is locked out for
                    // the moment — cannot answer, so the screen falls back to the credential
                    // prompt instead of leaving the user with a lock and no key.
                    override fun onAuthenticationError(code: Int, text: CharSequence?) {
                        when (code) {
                            // Same codes BiometricManager reports for "present but unusable".
                            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE,
                            BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE,
                            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED,
                            -> askForDeviceCredential()
                            else -> message = text?.toString()?.takeIf { it.isNotBlank() }
                                ?: "The vault stays locked."
                        }
                    }
                },
            )
        }.onFailure {
            askForDeviceCredential()
        }
    }

    fun ask() {
        message = null
        when (method) {
            VaultLock.Method.BIOMETRIC -> askForBiometric()
            VaultLock.Method.DEVICE_CREDENTIAL -> askForDeviceCredential()
            VaultLock.Method.NONE -> onUnlocked()
        }
    }

    // Ask as soon as the panel opens: the user already said which screen they wanted.
    LaunchedEffect(method) { ask() }
    // A prompt still running while the panel closes would outlive the screen that asked for it.
    DisposableEffect(Unit) { onDispose { signal?.cancel() } }

    PanelScaffold(title = "Passwords", onBack = onCancel) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
            Column(
                modifier = Modifier.padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(72.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Filled.Lock,
                            contentDescription = null,
                            modifier = Modifier.size(32.dp),
                        )
                    }
                }
                Text(
                    "Passwords are locked",
                    style = Emphasized.titleMedium,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = when (method) {
                        VaultLock.Method.BIOMETRIC ->
                            "Unlock with your fingerprint or face to see your saved logins."
                        VaultLock.Method.DEVICE_CREDENTIAL ->
                            "Confirm your screen lock to see your saved logins."
                        VaultLock.Method.NONE ->
                            "Set a screen lock on this device to protect the vault."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                message?.let { text ->
                    Text(
                        text,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center,
                    )
                }
                Button(onClick = { ask() }) { Text("Unlock") }
            }
        }
    }
}

internal fun deviceIsSecure(context: Context): Boolean =
    runCatching { context.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true }
        .getOrDefault(false)

/**
 * True when the device has a biometric reader at all.
 *
 * Deliberately a hardware check, not an enrollment check: asking the sensor is the only reliable
 * way to learn whether anything is enrolled, and a failed prompt already falls back to the
 * credential screen.
 */
internal fun hasBiometricReader(context: Context): Boolean = runCatching {
    val manager = context.packageManager
    manager.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT) ||
        manager.hasSystemFeature(FEATURE_FACE) ||
        manager.hasSystemFeature(FEATURE_IRIS)
}.getOrDefault(false)

/** The activity behind a (possibly wrapped) Compose context; the biometric prompt needs one. */
private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return current as? Activity
}
