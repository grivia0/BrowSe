package dev.browse.browser.data.vault

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Which unlock prompt the vault gate can show.
 *
 * The decision is small but easy to get wrong in a way that matters: a gate that runs on a device
 * with no screen lock is not a gate, and a gate that needs a biometric sensor the phone does not
 * have would lock the user out of their own passwords.
 */
class VaultLockTest {

    @Test
    fun theVaultIsOpenWhenTheSettingIsOff() {
        assertEquals(VaultLock.Method.NONE, VaultLock.method(false, biometric = true, deviceSecure = true))
        assertEquals(VaultLock.Method.NONE, VaultLock.method(false, biometric = false, deviceSecure = false))
    }

    @Test
    fun aBiometricSensorOnASecuredDeviceAsksForIt() {
        assertEquals(
            VaultLock.Method.BIOMETRIC,
            VaultLock.method(true, biometric = true, deviceSecure = true),
        )
    }

    @Test
    fun aSecuredDeviceWithoutASensorFallsBackToTheScreenLock() {
        assertEquals(
            VaultLock.Method.DEVICE_CREDENTIAL,
            VaultLock.method(true, biometric = false, deviceSecure = true),
        )
    }

    @Test
    fun aDeviceWithNoScreenLockCannotBeGated() {
        assertEquals(
            VaultLock.Method.NONE,
            VaultLock.method(true, biometric = true, deviceSecure = false),
        )
        assertEquals(
            VaultLock.Method.NONE,
            VaultLock.method(true, biometric = false, deviceSecure = false),
        )
    }
}
