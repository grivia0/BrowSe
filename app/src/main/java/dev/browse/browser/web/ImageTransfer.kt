package dev.browse.browser.web

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import android.webkit.CookieManager
import androidx.core.content.FileProvider
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Fetches an image into the app cache so it can be handed to another app.
 *
 * "Share image" and "Copy image" are the two actions that need the bytes rather than the URL:
 * Android shares a content URI, and the clipboard holds a URI too. The download runs here
 * instead of through DownloadManager because nothing is being saved for the user — the file is
 * cache, reachable only through [FileProvider], and swept once it is a day old.
 *
 * Cookies and the tab's user agent go along, or half the web answers 403 for a picture the page
 * is showing right now. A `Referer` is sent for the same reason: hotlink protection keys off it.
 * A `data:` URL needs none of that: its bytes are the URL, so they are decoded straight into the
 * cache (see [DataUrl]). A `blob:` has bytes only the page can read and arrives here already
 * resolved to a `data:` URL by the long-press script.
 *
 * The size ceiling is deliberate: this path exists to attach a picture to a share sheet, not to
 * stage a 200 MB video in the cache. Anything larger is left to "Download image".
 */
object ImageTransfer {

    private const val TAG = "ImageTransfer"
    private const val DIR = "shared-images"
    private const val TIMEOUT_MS = 15_000
    private const val KEEP_MS = 24L * 60 * 60 * 1000

    /** Matches [DataUrl.MAX_BYTES]; the ceiling a share-sheet attachment must stay under. */
    private val MAX_BYTES = DataUrl.MAX_BYTES.toLong()

    /** A cached image plus the type to declare when sharing or copying it. */
    data class CachedImage(val uri: Uri, val mimeType: String)

    /**
     * Stages [url] in the cache. Blocking: call from an IO dispatcher.
     *
     * Returns null when the image cannot be fetched, is too large, or is a source this class
     * cannot read (a bare `blob:`) — the caller then falls back to sharing the link itself.
     */
    fun fetch(context: Context, url: String, userAgent: String?, referer: String?): CachedImage? =
        when (ImageSource.of(url)?.scheme) {
            ImageSource.Scheme.HTTP -> fetchHttp(context, url, userAgent, referer)
            ImageSource.Scheme.DATA -> storeData(context, url)
            else -> null
        }

    /** http(s) download, with the tab's identity and cookies so a CDN serves the same bytes. */
    private fun fetchHttp(
        context: Context,
        url: String,
        userAgent: String?,
        referer: String?,
    ): CachedImage? {
        val connection = runCatching { URL(url).openConnection() as HttpURLConnection }
            .getOrNull() ?: return null
        // The whole body is one try/finally so every early exit still disconnects: a rejected
        // content type or an oversized file must not leave a socket open.
        return try {
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            connection.instanceFollowRedirects = true
            userAgent?.takeIf { it.isNotBlank() }
                ?.let { connection.setRequestProperty("User-Agent", it) }
            referer?.takeIf { it.startsWith("http") }
                ?.let { connection.setRequestProperty("Referer", it) }
            CookieManager.getInstance().getCookie(url)
                ?.let { connection.setRequestProperty("Cookie", it) }
            if (connection.responseCode !in 200..299) return null
            val declared = connection.contentLengthLong
            if (declared > MAX_BYTES) return null

            val directory = File(context.cacheDir, DIR).apply { mkdirs() }
            sweep(directory)
            val mimeType = connection.contentType?.substringBefore(';')?.trim().orEmpty()
                .ifBlank { guessMimeType(url) }
            val file = File(directory, "${digest(url)}.${extension(url, mimeType)}")
            val temp = File(directory, "${file.name}.part")
            connection.inputStream.use { input ->
                temp.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        total += read
                        if (total > MAX_BYTES) {
                            // Unknown length, and bigger than anything a share sheet should
                            // stage: drop the part file and report a failed fetch.
                            temp.delete()
                            return null
                        }
                        output.write(buffer, 0, read)
                    }
                }
            }
            if (!temp.renameTo(file)) {
                file.delete()
                temp.renameTo(file)
            }
            CachedImage(providerUri(context, file), mimeType)
        } catch (error: Exception) {
            Log.w(TAG, "The image could not be fetched for sharing", error)
            null
        } finally {
            connection.disconnect()
        }
    }

    /**
     * Writes the bytes a `data:` URL carries into the same cache the downloads use, so "share
     * image" and "copy image" treat an inline picture exactly like a fetched one.
     */
    private fun storeData(context: Context, url: String): CachedImage? {
        val parsed = DataUrl.parse(url) ?: return null
        return runCatching {
            val directory = File(context.cacheDir, DIR).apply { mkdirs() }
            sweep(directory)
            val file = File(directory, "${digest(url)}.${DataUrl.extensionFor(parsed.mimeType)}")
            val temp = File(directory, "${file.name}.part")
            temp.outputStream().use { it.write(parsed.bytes) }
            if (!temp.renameTo(file)) {
                file.delete()
                temp.renameTo(file)
            }
            CachedImage(providerUri(context, file), parsed.mimeType)
        }.getOrNull()
    }

    /** Shares [image] through the system chooser. */
    fun share(context: Context, image: CachedImage) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = image.mimeType
            putExtra(Intent.EXTRA_STREAM, image.uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching { context.startActivity(Intent.createChooser(intent, "Share image")) }
    }

    /**
     * Puts [image] on the clipboard as a content URI, which is what an image paste needs.
     *
     * Returns false when the platform refuses the clip, so the caller can say so instead of
     * leaving the user to discover an empty clipboard.
     */
    fun copy(context: Context, image: CachedImage): Boolean {
        val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return false
        return runCatching {
            clipboard.setPrimaryClip(ClipData.newUri(context.contentResolver, "Image", image.uri))
            true
        }.getOrDefault(false)
    }

    /**
     * A cache URI under the app's FileProvider.
     *
     * The authority is `<applicationId>.files` (see the manifest provider); [Context.getPackageName]
     * already carries the debug suffix, so a debug build reads through its own provider.
     */
    fun providerUri(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.files", file)

    /** Best-effort sweep of yesterday's shares; the cache is not a store. */
    private fun sweep(directory: File) {
        val cutoff = System.currentTimeMillis() - KEEP_MS
        runCatching {
            directory.listFiles()?.forEach { file ->
                if (file.lastModified() < cutoff) file.delete()
            }
        }
    }

    private fun digest(url: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(url.toByteArray(Charsets.UTF_8))
        return bytes.take(12).joinToString("") { "%02x".format(it) }
    }

    /** Mime types this path can name; anything else is handed over as an opaque image. */
    fun guessMimeType(url: String): String = when (extensionOf(url)) {
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "gif" -> "image/gif"
        "webp" -> "image/webp"
        "avif" -> "image/avif"
        "bmp" -> "image/bmp"
        "svg" -> "image/svg+xml"
        else -> "image/*"
    }

    private fun extension(url: String, mimeType: String): String {
        val fromUrl = extensionOf(url)
        return if (fromUrl.isNotEmpty()) fromUrl else DataUrl.extensionFor(mimeType)
    }

    /** Lower-case extension of the URL's last path segment, or "" when it has none. */
    private fun extensionOf(url: String): String {
        val path = runCatching { Uri.parse(url).path }.getOrNull().orEmpty()
        val name = path.substringAfterLast('/')
        val dot = name.lastIndexOf('.')
        if (dot <= 0 || dot == name.length - 1) return ""
        val value = name.substring(dot + 1).lowercase()
        return if (value.length in 2..5 && value.all { it.isLetterOrDigit() }) value else ""
    }
}
