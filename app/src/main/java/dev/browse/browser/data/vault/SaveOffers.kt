package dev.browse.browser.data.vault

/**
 * The save prompts still waiting for an answer, one per tab.
 *
 * The prompt belongs to the tab rather than to the document that produced it. A login almost
 * always ends in a redirect — sign in, then the site sends the next page — and the prompt used to
 * be dropped by the very navigation that proved the login worked, so it was gone before anyone
 * could read it, let alone tap Save. Filing the proposal per tab fixes that without inventing a
 * timer: the question survives every page load inside its tab, hides while another tab is on
 * screen, and is shown again when the user comes back to it.
 *
 * It is dropped when the tab closes and when the question is answered ([take] for Save or Never,
 * [forget] for a dismissal), which are the only three ways out. That is also why nothing here
 * clears on navigation: a tab's pages share one proposal because they share one login.
 */
class SaveOffers {

    private val byTab = mutableMapOf<String, SaveProposal>()

    /** The proposal filed for [tabId], or null when that tab has no open question. */
    fun of(tabId: String): SaveProposal? = byTab[tabId]

    /** Files [proposal] for [tabId], replacing an earlier one: one prompt per tab at a time. */
    fun put(tabId: String, proposal: SaveProposal) {
        byTab[tabId] = proposal
    }

    /** Answers the question for [tabId] — the caller keeps what it takes. */
    fun take(tabId: String): SaveProposal? = byTab.remove(tabId)

    /** Drops the question for [tabId] without answering it (a dismissal, or the tab closing). */
    fun forget(tabId: String) {
        byTab.remove(tabId)
    }

    fun clear() {
        byTab.clear()
    }

    /** Open questions, for tests and for the one place that turns the setting off. */
    val size: Int get() = byTab.size
}
