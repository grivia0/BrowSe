package dev.browse.browser.web

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class BrowserLocaleTest {

    private fun locale(language: String, region: String): Locale =
        Locale.Builder().setLanguage(language).setRegion(region).build()

    @Test
    fun `region is dropped from the language tag`() {
        assertEquals("en", BrowserLocale.languageTag(locale("en", "AZ")))
        assertEquals("az", BrowserLocale.languageTag(locale("az", "AZ")))
        assertEquals("de", BrowserLocale.languageTag(locale("de", "CH")))
        assertEquals("pt", BrowserLocale.languageTag(locale("pt", "BR")))
    }

    @Test
    fun `script survives while the region does not`() {
        assertEquals("zh-Hant", BrowserLocale.languageTag(Locale.forLanguageTag("zh-Hant-TW")))
        assertEquals("zh-Hans", BrowserLocale.languageTag(Locale.forLanguageTag("zh-Hans-CN")))
    }

    @Test
    fun `locale without a language falls back to english`() {
        assertEquals("en", BrowserLocale.languageTag(Locale.ROOT))
    }

    @Test
    fun `an explicit choice is used verbatim`() {
        assertEquals("az", BrowserLocale.resolve("az"))
        assertEquals("zh-Hant", BrowserLocale.resolve(" zh-Hant "))
    }

    @Test
    fun `the system choice follows the device language, not its region`() {
        val original = Locale.getDefault()
        try {
            Locale.setDefault(locale("en", "AZ"))
            assertEquals("en-AZ", Locale.getDefault().toLanguageTag())
            assertEquals("en", BrowserLocale.resolve(""))
            assertEquals("en", BrowserLocale.systemTag())
        } finally {
            Locale.setDefault(original)
        }
    }

    @Test
    fun `labels describe the stored choice`() {
        assertEquals("Azerbaijani", BrowserLocale.describe("az"))
        assertEquals("Chinese (Traditional)", BrowserLocale.describe("zh-Hant"))
        assertTrue(BrowserLocale.describe(BrowserLocale.FOLLOW_SYSTEM).startsWith("System language ("))
    }

    @Test
    fun `every choice has a distinct tag and a label`() {
        val tags = BrowserLocale.choices.map { it.tag }
        assertEquals(tags.size, tags.toSet().size)
        assertEquals(BrowserLocale.FOLLOW_SYSTEM, tags.first())
        assertTrue(BrowserLocale.choices.all { it.tag.isNotBlank() || it.tag == BrowserLocale.FOLLOW_SYSTEM })
        assertTrue(BrowserLocale.choices.all { it.label.isNotBlank() })
    }
}
