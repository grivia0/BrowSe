package dev.browse.browser.web

import android.os.LocaleList
import java.util.Locale

/**
 * The language BrowSe presents to websites.
 *
 * Chromium builds the `Accept-Language` request header and `navigator.language(s)` from the
 * process' default locale, and [android.webkit.WebSettings] has no setter for either, so the
 * only supported lever is [Locale.setDefault] *before* a WebView is created.
 *
 * Android reports the device locale as language *and* region — English in Azerbaijan is
 * `en-AZ` — and sites happily answer in the region's language. [languageTag] therefore keeps
 * the language (and script) but drops the region, so pages follow the system language;
 * [resolve] honours an explicit choice from Settings instead.
 */
object BrowserLocale {

    /** Stored value for "use the device language". */
    const val FOLLOW_SYSTEM = ""

    /** A language the user can pick; [tag] is what gets stored. */
    data class Choice(val tag: String, val label: String)

    /** The selectable languages, in the order the Settings dialog lists them. */
    val choices: List<Choice> = listOf(
        Choice(FOLLOW_SYSTEM, "System language"),
        Choice("en", "English"),
        Choice("az", "Azerbaijani"),
        Choice("tr", "Turkish"),
        Choice("ru", "Russian"),
        Choice("de", "German"),
        Choice("fr", "French"),
        Choice("es", "Spanish"),
        Choice("it", "Italian"),
        Choice("nl", "Dutch"),
        Choice("pl", "Polish"),
        Choice("pt", "Portuguese"),
        Choice("uk", "Ukrainian"),
        Choice("ar", "Arabic"),
        Choice("fa", "Persian"),
        Choice("hi", "Hindi"),
        Choice("zh-Hans", "Chinese (Simplified)"),
        Choice("zh-Hant", "Chinese (Traditional)"),
        Choice("ja", "Japanese"),
        Choice("ko", "Korean"),
    )

    /** Device language, captured once in [apply] before it overwrites the process default. */
    @Volatile
    private var deviceTag: String? = null

    /**
     * Language tag of [locale], including its script when it has one: `en-AZ` becomes `en`
     * and `zh-Hant-TW` becomes `zh-Hant`. The region is deliberately dropped.
     */
    fun languageTag(locale: Locale): String {
        if (locale.language.isEmpty()) return "en"
        return if (locale.script.isEmpty()) {
            locale.language
        } else {
            "${locale.language}-${locale.script}"
        }
    }

    /** Language tag of the device, unaffected by [apply]. */
    fun systemTag(): String = deviceTag ?: languageTag(Locale.getDefault())

    /** The tag to apply for a stored [setting]; blank means the device language. */
    fun resolve(setting: String): String {
        val trimmed = setting.trim()
        return if (trimmed.isEmpty()) systemTag() else trimmed
    }

    /** Label for [tag], e.g. "German" or "System language (English)". */
    fun describe(tag: String): String {
        val known = choices.firstOrNull { it.tag == tag }?.label
        if (tag != FOLLOW_SYSTEM) return known ?: tag
        val device = systemTag()
        val name = choices.firstOrNull { it.tag == device }?.label
            ?: Locale.forLanguageTag(device).getDisplayLanguage(Locale.ENGLISH).ifEmpty { device }
        return "System language (${name.replaceFirstChar { it.uppercaseChar() }})"
    }

    /**
     * Makes [tag] the process default locale. Call this before the first WebView exists and
     * rebuild the existing ones afterwards: the header is fixed when a WebView is created.
     */
    fun apply(tag: String) {
        // The first call happens before the default locale is replaced, so it still sees
        // the device language rather than the one we are about to install.
        if (deviceTag == null) deviceTag = languageTag(Locale.getDefault())
        val locale = runCatching { Locale.forLanguageTag(tag) }.getOrNull() ?: return
        if (locale.language.isEmpty()) return
        Locale.setDefault(locale)
        runCatching { LocaleList.setDefault(LocaleList(locale)) }
    }
}
