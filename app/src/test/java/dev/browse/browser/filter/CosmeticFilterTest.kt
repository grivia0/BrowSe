package dev.browse.browser.filter

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** Element hiding and a smoke test against the real bundled EasyList. */
class CosmeticFilterTest {

    private fun engine(vararg rules: String): FilterEngine =
        FilterEngine.build(listOf(FilterParser().parseAll(rules.asSequence())))

    @Test
    fun genericSelectorAppliesEverywhereExceptItsExceptions() {
        val engine = engine(
            "##.ad-banner",
            "example.com##.sponsored",
            "example.com#@#.ad-banner",
        )
        val onExample = engine.cosmeticCss("https://www.example.com/page")
        assertTrue(onExample.contains(".sponsored"))
        assertFalse(onExample.contains(".ad-banner"))

        val elsewhere = engine.cosmeticCss("https://news.test/page")
        assertTrue(elsewhere.contains(".ad-banner"))
        assertFalse(elsewhere.contains(".sponsored"))
    }

    @Test
    fun negatedDomainSelectorSkipsTheListedSite() {
        val engine = engine("~example.com##.cookie-wall")
        assertFalse(engine.cosmeticCss("https://example.com/").contains(".cookie-wall"))
        assertTrue(engine.cosmeticCss("https://other.test/").contains(".cookie-wall"))
    }

    @Test
    fun genericExceptionRemovesSelectorGlobally() {
        val engine = engine("##.ad-slot", "#@#.ad-slot")
        assertFalse(engine.cosmeticCss("https://anything.test/").contains(".ad-slot"))
    }

    @Test
    fun scriptletsAndProceduralFiltersAreSkipped() {
        val engine = engine(
            "example.com##+js(abort-on-property-read, ads)",
            "example.com##div:has-text(Sponsored)",
            "example.com##.keep-me",
        )
        val css = engine.cosmeticCss("https://example.com/")
        assertTrue(css.contains(".keep-me"))
        assertFalse(css.contains("abort-on-property-read"))
        assertFalse(css.contains("has-text"))
    }

    @Test
    fun realEasyListParsesAndBlocksKnownAds() {
        val file = File("src/main/assets/filters/easylist.txt")
        assumeTrue("EasyList asset not present, skipping smoke test", file.exists())

        val started = System.currentTimeMillis()
        val lines = file.readLines()
        val engine = FilterEngine.build(listOf(FilterParser().parseAll(lines.asSequence())))
        val elapsed = System.currentTimeMillis() - started

        println(
            "EasyList: ${engine.networkRuleCount} network rules, " +
                "${engine.cosmeticSelectorCount} cosmetic rules in ${elapsed}ms"
        )
        assertTrue("expected a large rule set", engine.networkRuleCount > 40_000)

        val page = "https://www.example.com/"
        assertTrue(
            engine.shouldBlock("https://securepubads.g.doubleclick.net/tag/js/gpt.js", page, false)
        )
        assertTrue(engine.shouldBlock("https://pagead2.googlesyndication.com/pagead/js/adsbygoogle.js", page, false))
        assertFalse(engine.shouldBlock("https://www.example.com/style.css", page, false))
        assertFalse(engine.shouldBlock("https://www.example.com/app.js", page, false))
    }

    @Test
    fun realEasyPrivacyBlocksTrackersAndAllowsThePageItself() {
        val file = File("src/main/assets/filters/easyprivacy.txt")
        assumeTrue("EasyPrivacy asset not present, skipping smoke test", file.exists())

        val lines = file.readLines()
        val engine = FilterEngine.build(listOf(FilterParser().parseAll(lines.asSequence())))
        val page = "https://www.example.com/"
        assertTrue(engine.shouldBlock("https://www.google-analytics.com/analytics.js", page, false))
        assertTrue(engine.shouldBlock("https://connect.facebook.net/en_US/fbevents.js", page, false))
        assertFalse(engine.shouldBlock("https://www.example.com/", page, true))
        assertFalse(engine.shouldBlock("https://www.example.com/robots.txt", page, false))
    }
}
