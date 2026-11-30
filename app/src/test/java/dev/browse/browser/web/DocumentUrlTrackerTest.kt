package dev.browse.browser.web

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * `shouldInterceptRequest` runs on a WebView worker thread where calling any WebView method
 * crashes the app, so the document URL reaches the ad blocker through this tracker instead.
 */
class DocumentUrlTrackerTest {

    @Test
    fun startsEmptySoTheFirstRequestHasNoDocumentYet() {
        assertNull(DocumentUrlTracker().current())
    }

    @Test
    fun remembersTheLastHttpDocument() {
        val tracker = DocumentUrlTracker()
        tracker.track("https://example.com/article")
        assertEquals("https://example.com/article", tracker.current())
        tracker.track("http://news.example.org/")
        assertEquals("http://news.example.org/", tracker.current())
    }

    @Test
    fun dropsNonHttpDocuments() {
        val tracker = DocumentUrlTracker()
        tracker.track("https://example.com/")
        tracker.track("about:blank")
        assertNull(tracker.current())
    }

    @Test
    fun ignoresUnknownUrls() {
        val tracker = DocumentUrlTracker()
        tracker.track("https://example.com/")
        tracker.track(null)
        assertNull(tracker.current())
    }
}
