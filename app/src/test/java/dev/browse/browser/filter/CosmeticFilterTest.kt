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
    fun generichideKeepsGenericSelectorsOffTheSiteThatAsksForIt() {
        val engine = engine(
            "##.ad-slot",
            "example.com##.sponsored",
            "@@||www.example.com^\$generichide",
        )
        val onExample = engine.cosmeticCss("https://www.example.com/watch")
        assertFalse("generic rules must not apply here", onExample.contains(".ad-slot"))
        assertTrue("the site's own rules still apply", onExample.contains(".sponsored"))

        assertTrue(engine.cosmeticCss("https://elsewhere.test/").contains(".ad-slot"))
    }

    @Test
    fun elemhideTurnsElementHidingOffEntirely() {
        val engine = engine("##.ad-slot", "example.com##.sponsored", "@@||example.com^\$elemhide")
        assertTrue(engine.cosmeticCss("https://example.com/").isEmpty())
        assertTrue(engine.cosmeticCss("https://other.test/").contains(".ad-slot"))
    }

    @Test
    fun specifichideKeepsOnlyTheSitesOwnRulesOff() {
        val engine = engine(
            "##.ad-slot",
            "example.com##.sponsored",
            "@@||example.com^\$specifichide",
        )
        val css = engine.cosmeticCss("https://example.com/")
        assertTrue(css.contains(".ad-slot"))
        assertFalse(css.contains(".sponsored"))
    }

    @Test
    fun aDomainScopedElementHidingExceptionIsHonoured() {
        val engine = engine(
            "##.ad-slot",
            "@@*\$generichide,domain=example.com|other.test",
        )
        assertFalse(engine.cosmeticCss("https://example.com/").contains(".ad-slot"))
        assertFalse(engine.cosmeticCss("https://other.test/").contains(".ad-slot"))
        assertTrue(engine.cosmeticCss("https://third.test/").contains(".ad-slot"))
    }

    @Test
    fun theBundledEasyListTurnsGenericHidingOffOnYouTube() {
        val file = File("src/main/assets/filters/easylist.txt")
        assumeTrue("EasyList asset not present, skipping smoke test", file.exists())

        val engine = FilterEngine.build(listOf(FilterParser().parseAll(file.readLines().asSequence())))
        // EasyList ships `@@||www.youtube.com^$generichide`, and honouring it is what keeps
        // YouTube's own menus from being hidden by a generic `.something` rule.
        val youtube = engine.cosmeticCss("https://www.youtube.com/watch?v=abc")
        val elsewhere = engine.cosmeticCss("https://news.test/article")
        assertTrue("expected the generic set everywhere else", elsewhere.length > 100_000)
        assertTrue(
            "YouTube should be down to its own rules, was ${youtube.length} bytes",
            youtube.length < elsewhere.length / 5,
        )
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
