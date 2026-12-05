package dev.browse.browser.filter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * The refresh store: which copy of a list gets read, and what is allowed to replace it.
 *
 * These tests are the reason a bad download cannot take the blocker down with it — they pin the
 * "keep the previous copy" behaviour and the validation that decides what a filter list even is.
 */
class FilterListStoreTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val source = FilterSources.ads.first()

    private fun store() = FilterListStore(folder.newFolder("filters"))

    private fun body(marker: String): String = buildString {
        append("[Adblock Plus 2.0]\n")
        append("! Title: test list $marker\n")
        repeat(200) { index -> append("||ads$index.$marker.example^\n") }
    }

    @Test
    fun freshInstallReadsTheBundledCopies() {
        val store = store()
        assertNull(store.cached(source))
        assertNull(store.lastUpdated())
        assertFalse(store.hasDownloaded(FilterSources.all))
        assertEquals(0L, store.sizeOf(source))
    }

    @Test
    fun savedListBecomesTheOneThatIsRead() {
        val store = store()
        val at = 1_700_000_000_000L
        assertTrue(store.save(source, at) { output -> output.write(body("one").toByteArray()) })

        assertNotNull(store.cached(source))
        assertEquals(at, store.lastUpdated())
        assertEquals(body("one").length.toLong(), store.cached(source)?.length())
        assertTrue(store.hasDownloaded(listOf(source)))
    }

    @Test
    fun aNewSaveReplacesThePreviousOne() {
        val store = store()
        store.save(source) { output -> output.write(body("first").toByteArray()) }
        store.save(source) { output -> output.write(body("second").toByteArray()) }

        val cached = store.cached(source) ?: error("expected a cached copy")
        val contents = cached.readText()
        assertTrue(contents.contains("second"))
        assertFalse(contents.contains("first"))
    }

    @Test
    fun aBodyThatIsTooSmallIsRejected() {
        val store = store()
        assertFalse(store.save(source) { output -> output.write("! tiny\n".toByteArray()) })
        assertNull(store.cached(source))
        assertNull(store.lastUpdated())
    }

    @Test
    fun anHtmlErrorPageIsRejected() {
        val store = store()
        val page = buildString {
            append("<!DOCTYPE html><html><head><title>503</title></head><body>\n")
            repeat(200) { append("|| not a rule, but the page is long enough $it\n") }
            append("</body></html>\n")
        }
        assertFalse(store.save(source) { output -> output.write(page.toByteArray()) })
        assertNull(store.cached(source))
    }

    @Test
    fun anInterruptedDownloadIsNotReadBack() {
        val store = store()
        val partial = File(folder.root, "filters/${source.fileName}.part")
        partial.parentFile?.mkdirs()
        partial.writeText(body("partial"))
        assertNull(store.cached(source))
    }

    @Test
    fun clearReturnsToTheBundledCopies() {
        val store = store()
        store.save(source) { output -> output.write(body("downloaded").toByteArray()) }
        assertTrue(store.hasDownloaded(listOf(source)))

        assertTrue(store.clear())
        assertNull(store.cached(source))
        assertNull(store.lastUpdated())
    }

    @Test
    fun aCorruptMetadataFileIsTolerated() {
        val store = store()
        store.save(source) { output -> output.write(body("good").toByteArray()) }
        File(folder.root, "filters/meta.json").writeText("{not json")

        // The list is still usable; only the timestamp is unknown, and a refresh rewrites both.
        assertNotNull(store.cached(source))
        assertNull(store.lastUpdated())
    }

    @Test
    fun usabilityNeedsAHeaderOrARule() {
        val directory = folder.newFolder("probe")

        fun file(name: String, contents: String): File =
            File(directory, name).apply { writeText(contents) }

        assertFalse(FilterListStore.isUsable(file("short.txt", "[Adblock Plus 2.0]\n")))
        assertTrue(
            FilterListStore.isUsable(
                file("header.txt", "[Adblock Plus 2.0]\n" + "!".repeat(4_100))
            )
        )
        assertTrue(
            FilterListStore.isUsable(file("rules.txt", "||ads.example^\n".repeat(400)))
        )
        assertFalse(
            FilterListStore.isUsable(file("page.txt", "<html>\n" + "||x\n".repeat(2_000)))
        )
    }
}
