package dev.browse.browser.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.browse.browser.data.BrowserUi
import dev.browse.browser.data.PageState
import dev.browse.browser.data.TabRecord
import dev.browse.browser.data.TabUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

/**
 * The tab switcher as the user sees it.
 *
 * These are instrumented because the switcher is Compose running on a real Android window — the
 * list, its scaffold and its click targets only exist there. The tests pin the parts that the
 * tab model depends on being rendered: how many tabs are open, which address each one shows, and
 * that tapping a card selects that tab rather than the one above it.
 */
class TabSwitcherScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private fun tab(
        id: String,
        title: String,
        url: String?,
        desktop: Boolean = false,
    ): TabUi = TabUi(
        record = TabRecord(id = id, url = url, title = title, desktop = desktop),
        page = PageState(url = url, title = title),
    )

    @Test
    fun theSwitcherCountsEveryTabAndOpensTheOneThatIsTapped() {
        var selected: String? = null
        compose.setContent {
            TabSwitcherScreen(
                ui = BrowserUi(
                    tabs = listOf(
                        tab("a", "Example", "https://example.com/page"),
                        tab("b", "News", "https://news.example.org/world"),
                    ),
                    activeTabId = "a",
                ),
                onBack = {},
                onSelect = { selected = it },
                onClose = {},
                onNewTab = {},
                onGroupTab = {},
                onUngroupTab = {},
            )
        }

        compose.onNodeWithText("2 tabs").assertIsDisplayed()
        compose.onNodeWithText("Example").assertIsDisplayed()
        compose.onNodeWithText("News").assertIsDisplayed()
        // The supporting line is the host, not the whole URL: that is what identifies a tab.
        compose.onNodeWithText("news.example.org").assertIsDisplayed()

        compose.onNodeWithText("News").performClick()
        assertEquals("b", selected)
    }

    @Test
    fun aStartPageTabIsNamedAndDescribedAsSuch() {
        var selected: String? = null
        compose.setContent {
            TabSwitcherScreen(
                ui = BrowserUi(tabs = listOf(tab("blank", "", null)), activeTabId = "blank"),
                onBack = {},
                onSelect = { selected = it },
                onClose = {},
                onNewTab = {},
                onGroupTab = {},
                onUngroupTab = {},
            )
        }

        compose.onNodeWithText("1 tab").assertIsDisplayed()
        compose.onNodeWithText("New tab").assertIsDisplayed()
        compose.onNodeWithText("Start page").assertIsDisplayed()
        compose.onNodeWithText("New tab").performClick()
        assertEquals("blank", selected)
    }

    @Test
    fun theNewTabButtonAsksForATabWithoutSelectingOne() {
        var created = 0
        var selected: String? = null
        compose.setContent {
            TabSwitcherScreen(
                ui = BrowserUi(tabs = listOf(tab("only", "Example", "https://example.com")), activeTabId = "only"),
                onBack = {},
                onSelect = { selected = it },
                onClose = {},
                onNewTab = { created += 1 },
                onGroupTab = {},
                onUngroupTab = {},
            )
        }

        compose.onNodeWithContentDescription("New tab").performClick()
        assertEquals(1, created)
        assertNull(selected)
    }

    @Test
    fun closingATabReportsTheIdThatWasClosed() {
        var closed: String? = null
        compose.setContent {
            TabSwitcherScreen(
                ui = BrowserUi(
                    tabs = listOf(
                        tab("a", "Example", "https://example.com"),
                        tab("b", "News", "https://news.example.org"),
                    ),
                    activeTabId = "a",
                ),
                onBack = {},
                onSelect = {},
                onClose = { closed = it },
                onNewTab = {},
                onGroupTab = {},
                onUngroupTab = {},
            )
        }

        // The close button is the second trailing action on each card, addressed by its label so
        // the test does not depend on the row's internal layout order.
        compose.onAllNodesWithContentDescription("Close tab")[1].performClick()
        assertEquals("b", closed)
    }
}
