package dev.browse.browser.data.vault

import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The autofill scope rule: which page a saved login may be offered on.
 *
 * These cases are the actual contract of the feature — the sheet only ever shows entries this
 * object approved, so a mistake here hands a password to the wrong site.
 */
class LoginOriginTest {

    @Test
    fun exactHostMatches() {
        assertTrue(LoginOrigin.matches("https://example.com/login", "https://example.com"))
    }

    @Test
    fun wwwIsNotPartOfTheIdentity() {
        assertTrue(LoginOrigin.matches("https://www.example.com", "https://example.com"))
        assertTrue(LoginOrigin.matches("https://example.com", "https://www.example.com"))
    }

    @Test
    fun savedApexFillsSubdomains() {
        assertTrue(LoginOrigin.matches("https://login.example.com/signin", "https://example.com"))
    }

    @Test
    fun savedSubdomainDoesNotFillTheApex() {
        assertFalse(LoginOrigin.matches("https://example.com", "https://login.example.com"))
    }

    @Test
    fun differentSiteNeverMatches() {
        assertFalse(LoginOrigin.matches("https://evil.com", "https://example.com"))
        // Suffix without a dot boundary is a different host, not a subdomain.
        assertFalse(LoginOrigin.matches("https://notexample.com", "https://example.com"))
    }

    @Test
    fun pathAndPortAreIgnored() {
        assertTrue(LoginOrigin.matches("https://example.com:8443/anything", "https://example.com/login?x=1"))
    }

    @Test
    fun httpsSavedLoginRefusesPlainHttpPage() {
        assertFalse(LoginOrigin.matches("http://example.com", "https://example.com"))
    }

    @Test
    fun httpSavedLoginStillFillsHttps() {
        assertTrue(LoginOrigin.matches("https://example.com", "http://example.com"))
    }

    @Test
    fun bareHostIsReadAsHttps() {
        assertTrue(LoginOrigin.matches("https://example.com", "example.com"))
        assertFalse(LoginOrigin.matches("http://example.com", "example.com"))
    }

    @Test
    fun unsupportedSchemesAndEmptyValuesAreRejected() {
        assertFalse(LoginOrigin.matches("javascript:alert(1)", "https://example.com"))
        assertFalse(LoginOrigin.matches("https://example.com", ""))
        assertFalse(LoginOrigin.matches("", "https://example.com"))
        assertFalse(LoginOrigin.matches("ftp://example.com", "ftp://example.com"))
    }

    @Test
    fun hostAndOriginAreNormalised() {
        assertEquals("example.com", LoginOrigin.host("https://www.example.com/a/b?c=1"))
        assertEquals("https://example.com", LoginOrigin.origin("HTTPS://WWW.Example.COM:443/x"))
        assertNull(LoginOrigin.host("about:blank"))
        assertNull(LoginOrigin.host(""))
    }
}
