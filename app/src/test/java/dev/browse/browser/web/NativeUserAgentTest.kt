package dev.browse.browser.web

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The identity WebView reports by itself.
 *
 * This parser is what undoes a desktop identity, so the cases that matter are the shapes real
 * WebViews send: the full user agent, the reduced one Android 10+ sends by default (`Android 10;
 * K`, no model, no build tag), and strings that are not a browser at all.
 */
class NativeUserAgentTest {

    /** What a Pixel reports with the "full" user agent, which is what WebSettings returns. */
    private val pixelUa = "Mozilla/5.0 (Linux; Android 14; Pixel 8 Pro Build/UQ1A.240205.004; wv) " +
        "AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/131.0.6778.135 " +
        "Mobile Safari/537.36"

    /** The reduced user agent: no model, no build tag, just the platform version. */
    private val reducedUa = "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    @Test
    fun aMobileUserAgentParsesIntoAMobileIdentity() {
        val identity = NativeUserAgent.parse(pixelUa) ?: error("expected an identity")
        assertEquals("131.0.6778.135", identity.fullVersion)
        assertEquals("131", identity.majorVersion)
        assertEquals("14.0.0", identity.platformVersion)
        assertEquals("Pixel 8 Pro", identity.model)
        assertTrue(identity.mobile)
    }

    @Test
    fun theReducedUserAgentStillParsesWithoutAModel() {
        val identity = NativeUserAgent.parse(reducedUa) ?: error("expected an identity")
        assertEquals("131.0.0.0", identity.fullVersion)
        assertEquals("10.0.0", identity.platformVersion)
        assertEquals("", identity.model)
        assertTrue(identity.mobile)
    }

    @Test
    fun theDesktopIdentityIsNotMobile() {
        val identity = NativeUserAgent.parse(DesktopUa.USER_AGENT) ?: error("expected an identity")
        assertFalse(identity.mobile)
        assertEquals(DesktopUa.FULL_VERSION, identity.fullVersion)
    }

    @Test
    fun brandsAreChromiumShaped() {
        val brands = (NativeUserAgent.parse(pixelUa) ?: error("expected an identity")).brands
        assertEquals(3, brands.size)
        // The GREASE entry first, then the real ones; WebKit rejects a blank brand or version.
        assertEquals("Not?A_Brand", brands[0].brand)
        assertEquals("Chromium", brands[1].brand)
        assertEquals("131", brands[1].majorVersion)
        assertEquals("131.0.6778.135", brands[1].fullVersion)
        assertTrue(brands.all { it.brand.isNotBlank() && it.fullVersion.isNotBlank() })
    }

    @Test
    fun somethingThatIsNotAChromiumUserAgentYieldsNothing() {
        assertNull(NativeUserAgent.parse(""))
        assertNull(NativeUserAgent.parse("Dalvik/2.1.0 (Linux; U; Android 9)"))
        assertNull(NativeUserAgent.parse("curl/8.0.1"))
    }
}
