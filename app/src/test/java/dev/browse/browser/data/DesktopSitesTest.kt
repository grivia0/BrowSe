package dev.browse.browser.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The per-site desktop memory.
 *
 * The rules pinned here are the whole feature: which host a URL belongs to, what "remembered"
 * means (only desktop is stored, so an unlisted host inherits the tab's mode), and what happens
 * to the list when it is long, damaged or full of pages that have no host at all.
 */
class DesktopSitesTest {

    @Test
    fun aHostIsLowercaseAndHasNoWwwPrefix() {
        assertEquals("example.com", DesktopSites.hostOf("https://WWW.Example.com/login?x=1"))
        assertEquals("example.com", DesktopSites.hostOf("example.com"))
        assertEquals("news.example.co.uk", DesktopSites.hostOf("http://news.example.co.uk:8080/a"))
    }

    @Test
    fun pagesThatAreNotOnTheWebHaveNoHostRemembered() {
        assertNull(DesktopSites.hostOf(null))
        assertNull(DesktopSites.hostOf(""))
        assertNull(DesktopSites.hostOf("about:blank"))
        assertNull(DesktopSites.hostOf("data:text/html,<p>hi"))
        assertNull(DesktopSites.hostOf("file:///sdcard/page.html"))
    }

    @Test
    fun rememberingAddsTheHostAndAskingForMobileForgetsIt() {
        val desktop = DesktopSites.remember(emptySet(), "example.com", true)
        assertEquals(setOf("example.com"), desktop)
        assertTrue(DesktopSites.isDesktop(desktop, "https://www.example.com/x"))

        val mobile = DesktopSites.remember(desktop, "example.com", false)
        assertTrue(mobile.isEmpty())
        assertFalse(DesktopSites.isDesktop(mobile, "https://example.com/"))
    }

    @Test
    fun anUnlistedHostIsNotDesktop() {
        val hosts = DesktopSites.remember(emptySet(), "desktop.test", true)
        assertTrue(DesktopSites.isDesktop(hosts, "https://desktop.test/page"))
        assertFalse(DesktopSites.isDesktop(hosts, "https://other.test/page"))
        assertFalse(DesktopSites.isDesktop(hosts, null))
    }

    @Test
    fun theMostRecentlyChosenHostComesFirst() {
        var hosts = DesktopSites.remember(emptySet(), "one.test", true)
        hosts = DesktopSites.remember(hosts, "two.test", true)
        // Choosing a host again moves it to the front instead of duplicating it.
        hosts = DesktopSites.remember(hosts, "one.test", true)
        assertEquals(listOf("one.test", "two.test"), hosts.toList())
        assertEquals(2, hosts.size)
    }

    @Test
    fun theListIsBoundedByItsMostRecentEntries() {
        var hosts = emptySet<String>()
        repeat(DesktopSites.MAX_HOSTS + 10) { index ->
            hosts = DesktopSites.remember(hosts, "site$index.test", true)
        }
        assertEquals(DesktopSites.MAX_HOSTS, hosts.size)
        assertTrue(hosts.contains("site${DesktopSites.MAX_HOSTS + 9}.test"))
        assertFalse(hosts.contains("site0.test"))
    }

    @Test
    fun aHostThatIsNullChangesNothing() {
        val hosts = DesktopSites.remember(emptySet(), "example.com", true)
        assertEquals(hosts, DesktopSites.remember(hosts, null, true))
        assertEquals(hosts, DesktopSites.remember(hosts, "  ", false))
    }

    @Test
    fun theStoredFormRoundTripsAndKeepsItsOrder() {
        val hosts = listOf("recent.test", "older.test").toSet()
        val encoded = DesktopSites.encodeHosts(hosts)
        assertEquals(listOf("recent.test", "older.test"), DesktopSites.decodeHosts(encoded).toList())
    }

    @Test
    fun aDamagedPreferenceReadsAsEmptyInsteadOfCrashing() {
        assertTrue(DesktopSites.decodeHosts("{not json").isEmpty())
        assertTrue(DesktopSites.decodeHosts(null).isEmpty())
        assertTrue(DesktopSites.decodeHosts("""["", "  "]""").isEmpty())
    }
}
