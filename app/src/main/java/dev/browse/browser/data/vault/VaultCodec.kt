package dev.browse.browser.data.vault

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.util.UUID

/**
 * JSON/CSV shapes of the vault and of the managers it can import from.
 *
 * Two formats live here:
 *
 * - the vault's own payload — a versioned `{ "entries": [...] }` document that is only ever
 *   written inside an encrypted container, and
 * - the plaintext shapes other managers export: Chrome's `[{name,url,username,password}]`,
 *   Bitwarden's JSON (`items[].login`) and CSV (both the Chrome and Bitwarden column sets),
 *   and Firefox's `{ "logins": [...] }`.
 *
 * Plaintext import is deliberately tolerant: field names are matched against a list of aliases,
 * rows with neither a username nor a password are dropped, and a duplicate site+username pair
 * replaces the earlier one instead of adding a second copy. Nothing here touches the filesystem,
 * so the whole parser is covered by JVM tests.
 */
object VaultCodec {

    private const val ENTRIES_VERSION = 1

    /** Aliases accepted for each credential field, in priority order (all lowercase). */
    private val TITLE_KEYS = listOf("title", "name", "account", "site")
    private val USERNAME_KEYS = listOf("username", "login_username", "user", "login", "email")
    private val PASSWORD_KEYS = listOf("password", "login_password", "pass")
    private val URL_KEYS = listOf("url", "login_uri", "website", "hostname", "web site")
    private val NOTES_KEYS = listOf("notes", "note", "comments")

    /** The column order Chrome's password CSV uses, assumed when a file has no header row. */
    private val CHROME_COLUMNS = listOf("name", "url", "username", "password")

    // ------------------------------------------------------------------ vault

    /** The vault payload: what the on-disk file decrypts to, and what exports encrypt. */
    fun encodeEntries(entries: List<Credential>): String {
        val array = JSONArray()
        entries.forEach { entry ->
            array.put(
                JSONObject().apply {
                    put("id", entry.id)
                    put("title", entry.title)
                    put("username", entry.username)
                    put("password", entry.password)
                    if (entry.url.isNotBlank()) put("url", entry.url)
                    if (entry.notes.isNotBlank()) put("notes", entry.notes)
                    put("updatedAt", entry.updatedAt)
                }
            )
        }
        return JSONObject().put("version", ENTRIES_VERSION).put("entries", array).toString(2)
    }

    fun decodeEntries(json: String): List<Credential> {
        val root = runCatching { JSONObject(json) }.getOrElse { return emptyList() }
        return toCredentials(root.optJSONArray("entries"))
    }

    /**
     * Merges [incoming] into [existing] by site+username.
     *
     * An imported row keeps the local id of the entry it replaces so a list that is already on
     * screen does not lose its selection, and the result is sorted by title so the screen's order
     * is stable across imports.
     */
    fun merge(existing: List<Credential>, incoming: List<Credential>): List<Credential> {
        val byKey = LinkedHashMap<String, Credential>()
        existing.forEach { byKey[it.key] = it }
        incoming.forEach { entry ->
            val current = byKey[entry.key]
            byKey[entry.key] = if (current != null) entry.copy(id = current.id) else entry
        }
        return byKey.values.sortedBy { it.displayTitle.lowercase() }
    }

    // ----------------------------------------------------------------- import

    /**
     * Parses a plaintext export from another manager.
     *
     * JSON is detected by its first character and CSV is the fallback, which is how every
     * manager's export looks; the result is deduplicated so re-importing the same file twice
     * does not double the vault.
     */
    fun parseImport(text: String): List<Credential> {
        val trimmed = text.trim().removePrefix("\uFEFF")
        if (trimmed.isEmpty()) return emptyList()
        val entries = when (trimmed.first()) {
            '{' -> parseJsonObject(trimmed)
            '[' -> runCatching { parseJsonArray(JSONArray(trimmed)) }.getOrElse { emptyList() }
            else -> parseCsv(trimmed)
        }
        return merge(emptyList(), entries.filter { it.isUsable })
    }

    private fun parseJsonObject(text: String): List<Credential> = runCatching {
        val root = JSONObject(text)
        when {
            root.has("entries") -> toCredentials(root.optJSONArray("entries"))
            root.has("items") -> parseJsonArray(root.optJSONArray("items")) // Bitwarden
            root.has("logins") -> parseJsonArray(root.optJSONArray("logins")) // Firefox
            else -> listOfNotNull(toCredential(root)) // a single login object
        }
    }.getOrElse { emptyList() }

