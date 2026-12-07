package dev.browse.browser.web

import java.io.ByteArrayOutputStream
import java.util.Base64

/**
 * The bytes carried inside a `data:` URL.
 *
 * `data:` images have no address a server could serve again — the picture *is* the URL — so the
 * only way to copy, share or save one is to decode it locally. This is the decoder, kept free of
 * Android types so it can be unit-tested on the JVM.
 *
 * Both payload forms the format allows are understood: base64 (the `;base64` parameter selects that
 * decoder, its case is not significant, and a parameter before it such as `;charset=utf-8` is
 * ignored) and the percent-encoded plain form.
 * The size ceiling matches [ImageTransfer]'s: a `data:` URL is a share-sheet attachment, not a
 * way to stage an arbitrarily large file in memory.
 */
object DataUrl {

    /** Longest decoded payload accepted, in bytes. */
    const val MAX_BYTES = 12 * 1024 * 1024

    private const val PREFIX = "data:"
    private const val DEFAULT_MIME = "application/octet-stream"

    /** Decoded contents of a `data:` URL. */
    class Parsed(val mimeType: String, val bytes: ByteArray)

    /** True when [value] is a `data:` URL with a payload (the comma is the dividing line). */
    fun isDataUrl(value: String): Boolean =
        value.length > PREFIX.length &&
            value.startsWith(PREFIX, ignoreCase = true) &&
            value.indexOf(',') > PREFIX.length

    /**
     * Decodes [value], or returns null when it is not a `data:` URL, is malformed, is empty, or
     * decodes to more than [maxBytes].
     */
    fun parse(value: String, maxBytes: Int = MAX_BYTES): Parsed? {
        if (!isDataUrl(value)) return null
        val comma = value.indexOf(',')
        val meta = value.substring(PREFIX.length, comma)
        val payload = value.substring(comma + 1)
        if (payload.isEmpty()) return null
        val mimeType = meta.substringBefore(';').trim().ifBlank { DEFAULT_MIME }
        val base64 = meta.split(';').drop(1).any { it.trim().equals("base64", ignoreCase = true) }
        val bytes = if (base64) {
            // A base64 payload is usually written verbatim, but the format allows percent
            // encoding; `%2B` has to become `+` before the alphabet is decoded or the
            // characters land in the wrong place.
            val text = if (payload.indexOf('%') >= 0) {
                String(percentDecode(payload) ?: return null, Charsets.US_ASCII)
            } else {
                payload
            }
            decodeBase64(text) ?: return null
        } else {
            percentDecode(payload) ?: return null
        }
        if (bytes.isEmpty() || bytes.size > maxBytes) return null
        return Parsed(mimeType, bytes)
    }

    /**
     * File extension for [mimeType], used when the decoded image is staged under a name. `img`
     * stands in for a type this list does not know, because the bytes still need *an* suffix.
     */
    fun extensionFor(mimeType: String): String = when (mimeType.substringBefore(';').trim().lowercase()) {
        "image/jpeg", "image/jpg" -> "jpg"
        "image/png" -> "png"
        "image/gif" -> "gif"
        "image/webp" -> "webp"
        "image/avif" -> "avif"
        "image/bmp" -> "bmp"
        "image/svg+xml" -> "svg"
        "image/x-icon", "image/vnd.microsoft.icon" -> "ico"
        "image/heic" -> "heic"
        "image/heif" -> "heif"
        else -> "img"
    }

    // `getMimeDecoder` ignores line breaks and any character outside the alphabet, which is how
    // wrapped base64 is described; the size check above is what bounds the result.
    private fun decodeBase64(payload: String): ByteArray? =
        runCatching { Base64.getMimeDecoder().decode(payload) }.getOrNull()

    /**
     * Percent-decodes the plain (non-base64) payload form. Characters that are not a `%XX` escape
     * are written as their UTF-8 bytes, so text survives unchanged; `+` is a literal plus here, as
     * it is in a URL, not the form-encoding space.
     */
    private fun percentDecode(text: String): ByteArray? {
        val out = ByteArrayOutputStream(text.length)
        var index = 0
        while (index < text.length) {
            val char = text[index]
            if (char == '%' && index + 2 < text.length) {
                val high = Character.digit(text[index + 1], 16)
                val low = Character.digit(text[index + 2], 16)
                if (high >= 0 && low >= 0) {
                    out.write((high shl 4) + low)
                    index += 3
                    continue
                }
            }
            out.write(char.toString().toByteArray(Charsets.UTF_8))
            index++
        }
        return out.toByteArray()
    }
}
