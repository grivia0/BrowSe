package dev.browse.browser.web

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Which image `src` values the long-press sheet accepts.
 *
 * The rule mirrors what each action needs: `http(s)` and `data:` carry fetchable bytes, a `blob:`
 * has bytes only the page can read, and everything else — `file:`, `javascript:`, fragments — has
 * nothing the app could open, copy, share or save.
 */
class ImageSourceTest {

    @Test
    fun anHttpImageIsFetchable() {
        val source = ImageSource.of("https://cdn.example.com/a/b.jpg") ?: error("expected a source")
        assertEquals(ImageSource.Scheme.HTTP, source.scheme)
        assertTrue(source.fetchable)
        assertEquals("https://cdn.example.com/a/b.jpg", source.url)
    }

    @Test
    fun aDataImageIsFetchableAndKeepsItsPayload() {
        val value = "data:image/png;base64,iVBORw0KGgo="
        val source = ImageSource.of(value) ?: error("expected a source")
        assertEquals(ImageSource.Scheme.DATA, source.scheme)
        assertTrue(source.fetchable)
        assertEquals(value, source.url)
    }

    @Test
    fun aBlobImageIsRecognisedButNotFetchable() {
        val source = ImageSource.of("blob:https://example.com/6f1c-uuid") ?: error("expected a source")
        assertEquals(ImageSource.Scheme.BLOB, source.scheme)
        assertFalse(source.fetchable)
    }

    @Test
    fun sourcesWithNothingToActOnAreRefused() {
        assertNull(ImageSource.of(null))
        assertNull(ImageSource.of(""))
        assertNull(ImageSource.of("   "))
        assertNull(ImageSource.of("javascript:alert(1)"))
        assertNull(ImageSource.of("file:///sdcard/photo.jpg"))
        assertNull(ImageSource.of("#fragment"))
        assertNull(ImageSource.of("data:image/png;base64"))
    }

    @Test
    fun anHttpUrlWithoutAHostIsRefused() {
        assertNull(ImageSource.of("https:///image.png"))
        assertNull(ImageSource.of("http://?x=1"))
    }

    @Test
    fun surroundingWhitespaceIsTrimmed() {
        val source = ImageSource.of("  https://example.com/i.png\n") ?: error("expected a source")
        assertEquals("https://example.com/i.png", source.url)
    }
}
