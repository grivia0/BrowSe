package dev.browse.browser.data.vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Where a save prompt lives while it waits for an answer.
 *
 * The bug these pin down is a timing one: a login submits, the site redirects, and the prompt used
 * to be dismissed by that redirect. So the rules are about *not* losing the question and about
 * dropping it in exactly the three places it should go — an answer, a dismissal, a closed tab.
 */
class SaveOffersTest {

    private val first = SaveProposal(
        host = "example.com",
        origin = "https://example.com",
        username = "alice@example.com",
        password = "correct horse battery staple",
        updating = false,
    )

    private val second = first.copy(username = "bob@example.com")

    @Test
    fun aProposalSurvivesThePagesItsTabLoads() {
        val offers = SaveOffers()
        offers.put("tab-1", first)
        // No navigation hook exists to disturb it: the same question is still there afterwards.
        assertEquals(first, offers.of("tab-1"))
        assertEquals(1, offers.size)
    }

    @Test
    fun eachTabKeepsItsOwnQuestion() {
        val offers = SaveOffers()
        offers.put("tab-1", first)
        offers.put("tab-2", second)
        assertEquals(second, offers.of("tab-2"))
        assertEquals(first, offers.of("tab-1"))
    }

    @Test
    fun oneTabAnsweringLeavesTheOtherAlone() {
        val offers = SaveOffers()
        offers.put("tab-1", first)
        offers.put("tab-2", second)
        assertEquals(first, offers.take("tab-1"))
        assertNull(offers.of("tab-1"))
        assertEquals(second, offers.of("tab-2"))
    }

    @Test
    fun answeringTheQuestionTakesItAway() {
        val offers = SaveOffers()
        offers.put("tab-1", first)
        assertEquals(first, offers.take("tab-1"))
        assertNull(offers.take("tab-1"))
        assertEquals(0, offers.size)
    }

    @Test
    fun dismissingDecidesNothingButStillDropsIt() {
        val offers = SaveOffers()
        offers.put("tab-1", first)
        offers.forget("tab-1")
        assertNull(offers.of("tab-1"))
    }

    @Test
    fun aSecondSubmissionInTheSameTabReplacesTheFirst() {
        val offers = SaveOffers()
        offers.put("tab-1", first)
        offers.put("tab-1", second)
        assertEquals(second, offers.of("tab-1"))
        assertEquals(1, offers.size)
    }

    @Test
    fun closingTheTabForgetsOnlyThatTabsQuestion() {
        val offers = SaveOffers()
        offers.put("tab-1", first)
        offers.put("tab-2", second)
        offers.forget("tab-2")
        assertEquals(first, offers.of("tab-1"))
        assertEquals(1, offers.size)
    }

    @Test
    fun turningThePromptOffClearsEverything() {
        val offers = SaveOffers()
        offers.put("tab-1", first)
        offers.put("tab-2", second)
        offers.clear()
        assertEquals(0, offers.size)
        assertNull(offers.of("tab-1"))
    }
}
