package dev.browse.browser.filter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Behaviour of the compiled matcher, one ABP feature at a time.
 *
 * These run on the JVM (no Android classes in the `filter` package), so `./gradlew test`
 * covers the engine without a device.
 */
class FilterEngineTest {

    private val page = "https://example.com/article"

    private fun engine(vararg rules: String): FilterEngine {
        val parser = FilterParser()
        return FilterEngine.build(listOf(parser.parseAll(rules.asSequence())))
    }

    @Test
    fun hostnameAnchorBlocksHostAndSubdomainsOnly() {
        val engine = engine("||doubleclick.net^")
        assertTrue(engine.shouldBlock("https://ad.doubleclick.net/pixel.gif", page, false))
        assertTrue(engine.shouldBlock("https://doubleclick.net/x.js", page, false))
        assertFalse(engine.shouldBlock("https://example.com/pixel.gif", page, false))
    }

    @Test
    fun hostnameAnchorDoesNotLeakIntoLookalikeHosts() {
        val engine = engine("||example.com^")
        assertFalse(engine.shouldBlock("https://example.com.evil.net/x", page, false))
        assertFalse(engine.shouldBlock("https://notexample.com/x", page, false))
        assertTrue(engine.shouldBlock("https://example.com/x", page, false))
    }

    @Test
    fun exceptionRuleBeatsPlainBlockAndIsScopedToItsType() {
        val engine = engine("||example.com/app.js", "@@||example.com/app.js\$script")
        assertFalse(engine.shouldBlock("https://example.com/app.js", page, false))
        // Requested as an image, the $script exception no longer applies.
        assertTrue(
            engine.shouldBlock("https://example.com/app.js", page, false, accept = "image/png")
        )
    }

    @Test
    fun thirdPartyOptionOnlyBlocksCrossSiteRequests() {
        val engine = engine("||tracker.io^\$third-party")
        assertTrue(engine.shouldBlock("https://tracker.io/beacon", page, false))
        assertFalse(
            engine.shouldBlock("https://tracker.io/beacon", "https://www.tracker.io/", false)
        )
    }

    @Test
    fun domainOptionScopesRuleToTheListedSites() {
        val engine = engine("||cdn.net/pixel^\$domain=example.com|other.org")
        assertTrue(engine.shouldBlock("https://cdn.net/pixel?id=1", page, false))
        assertTrue(
            engine.shouldBlock("https://cdn.net/pixel?id=1", "https://other.org/x", false)
        )
        assertFalse(
            engine.shouldBlock("https://cdn.net/pixel?id=1", "https://third.com/x", false)
        )
    }

    @Test
    fun negatedDomainOptionExcludesSites() {
        val engine = engine("||cdn.net/pixel^\$domain=~example.com")
        assertFalse(engine.shouldBlock("https://cdn.net/pixel", page, false))
        assertTrue(engine.shouldBlock("https://cdn.net/pixel", "https://other.org/", false))
    }

    @Test
    fun imageOptionUsesInferredResourceType() {
        val engine = engine("||pics.net^\$image")
        assertTrue(engine.shouldBlock("https://pics.net/banner.gif", page, false))
        assertFalse(engine.shouldBlock("https://pics.net/app.js", page, false))
    }

    @Test
    fun negatedTypeOptionBlocksEverythingElse() {
        val engine = engine("||cdn.net^\$~script")
        assertTrue(engine.shouldBlock("https://cdn.net/a.png", page, false))
        assertFalse(engine.shouldBlock("https://cdn.net/a.js", page, false))
    }

    @Test
    fun importantBeatsAnException() {
        val engine = engine("||ads.net^\$important", "@@||ads.net^")
        assertTrue(engine.shouldBlock("https://ads.net/banner", page, false))
    }

    @Test
    fun documentOptionOnlyAppliesToTheMainFrame() {
        val engine = engine("||ads.net^\$document")
        assertTrue(engine.shouldBlock("https://ads.net/landing", page, true))
        assertFalse(engine.shouldBlock("https://ads.net/landing", page, false))
    }

    @Test
    fun leftAnchorRequiresTheExactSchemeAndHostPrefix() {
        val engine = engine("|https://secure.net/")
        assertTrue(engine.shouldBlock("https://secure.net/pixel", page, false))
        assertFalse(engine.shouldBlock("http://secure.net/pixel", page, false))
        assertFalse(engine.shouldBlock("https://cdn.secure.net/pixel", page, false))
    }

    @Test
    fun endAnchorRequiresTheUrlToStopThere() {
        val engine = engine("|https://example.com/ad.js|")
        assertTrue(engine.shouldBlock("https://example.com/ad.js", page, false))
        assertFalse(engine.shouldBlock("https://example.com/ad.js?v=2", page, false))
    }

    @Test
    fun wildcardAndSeparatorMatchLikeAbp() {
        val engine = engine("||ad*server.net^*/banner^*")
        assertTrue(engine.shouldBlock("https://adx.server.net/img/banner/1.gif", page, false))
        assertFalse(engine.shouldBlock("https://ads.server.net/img/logo/1.gif", page, false))
    }

    @Test
    fun regexRuleMatchesAndSurvivesBadRegexes() {
        assertTrue(engine("""/banner\d+/""").shouldBlock("https://x.net/banner42.png", page, false))
        assertEquals(0, engine("/(unclosed/").networkRuleCount)
    }

    @Test
    fun unsupportedOptionsDropTheWholeRule() {
        assertEquals(0, engine("||ads.net^\$redirect=noopjs").networkRuleCount)
        assertEquals(0, engine("||ads.net^\$removeparam=utm_source").networkRuleCount)
        assertEquals(1, engine("||ads.net^\$generichide").networkRuleCount)
    }

    @Test
    fun commentsAndMalformedLinesAreIgnored() {
        val engine = engine("! comment", "[Adblock Plus 2.0]", "||ads.net^")
        assertEquals(1, engine.networkRuleCount)
    }

    @Test
    fun tokenIndexFindsRulesInTheQueryStringToo() {
        val engine = engine("/pagead/conversion.js")
        assertTrue(
            engine.shouldBlock("https://t.net/p?u=/pagead/conversion.js", page, false)
        )
        assertFalse(engine.shouldBlock("https://t.net/p?u=conversion.js", page, false))
    }
}
