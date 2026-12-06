package dev.browse.browser.data.vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * When BrowSe offers to keep a submitted login.
 *
 * The prompt is the only path by which a page's own values reach the vault, so every rule that can
 * stop it is pinned here: the opt-in, the https requirement, the duplicate check that keeps a
 * fill-then-submit from asking on every sign-in, and the per-host "never".
 */
class SaveProposalTest {

    private val saved = Credential(
        id = "1",
        title = "Example",
        username = "alice@example.com",
        password = "old-secret",
        url = "https://example.com",
    )

    private fun decide(
        pageUrl: String? = "https://example.com/login",
        username: String? = "alice@example.com",
        password: String? = "new-secret",
        enabled: Boolean = true,
        existing: List<Credential> = emptyList(),
        declined: Set<String> = emptySet(),
    ) = SaveProposalRules.decide(pageUrl, username, password, enabled, existing, declined)

    @Test
    fun aNewLoginOnAnHttpsPageIsOffered() {
        val proposal = decide() ?: error("expected an offer")
        assertEquals("example.com", proposal.host)
        assertEquals("https://example.com", proposal.origin)
        assertEquals("alice@example.com", proposal.username)
        assertEquals("new-secret", proposal.password)
        assertFalse(proposal.updating)
    }

    @Test
    fun nothingIsOfferedWhileTheSettingIsOff() {
        assertNull(decide(enabled = false))
    }

    @Test
    fun aSubmissionWithoutAPasswordIsNotALogin() {
        assertNull(decide(password = ""))
        assertNull(decide(password = null))
        assertNull(decide(password = "   "))
    }

    @Test
    fun aCleartextPageIsNeverOffered() {
        // Keeping a password typed into a page in the clear would make BrowSe the place it leaked
        // from; the bar only ever appears on https.
        assertNull(decide(pageUrl = "http://example.com/login"))
    }

    @Test
    fun pagesThatAreNotOnTheWebAreIgnored() {
        assertNull(decide(pageUrl = null))
        assertNull(decide(pageUrl = "about:blank"))
        assertNull(decide(pageUrl = "data:text/html,<form>"))
    }

    @Test
    fun aLoginTheVaultAlreadyHasWithThatPasswordIsNotOfferedAgain() {
        assertNull(decide(password = "old-secret", existing = listOf(saved)))
    }

    @Test
    fun aChangedPasswordOffersToReplaceTheStoredOne() {
        val proposal = decide(password = "new-secret", existing = listOf(saved))
        assertNotNull(proposal)
        assertTrue(proposal!!.updating)
    }

    @Test
    fun aSecondUsernameOnTheSameSiteIsANewLogin() {
        val proposal = decide(username = "bob@example.com", existing = listOf(saved))
        assertNotNull(proposal)
        assertFalse(proposal!!.updating)
    }

    @Test
    fun aHostTheUserSaidNeverToIsNotAskedAbout() {
        assertNull(decide(declined = setOf("example.com")))
        // The entry is per host, so another site still gets the question.
        assertNotNull(decide(pageUrl = "https://other.test/login", declined = setOf("example.com")))
    }

    @Test
    fun aPasswordOnlyLoginIsStillWorthOffering() {
        val proposal = decide(username = "", password = "only-secret")
        assertNotNull(proposal)
        assertEquals("", proposal!!.username)
    }

    @Test
    fun anotherSitesCredentialDoesNotCountAsAlreadySaved() {
        val elsewhere = saved.copy(id = "2", password = "new-secret", url = "https://other.test")
        val proposal = decide(password = "new-secret", existing = listOf(elsewhere))
        assertNotNull(proposal)
        assertFalse(proposal!!.updating)
    }
}
