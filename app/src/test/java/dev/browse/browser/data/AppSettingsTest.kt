package dev.browse.browser.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The one derived flag that decides whether a fill also signs in.
 *
 * Both switches are needed, and the interesting case is the second one: a user who turned
 * "sign in after filling" on and later turned filling itself off must not leave the press armed
 * for the next fill that never happens.
 */
class AppSettingsTest {

    @Test
    fun thePressIsOffByDefault() {
        assertFalse(AppSettings().signInAfterFill)
        assertFalse(AppSettings(autofillPasswords = true).signInAfterFill)
    }

    @Test
    fun bothSwitchesTurnAFillIntoASignIn() {
        assertTrue(AppSettings(autofillPasswords = true, autofillSubmit = true).signInAfterFill)
    }

    @Test
    fun thePressAloneFillsNothingAndSoDoesNothing() {
        assertFalse(AppSettings(autofillPasswords = false, autofillSubmit = true).signInAfterFill)
    }
}
