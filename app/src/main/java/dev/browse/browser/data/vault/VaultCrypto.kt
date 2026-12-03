package dev.browse.browser.data.vault

import org.json.JSONObject
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Passphrase-based encryption for vault exports.
 *
 * An export has to leave the device, so it cannot rely on the AndroidKeyStore key that protects
 * the vault at rest: that key never leaves the TEE, which also means it can never travel with the
 * file. Instead the export is a self-describing envelope — salt, iteration count, IV and
 * ciphertext — encrypted with AES-256-GCM under a key stretched from the user's passphrase with
 * PBKDF2-HMAC-SHA256. The parameters travel with the file, so an export made on one device
 * opens on any other, and the iteration count can be raised later without breaking old files.
 *
 * GCM is authenticated, so a wrong passphrase and a tampered file are the same failure: the tag
 * does not verify and nothing is decrypted.
 *
 * Everything here is plain `javax.crypto`, which keeps the format testable on the JVM.
 */
object VaultCrypto {

    const val FORMAT = "browse-vault"
    const val VERSION = 1
    const val KDF = "PBKDF2-HMAC-SHA256"

    /** The same function under its JCA name; [KDF] is the label written into the envelope. */
    private const val KDF_ALGORITHM = "PBKDF2WithHmacSHA256"

    /** OWASP's 2023 floor for PBKDF2-HMAC-SHA256; stored in the envelope, not assumed. */
    const val DEFAULT_ITERATIONS = 310_000

    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    private const val KEY_BITS = 256

    /**
     * Bounds for the iteration count read back from a file. The lower bound rejects a downgrade
     * to a trivially cheap KDF; the upper bound stops a hostile file from freezing the device
     * for minutes inside `SecretKeyFactory`.
     */
    private const val MIN_ITERATIONS = 10_000
    private const val MAX_ITERATIONS = 2_000_000

    /** A user-facing failure: bad passphrase, foreign file or a corrupted envelope. */
    class VaultException(message: String, cause: Throwable? = null) : Exception(message, cause)

    /**
     * True when [text] looks like a BrowSe export rather than a plaintext import.
     *
     * Checked before prompting so the UI asks for a passphrase only when one is needed; the
     * parse is cheap relative to reading the file, and nothing is decrypted.
     */
    fun isEnvelope(text: String): Boolean = runCatching {
        JSONObject(text.trim()).optString("format") == FORMAT
    }.getOrDefault(false)

    fun encrypt(
        passphrase: CharArray,
        plaintext: String,
        iterations: Int = DEFAULT_ITERATIONS,
    ): String {
        if (passphrase.isEmpty()) throw VaultException("A passphrase is required")
        val salt = ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(passphrase, salt, iterations))
        val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        return JSONObject()
            .put("format", FORMAT)
            .put("version", VERSION)
            .put("kdf", KDF)
            .put("iterations", iterations)
            .put("salt", encode(salt))
            .put("iv", encode(cipher.iv))
            .put("ciphertext", encode(ciphertext))
            .toString(2)
    }

    fun decrypt(passphrase: CharArray, envelope: String): String {
        val json = runCatching { JSONObject(envelope.trim()) }.getOrElse {
            throw VaultException("This file is not a BrowSe export")
        }
        if (json.optString("format") != FORMAT) throw VaultException("This file is not a BrowSe export")
        if (json.optInt("version", 0) > VERSION) {
            throw VaultException("This export was written by a newer version of BrowSe")
        }
        if (json.optString("kdf") != KDF) {
            throw VaultException("Unsupported key derivation: ${json.optString("kdf")}")
        }
        val iterations = json.optInt("iterations", 0)
        if (iterations !in MIN_ITERATIONS..MAX_ITERATIONS) {
            throw VaultException("This export has an unsupported iteration count")
        }
        if (passphrase.isEmpty()) throw VaultException("A passphrase is required")

        val salt = decode(json, "salt")
        val iv = decode(json, "iv")
        if (iv.size != IV_BYTES) throw VaultException("This export is damaged")
        val ciphertext = decode(json, "ciphertext")

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            key(passphrase, salt, iterations),
            GCMParameterSpec(TAG_BITS, iv),
        )
        val plaintext = try {
            cipher.doFinal(ciphertext)
        } catch (error: AEADBadTagException) {
            throw VaultException("Wrong passphrase, or the file has been modified", error)
        } catch (error: GeneralSecurityException) {
            throw VaultException("This export could not be decrypted", error)
        }
        return String(plaintext, Charsets.UTF_8)
    }

    private fun key(passphrase: CharArray, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(passphrase, salt, iterations, KEY_BITS)
        return try {
            val factory = SecretKeyFactory.getInstance(KDF_ALGORITHM)
            SecretKeySpec(factory.generateSecret(spec).encoded, "AES")
        } finally {
            // The spec holds a copy of the passphrase; drop it as soon as the key exists.
            spec.clearPassword()
        }
    }

    private fun encode(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)

    private fun decode(json: JSONObject, name: String): ByteArray {
        val value = json.optString(name)
        if (value.isBlank()) throw VaultException("This export is damaged")
        return runCatching { Base64.getDecoder().decode(value) }.getOrElse {
            throw VaultException("This export is damaged")
        }
    }
}
