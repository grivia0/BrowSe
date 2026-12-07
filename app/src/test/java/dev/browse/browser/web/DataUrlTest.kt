package dev.browse.browser.web

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Decoding the picture out of a `data:` URL.
 *
 * A `data:` image has no address to fetch, so copy, share and download all depend on this
 * parser getting the bytes and the declared type right — and on refusing the shapes a page could
 * use to make the app allocate something enormous.
 */
class DataUrlTest {

    @Test
    fun aBase64PayloadDecodesAndKeepsItsType() {
        val parsed = DataUrl.parse("data:text/plain;base64,SGVsbG8=") ?: error("expected a payload")
        assertEquals("text/plain", parsed.mimeType)
        assertEquals("Hello", String(parsed.bytes, Charsets.UTF_8))
    }

    @Test
    fun theBase64FlagIsCaseInsensitive() {
        val parsed = DataUrl.parse("data:text/plain;BASE64,SGVsbG8=") ?: error("expected a payload")
        assertEquals("Hello", String(parsed.bytes, Charsets.UTF_8))
    }

    @Test
    fun aPercentEncodedPlainPayloadDecodes() {
        val parsed = DataUrl.parse("data:text/plain,Hello%20world") ?: error("expected a payload")
        assertEquals("Hello world", String(parsed.bytes, Charsets.UTF_8))
    }

    @Test
    fun percentEncodingCarriesRawBytesSoBinaryImagesSurvive() {
        val parsed = DataUrl.parse("data:image/png,%89PNG") ?: error("expected a payload")
        assertEquals("image/png", parsed.mimeType)
        assertArrayEquals(byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte()), parsed.bytes)
    }

    @Test
    fun aMissingTypeFallsBackToAnOpaqueOne() {
        val parsed = DataUrl.parse("data:;base64,SGVsbG8=") ?: error("expected a payload")
        assertEquals("application/octet-stream", parsed.mimeType)
    }

    @Test
    fun theCapRejectsAPayloadLargerThanTheCallerWillStage() {
        val payload = "data:text/plain;base64,SGVsbG8="
        assertEquals("Hello", String(DataUrl.parse(payload, maxBytes = 5)?.bytes ?: error("expected a payload")))
        assertNull(DataUrl.parse(payload, maxBytes = 4))
    }

    @Test
    fun malformedOrEmptyInputIsRefused() {
        assertNull(DataUrl.parse("https://example.com/image.png"))
        assertNull(DataUrl.parse("data:text/plain"))
        assertNull(DataUrl.parse("data:text/plain,"))
        assertNull(DataUrl.parse("data:text/plain;base64,@@@@"))
    }

    @Test
    fun isDataUrlNeedsAPayloadSeparator() {
        assertTrue(DataUrl.isDataUrl("data:image/png;base64,AAAA"))
        assertTrue(!DataUrl.isDataUrl("data:image/png;base64"))
        assertTrue(!DataUrl.isDataUrl("blob:https://example.com/1"))
    }

    @Test
    fun extensionsAreNamedForTheCommonImageTypes() {
        assertEquals("png", DataUrl.extensionFor("image/png"))
        assertEquals("jpg", DataUrl.extensionFor("image/jpeg"))
        assertEquals("svg", DataUrl.extensionFor("image/svg+xml"))
        assertEquals("img", DataUrl.extensionFor("image/unknown"))
        assertEquals("img", DataUrl.extensionFor(""))
    }
}
