package dev.browse.browser.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The persisted tab schema.
 *
 * This is where a tab field goes missing without anything failing: the record loads, the list
 * looks right, and only the feature that reads the field is quietly broken. The desktop-site
 * flag was in that state — held in memory while the tab was alive and gone after a relaunch —
 * so the round trip is pinned here, next to the vault codec it sits beside.
 */
class TabCodecTest {

    @Test
    fun keepsTheDesktopSiteFlagAcrossARoundTrip() {
        val tabs = listOf(
            TabRecord(id = "desktop", url = "https://www.youtube.com/", desktop = true),
            TabRecord(id = "mobile", url = "https://example.com/"),
        )

        val decoded = TabCodec.decode(TabCodec.encode(tabs))

        assertEquals(listOf("desktop", "mobile"), decoded.map { it.id })
        assertTrue(decoded[0].desktop)
        assertFalse(decoded[1].desktop)
    }

    @Test
    fun readsATabSavedBeforeTheFlagExistedAsMobile() {
        // Exactly what 1.1.0 wrote: no "desktop" key at all.
        val saved = """[{"id":"a","url":"https://example.com/","title":"Example",""" +
            """"groupId":null,"createdAt":1,"lastActiveAt":2,"previewPath":null}]"""

        val decoded = TabCodec.decode(saved)

        assertEquals(1, decoded.size)
        assertFalse(decoded.single().desktop)
    }

    @Test
    fun keepsANewTabPageTabWithoutInventingAUrl() {
        val decoded = TabCodec.decode(TabCodec.encode(listOf(TabRecord(id = "blank", url = null))))

        assertNull(decoded.single().url)
        assertEquals("", decoded.single().title)
        assertNull(decoded.single().previewPath)
        assertNull(decoded.single().groupId)
    }

    @Test
    fun dropsOnlyTheRowThatCannotBeRead() {
        val saved = """[{"url":"https://example.com/"},{"id":"kept","url":"https://ok.test/"},"nope"]"""

        val decoded = TabCodec.decode(saved)

        assertEquals(listOf("kept"), decoded.map { it.id })
    }

    @Test
    fun survivesAStoredListThatIsNotJson() {
        assertEquals(emptyList<TabRecord>(), TabCodec.decode("{truncated"))
        assertEquals(emptyList<TabRecord>(), TabCodec.decode(""))
    }

    @Test
    fun encodesAnEmptyListAsAnEmptyArray() {
        assertEquals("[]", TabCodec.encode(emptyList()))
        assertEquals(emptyList<TabRecord>(), TabCodec.decode("[]"))
    }
}
