package dev.browse.browser.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.browse.browser.data.vault.SaveProposal
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * The save-password prompt.
 *
 * Every outcome is a user decision about a secret, so each button has to do exactly one thing:
 * Save hands the pair over, Never remembers the site and hands nothing over, and dismissing
 * decides nothing at all.
 */
class SavePasswordBarTest {

    @get:Rule
    val compose = createComposeRule()

    private val proposal = SaveProposal(
        host = "example.com",
        origin = "https://example.com",
        username = "alice@example.com",
        password = "correct horse battery staple",
        updating = false,
    )

    @Test
    fun theBarNamesTheSiteAndTheUsername() {
        compose.setContent {
            SavePasswordBar(proposal = proposal, onSave = {}, onNever = {}, onDismiss = {})
        }

        compose.onNodeWithText("Save password for example.com?").assertIsDisplayed()
        compose.onNodeWithText("alice@example.com").assertIsDisplayed()
    }

    @Test
    fun savingKeepsTheLogin() {
        var saved = false
        compose.setContent {
            SavePasswordBar(
                proposal = proposal,
                onSave = { saved = true },
                onNever = {},
                onDismiss = {},
            )
        }

        compose.onNodeWithText("Save").performClick()
        assertTrue(saved)
    }

    @Test
    fun neverIsASeparateAnswer() {
        var never = false
        var saved = false
        compose.setContent {
            SavePasswordBar(
                proposal = proposal,
                onSave = { saved = true },
                onNever = { never = true },
                onDismiss = {},
            )
        }

        compose.onNodeWithText("Never").performClick()
        assertTrue(never)
        assertTrue("never must not also save", !saved)
    }

    @Test
    fun anUpdateSaysThatItReplacesTheStoredPassword() {
        compose.setContent {
            SavePasswordBar(
                proposal = proposal.copy(updating = true),
                onSave = {},
                onNever = {},
                onDismiss = {},
            )
        }

        compose.onNodeWithText("alice@example.com · replaces the saved password")
            .assertIsDisplayed()
    }

    @Test
    fun dismissingDecidesNothing() {
        var saved = false
        var never = false
        var dismissed = false
        compose.setContent {
            SavePasswordBar(
                proposal = proposal,
                onSave = { saved = true },
                onNever = { never = true },
                onDismiss = { dismissed = true },
            )
        }

        compose.onNodeWithContentDescription("Dismiss password prompt").performClick()
        assertTrue(dismissed)
        assertTrue(!saved && !never)
    }
}
