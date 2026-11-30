package dev.browse.browser.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Address-bar rules: plain text that names nothing must become a search, never a request to
 * an unusable URL such as `https://.` (which loads a blank page with no error to show).
 */
class AddressInputTest {

    private val search = { query: String -> "https://search.test/?q=" + query.replace(" ", "+") }

    private fun normalize(input: String, httpsOnly: Boolean = true): String =
        AddressInput.normalize(input, httpsOnly, search)

    @Test
    fun hostsGetHttps() {
        assertEquals("https://example.com", normalize("example.com"))
        assertEquals("https://example.com/a?b=c", normalize("example.com/a?b=c"))
        assertEquals("https://sub.example.co.uk/", normalize("sub.example.co.uk/"))
        assertEquals("https://192.168.0.1:8080", normalize("192.168.0.1:8080"))
        assertEquals("https://localhost:3000", normalize("localhost:3000"))
        assertEquals("https://LOCALHOST", normalize("LOCALHOST"))
    }

    @Test
    fun dotOnlyInputIsSearchedInsteadOfNavigated() {
        assertEquals("https://search.test/?q=.", normalize("."))
        assertEquals("https://search.test/?q=..", normalize(".."))
        assertEquals("https://search.test/?q=...", normalize("..."))
    }

    @Test
    fun wordsAreSearched() {
        assertEquals("https://search.test/?q=hello+world", normalize("hello world"))
        assertEquals("https://search.test/?q=weather", normalize("weather"))
    }

    @Test
    fun explicitSchemesAreKeptAndInsecureOnesUpgraded() {
        assertEquals("https://example.com/x", normalize("https://example.com/x"))
        assertEquals("https://example.com/x", normalize("http://example.com/x"))
        assertEquals("http://example.com/x", normalize("http://example.com/x", httpsOnly = false))
    }

    @Test
    fun internalSchemesPassThrough() {
        assertEquals("about:blank", normalize("about:blank"))
        assertEquals("data:text/plain,hi", normalize("data:text/plain,hi"))
    }

    @Test
    fun blankInputLoadsNothing() {
        assertEquals("", normalize("   "))
    }

    @Test
    fun hostDetectionMatchesTheNormalizer() {
        assertTrue(AddressInput.looksLikeHost("example.com"))
        assertTrue(AddressInput.looksLikeHost("10.0.0.1"))
        assertTrue(AddressInput.looksLikeHost("localhost"))
        assertFalse(AddressInput.looksLikeHost("."))
        assertFalse(AddressInput.looksLikeHost("example com"))
        assertFalse(AddressInput.looksLikeHost("what is 2.0"))
    }
}
