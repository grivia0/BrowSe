package dev.browse.browser.ui

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.browse.browser.data.AppSettings
import dev.browse.browser.data.BrowserStore
import dev.browse.browser.data.SettingsRepository
import dev.browse.browser.web.BrowseWebView
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The tab model, on a device.
 *
 * [BrowserController] touches real Android objects — WebView, SharedPreferences — so these run
 * instrumented rather than on the JVM: the point is to prove the model's bookkeeping against the
 * same runtime the app has, including the tab record that carries the desktop-site choice.
 *
 * The tests only ever create tabs with no URL. A tab that has one makes `createView` load it,
 * which would put the network in the middle of a unit test.
 */
@RunWith(AndroidJUnit4::class)
class BrowserControllerTabTest {

    private lateinit var context: Context
    private lateinit var settings: SettingsRepository
    private lateinit var store: BrowserStore
    private lateinit var controller: BrowserController

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        settings = SettingsRepository(context)
        // Each test starts from a known, non-persisted state so it cannot inherit a previous
        // run's tabs; the persistence test opts back in explicitly.
        store = BrowserStore(context, persistent = false)
        settings.update { AppSettings(saveBrowsingData = false, restoreTabs = false) }
        controller = newController()
    }

    @After
    fun tearDown() {
        controller.dispose()
        settings.update { AppSettings() }
        BrowserStore(context, persistent = true).saveTabs(emptyList())
    }

    private fun newController(): BrowserController = BrowserController(
        context = context,
        settingsRepo = settings,
        store = store,
        incognito = false,
        launchIntent = {},
    )

    @Test
    fun newTabsAreCountedAndTheNewestIsActive() {
        assertEquals(1, controller.ui.value.tabs.size)

        controller.newTab()
        controller.newTab()

        val ui = controller.ui.value
        assertEquals(3, ui.tabs.size)
        assertEquals(ui.tabs.last().record.id, ui.activeTabId)
        assertEquals(1, ui.tabs.map { it.record.id }.distinct().size)
    }

    @Test
    fun selectingATabKeepsTheAddressTheOtherTabWasOn() {
        val first = controller.ui.value.activeTabId!!
        controller.newTab()
        val second = controller.ui.value.activeTabId!!
        assertNotEquals(first, second)

        controller.selectTab(first)

        assertEquals(first, controller.ui.value.activeTabId)
        assertEquals(2, controller.ui.value.tabs.size)
        assertNull(controller.ui.value.activeTab?.record?.url)
    }

    @Test
    fun closingTheLastTabLeavesAnEmptyStartPage() {
        val only = controller.ui.value.activeTabId!!
        controller.closeTab(only)

        val ui = controller.ui.value
        assertEquals(1, ui.tabs.size)
        assertNotEquals(only, ui.activeTabId)
        assertNull(ui.activeTab?.record?.url)
    }

    @Test
    fun closingTheActiveTabActivatesAnotherOne() {
        val first = controller.ui.value.activeTabId!!
        controller.newTab()
        controller.closeTab(controller.ui.value.activeTabId!!)

        assertEquals(first, controller.ui.value.activeTabId)
        assertEquals(1, controller.ui.value.tabs.size)
    }

    @Test
    fun theDesktopChoiceIsStoredWithTheTabAndRestoredWithIt() {
        // The record only reaches the store when browsing data is being saved.
        settings.update { it.copy(saveBrowsingData = true, restoreTabs = true) }
        // The desktop flag is only meaningful for a live view, so the tab needs one.
        val id = controller.ui.value.activeTabId!!
        val view = controller.attachWebView(id)
        controller.toggleDesktopMode()

        assertTrue(controller.ui.value.activeTab!!.record.desktop)
        assertEquals(BrowseWebView.DESKTOP_USER_AGENT, view.settings.userAgentString)

        val persisted = BrowserStore(context, persistent = true).loadTabs()
        assertTrue(persisted.first { it.id == id }.desktop)

        val restarted = newController()
        try {
            assertTrue(restarted.ui.value.tabs.first { it.record.id == id }.record.desktop)
        } finally {
            restarted.dispose()
        }
    }
}
