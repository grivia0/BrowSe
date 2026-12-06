package dev.browse.browser.data.vault

/**
 * How the vault is allowed to open.
 *
 * The vault's key lives in the AndroidKeyStore and needs no prompt, so the app opens it whenever
 * a screen asks for the entries — at-rest encryption with no gate in front of it. [VaultLock]
 * answers the other question: when the user asked for a gate, which prompt can this device
 * actually show? The answer depends on the hardware (a biometric sensor), on the screen lock (a
 * biometric needs a fallback PIN/pattern to be set up), and on whether the user turned the
 * setting on at all.
 *
 * Kept free of Android types so the mapping can be unit-tested; `VaultUnlockGate` performs the
 * lookup and the prompt itself.
 */
object VaultLock {

    enum class Method {
        /** No gate: the setting is off, or the device cannot show a prompt at all. */
        NONE,

        /** `BiometricPrompt`: fingerprint or face, no fallback. */
        BIOMETRIC,

        /** The system's own device-credential prompt: PIN, pattern, password (or biometric). */
        DEVICE_CREDENTIAL,
    }

    /**
     * The gate to show for [enabled] on a device with [biometric] hardware and a [deviceSecure]
     * screen lock.
     *
     * A device with no screen lock cannot be gated: there is nothing to ask for, and pretending
     * otherwise would be a lock with the key in it. The settings screen says so instead.
     */
    fun method(enabled: Boolean, biometric: Boolean, deviceSecure: Boolean): Method = when {
        !enabled -> Method.NONE
        biometric && deviceSecure -> Method.BIOMETRIC
        deviceSecure -> Method.DEVICE_CREDENTIAL
        else -> Method.NONE
    }
}