    private fun parseJsonArray(array: JSONArray?): List<Credential> {
        array ?: return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            toCredential(array.optJSONObject(index))
        }
    }

    private fun toCredentials(array: JSONArray?): List<Credential> = parseJsonArray(array)

    /**
     * Maps one JSON object onto a [Credential].
     *
     * Bitwarden nests the secret under `login`; Firefox and Chrome put it at the top level, and
     * Bitwarden's URLs live one level deeper still (`login.uris[0].uri`). Returning null keeps
     * cards, notes and identities out of a password vault.
     */
    private fun toCredential(json: JSONObject?): Credential? {
        json ?: return null
        val login = json.optJSONObject("login")
        val title = firstString(json, TITLE_KEYS)
        val username = firstString(login ?: json, USERNAME_KEYS)
        val password = firstString(login ?: json, PASSWORD_KEYS)
        val nestedUrl = login?.optJSONArray("uris")
            ?.optJSONObject(0)
            ?.optString("uri")
            ?.takeIf { it.isNotBlank() && it != "null" }
            .orEmpty()
        val url = firstString(login ?: json, URL_KEYS).ifBlank { nestedUrl }
        if (title.isBlank() && username.isBlank() && password.isBlank()) return null
        val id = json.optString("id").takeIf { it.isNotBlank() && it != "null" }
            ?: UUID.randomUUID().toString()
        return Credential(
            id = id,
            title = title.ifBlank { hostOf(url).ifBlank { "Untitled" } },
            username = username,
            password = password,
            url = url,
            notes = firstString(json, NOTES_KEYS),
            updatedAt = json.optLong("updatedAt", 0L).takeIf { it > 0L }
                ?: System.currentTimeMillis(),
        ).takeIf { it.isUsable }
    }

    private fun firstString(json: JSONObject, keys: List<String>): String {
        keys.forEach { key ->
            val value = json.optString(key)
            if (value.isNotBlank() && value != "null") return value
        }
        return ""
    }

    /**
     * Parses a CSV export, with or without a header row.
     *
     * A header row is detected by any column being a known alias, and then columns are located
     * by name — that single rule covers Chrome (`name,url,username,password,note`), Bitwarden
     * (`folder,favorite,type,name,…,login_uri,login_username,login_password,…`) and 1Password's
     * title/url/username/password layout. A file without a header falls back to Chrome's order,
     * which is what most exports of that kind are.
     */
    private fun parseCsv(text: String): List<Credential> {
        val rows = csvRows(text)
        if (rows.isEmpty()) return emptyList()
        val first = rows.first().map { it.trim().lowercase() }
        val hasHeader = first.any { it in TITLE_KEYS || it in USERNAME_KEYS || it in PASSWORD_KEYS }
        val columns = if (hasHeader) first else CHROME_COLUMNS
        val titleIndex = columnIndex(columns, TITLE_KEYS)
        val userIndex = columnIndex(columns, USERNAME_KEYS)
        val passIndex = columnIndex(columns, PASSWORD_KEYS)
        val urlIndex = columnIndex(columns, URL_KEYS)
        val notesIndex = columnIndex(columns, NOTES_KEYS)
        val dataRows = if (hasHeader) rows.drop(1) else rows
        return dataRows.mapNotNull { row ->
            val url = row.valueAt(urlIndex)
            val title = row.valueAt(titleIndex).ifBlank { hostOf(url).ifBlank { "Untitled" } }
            Credential(
                id = UUID.randomUUID().toString(),
                title = title,
                username = row.valueAt(userIndex),
                password = row.valueAt(passIndex),
                url = url,
                notes = row.valueAt(notesIndex),
            ).takeIf { it.isUsable }
        }
    }

    private fun columnIndex(columns: List<String>, aliases: List<String>): Int =
        columns.indexOfFirst { it in aliases }

    private fun List<String>.valueAt(index: Int): String =
        if (index in indices) this[index].trim() else ""

    /**
     * Splits CSV into rows and fields, honouring quotes.
     *
     * Managers quote any field that contains a comma, and Chrome quotes passwords that contain
     * quotes by doubling them; both would corrupt a naive `split(",")`. Rows where every field is
     * blank are dropped, which also takes care of the trailing newline of every exporter.
     */
    private fun csvRows(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val field = StringBuilder()
        var quoted = false
        var index = 0
        fun endField() {
            row.add(field.toString())
            field.clear()
        }
        fun endRow() {
            endField()
            if (row.any { it.isNotBlank() }) rows.add(row)
            row = mutableListOf()
        }
        while (index < text.length) {
            val char = text[index]
            when {
                quoted -> when {
                    char == '"' && index + 1 < text.length && text[index + 1] == '"' -> {
                        field.append('"')
                        index++
                    }
                    char == '"' -> quoted = false
                    else -> field.append(char)
                }
                char == '"' -> quoted = true
                char == ',' -> endField()
                char == '\n' || char == '\r' -> {
                    if (char == '\r' && index + 1 < text.length && text[index + 1] == '\n') index++
                    endRow()
                }
                else -> field.append(char)
            }
            index++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) endRow()
        return rows
    }

    /** Host of [url] without `www.`, for titles built from a URL that has no name column. */
    private fun hostOf(url: String): String {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return ""
        val withScheme = if (trimmed.contains("://")) trimmed else "https://$trimmed"
        return runCatching { URI(withScheme).host }.getOrNull().orEmpty().removePrefix("www.")
    }
}

