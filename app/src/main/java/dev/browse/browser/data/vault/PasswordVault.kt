package dev.browse.browser.data.vault

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * The encrypted password store.
 *
 * At rest the vault is a single file in `noBackupFilesDir`, encrypted with AES-256-GCM under a
 * key that lives in the AndroidKeyStore and never leaves it: pulling the file off the device
 * (adb backup, a stolen flash image, a backup service) yields ciphertext that cannot be opened
 * anywhere else. The key needs no user prompt, so the vault opens with the app — the threat
 * model is extraction, not someone holding the unlocked phone (see the README's limits).
 *
 * Writes go through a temporary file and `renameTo`, which is atomic on the same filesystem, so
 * a crash mid-save cannot leave a half-written vault behind.
 *
 * Exports are a different problem — they have to leave the device — and are handled by
 * [VaultCrypto]: a passphrase the user chooses, not this key.
 *
 * The vault is not available in the `:incognito` process; incognito reads and writes no stored
 * secrets of any kind.
 */
class PasswordVault(context: Context) {

    private val file = File(context.applicationContext.noBackupFilesDir, FILE_NAME)

    /**
     * Loaded on first use, not in the constructor: the vault is created with the application,
     * but the keystore round-trip should only cost something once a screen actually asks for
     * the entries.
     */
    private val _entries: MutableStateFlow<List<Credential>> by lazy { MutableStateFlow(load()) }
    val entries: StateFlow<List<Credential>> by lazy { _entries.asStateFlow() }

    private val count: Int get() = _entries.value.size

    /**
     * Adds [credential] or replaces the entry with the same id.
     *
     * Sorting by title here (rather than in the screen) keeps the list order identical after a
     * restart, an import and an edit.
     */
    @Synchronized
    fun upsert(credential: Credential) {
        val stamped = credential.copy(updatedAt = System.currentTimeMillis())
        val next = buildList {
            add(stamped)
            _entries.value.filterNot { it.id == credential.id }.forEach { add(it) }
        }.sortedBy { it.displayTitle.lowercase() }
        commit(next)
    }

    @Synchronized
    fun delete(id: String) {
        val next = _entries.value.filterNot { it.id == id }
        if (next.size == count) return
        commit(next)
    }

    @Synchronized
    fun clear() {
        if (_entries.value.isEmpty()) return
        commit(emptyList())
    }

    /** Encrypts the whole vault into a portable envelope; the caller writes it out. */
    fun export(passphrase: CharArray): String =
        VaultCrypto.encrypt(passphrase, VaultCodec.encodeEntries(_entries.value))

    /**
     * Imports [contents], which may be a BrowSe export (needs [passphrase]) or a plaintext
     * export from another manager.
     *
     * Returns the number of logins read. Entries merge by site+username, so importing the same
     * file twice updates in place instead of duplicating.
     *
     * @throws VaultCrypto.VaultException when an export cannot be decrypted.
     */
    @Synchronized
    fun importFrom(contents: String, passphrase: CharArray?): Int {
        val incoming = if (VaultCrypto.isEnvelope(contents)) {
            val secret = passphrase?.takeIf { it.isNotEmpty() }
                ?: throw VaultCrypto.VaultException("This export needs its passphrase")
            VaultCodec.decodeEntries(VaultCrypto.decrypt(secret, contents))
        } else {
            VaultCodec.parseImport(contents)
        }
        if (incoming.isEmpty()) return 0
        commit(VaultCodec.merge(_entries.value, incoming))
        return incoming.size
    }

    // ------------------------------------------------------------- storage

    private fun commit(entries: List<Credential>) {
        _entries.value = entries
        runCatching { writeFile(VaultCodec.encodeEntries(entries)) }.onFailure { error ->
            Log.e(TAG, "The vault could not be saved", error)
        }
    }

    private fun load(): List<Credential> {
        if (!file.isFile) return emptyList()
        val plaintext = runCatching { readFile(file.readText()) }.getOrElse { error ->
            // A key that has been invalidated (or a damaged file) must not take the app down:
            // the vault opens empty and the next save rewrites it.
            Log.w(TAG, "The vault could not be opened", error)
            return emptyList()
        }
        return VaultCodec.decodeEntries(plaintext)
    }

    private fun writeFile(plaintext: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val payload = JSONObject()
            .put("format", FILE_FORMAT)
            .put("version", FILE_VERSION)
            .put("iv", encode(cipher.iv))
            .put("ciphertext", encode(cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))))
            .toString()
        val directory = file.parentFile ?: error("No vault directory")
        directory.mkdirs()
        val temp = File(directory, "${file.name}.tmp")
        temp.writeText(payload)
        if (!temp.renameTo(file)) {
            file.writeText(payload)
            temp.delete()
        }
    }

    private fun readFile(payload: String): String {
        val json = JSONObject(payload)
        if (json.optInt("version", 0) > FILE_VERSION) {
            throw IllegalStateException("Vault written by a newer version")
        }
        val iv = Base64.getDecoder().decode(json.getString("iv"))
        val ciphertext = Base64.getDecoder().decode(json.getString("ciphertext"))
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, iv))
        return String(cipher.doFinal(ciphertext), Charsets.UTF_8)
    }

    /**
     * The vault key, created on first use and kept by the AndroidKeyStore.
     *
     * `getEntry` is tried before generating: the store survives app restarts but not an
     * uninstall, and generating a second key under the same alias would silently lock the
     * existing file.
     */
    private fun key(): SecretKey {
        val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (store.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { entry ->
            return entry.secretKey
        }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(KEY_BITS)
                .build()
        )
        return generator.generateKey()
    }

    private fun encode(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)

    private companion object {
        const val TAG = "PasswordVault"
        const val FILE_NAME = "passwords.vault"
        const val FILE_FORMAT = "browse-vault-file"
        const val FILE_VERSION = 1
        const val KEY_ALIAS = "browse.vault.v1"
        const val KEYSTORE = "AndroidKeyStore"
        const val TAG_BITS = 128
        const val KEY_BITS = 256
    }
}
