package dev.browse.browser.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.browse.browser.data.vault.Credential
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * The autofill offer bar.
 *
 * The bar is the only place a stored password can be put into a page, so what it does on each
 * tap matters: one matching login fills straight away, several ask which one, and dismissing
 * never fills anything.
 */
class FillPasswordBarTest {

    @get:Rule
    val compose = createComposeRule()

    private val alice = Credential(
        id = "1",
        title = "Example",
        username = "alice@example.com",
        password = "correct horse battery staple",
        url = "https://example.com",
    )

    private val bob = alice.copy(id = "2", username = "bob@example.com")

    @Test
    fun aSingleLoginFillsWithoutAnotherQuestion() {
        var filled: Credential? = null
        compose.setContent {
            FillPasswordBar(
                offer = FillOffer(host = "example.com", credentials = listOf(alice)),
                onFill = { filled = it },
                onDismiss = {},
            )
        }

        compose.onNodeWithText("Fill password for example.com").assertIsDisplayed()
        compose.onNodeWithText("Example · alice@example.com").assertIsDisplayed()
        compose.onNodeWithText("Fill").performClick()
        assertEquals(alice, filled)
    }

    @Test
    fun severalLoginsAskWhichOneToUse() {
        var filled: Credential? = null
        compose.setContent {
            FillPasswordBar(
                offer = FillOffer(host = "example.com", credentials = listOf(alice, bob)),
                onFill = { filled = it },
                onDismiss = {},
            )
        }

        compose.onNodeWithText("2 saved logins for example.com").assertIsDisplayed()
        // Nothing is filled until the user picks an entry from the list.
        assertNull(filled)
        compose.onNodeWithText("Choose").performClick()
        compose.onNodeWithText("bob@example.com").performClick()
        assertEquals(bob, filled)
    }

    @Test
    fun dismissingTheOfferFillsNothing() {
        var filled: Credential? = null
        var dismissed = false
        compose.setContent {
            FillPasswordBar(
                offer = FillOffer(host = "example.com", credentials = listOf(alice)),
                onFill = { filled = it },
                onDismiss = { dismissed = true },
            )
        }

        compose.onNodeWithContentDescription("Dismiss password offer").performClick()
        assertTrue(dismissed)
        assertNull(filled)
    }
}
