package dev.browse.browser.web

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.URLUtil
import dev.browse.browser.data.DownloadEntry

/**
 * Thin wrapper around the system DownloadManager.
 *
 * No destination is set: DownloadManager then writes to the public Downloads collection
 * itself, so BrowSe needs no storage permission on any supported API level, and the file
 * stays visible after the app is uninstalled.
 */
object Downloads {

    fun fileName(url: String, contentDisposition: String?, mimeType: String?): String =
        runCatching { URLUtil.guessFileName(url, contentDisposition, mimeType) }.getOrDefault("download")

    /** Queues [url]; returns the DownloadManager id, or null when the request is rejected. */
    fun enqueue(
        context: Context,
        url: String,
        userAgent: String?,
        contentDisposition: String?,
        mimeType: String?,
    ): Long? {
        val manager = context.getSystemService(DownloadManager::class.java) ?: return null
        return runCatching {
            val request = DownloadManager.Request(Uri.parse(url)).apply {
                setTitle(fileName(url, contentDisposition, mimeType))
                setDescription("Saved by BrowSe")
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setAllowedOverMetered(true)
                setAllowedOverRoaming(true)
                mimeType?.takeIf { it.isNotBlank() }?.let { setMimeType(it) }
                userAgent?.takeIf { it.isNotBlank() }?.let { addRequestHeader("User-Agent", it) }
                CookieManager.getInstance().getCookie(url)?.let { addRequestHeader("Cookie", it) }
            }
            manager.enqueue(request)
        }.getOrNull()
    }

    /** Re-reads status and byte counts for the stored records. */
    fun refresh(context: Context, entries: List<DownloadEntry>): List<DownloadEntry> {
        if (entries.isEmpty()) return entries
        val manager = context.getSystemService(DownloadManager::class.java) ?: return entries
        val updates = mutableMapOf<Long, DownloadEntry>()
        runCatching {
            val query = DownloadManager.Query().setFilterById(*entries.map { it.id }.toLongArray())
            manager.query(query)?.use { cursor ->
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_ID))
                    val stored = entries.firstOrNull { it.id == id } ?: continue
                    val downloaded = cursor.getLong(
                        cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                    )
                    val total = cursor.getLong(
                        cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                    )
                    updates[id] = stored.copy(
                        status = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)),
                        bytesDownloaded = downloaded,
                        totalBytes = if (total > 0) total else stored.totalBytes,
                    )
                }
            }
        }
        return entries.map { updates[it.id] ?: it }
    }

    fun open(context: Context, entry: DownloadEntry) {
        val manager = context.getSystemService(DownloadManager::class.java) ?: return
        val uri = runCatching { manager.getUriForDownloadedFile(entry.id) }.getOrNull() ?: return
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, entry.mimeType ?: "*/*")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    fun isComplete(status: Int): Boolean = status == DownloadManager.STATUS_SUCCESSFUL
}
