package dev.browse.browser.data.vault

/**
 * One saved login.
 *
 * `url` sits next to the human-readable [title] because every manager BrowSe imports from
 * (Chrome, Bitwarden, Firefox) carries a URL, and a future autofill pass needs the origin
 * rather than the label the user typed.
 */
data class Credential(
    val id: String,
    val title: String,
    val username: String,
    val password: String,
    val url: String = "",
    val notes: String = "",
    val updatedAt: Long = System.currentTimeMillis(),
) {

    /**
     * Merge identity: the same site with the same username is the same login.
     *
     * `lowercase()` is locale-independent in Kotlin, so the key does not change with the
     * device language — an import is idempotent on every device.
     */
    val key: String get() = "${title.trim().lowercase()}\u0000${username.trim().lowercase()}"

    val displayTitle: String get() = title.trim().ifBlank { "Untitled" }

    /** False for import rows that carry neither a username nor a password. */
    val isUsable: Boolean get() = username.isNotBlank() || password.isNotBlank()
}
