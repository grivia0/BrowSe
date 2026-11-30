package dev.browse.browser.web

import dev.browse.browser.data.AppSettings
import dev.browse.browser.data.FingerprintMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The spoofed identity must be self-consistent: the UA, client hints and JS spec all
 * describe the same device, and the same seed must always resolve to the same identity.
 */
class FingerprintProfileTest {

    @Test
    fun offModeHasNoProfile() {
        assertNull(FingerprintProfiles.resolve(AppSettings()))
    }

    @Test
    fun randomModeIsStableForTheSameSeed() {
        val settings = AppSettings(
            fingerprintMode = FingerprintMode.RANDOM,
            fingerprintSeed = 424242L,
        )
        val first = FingerprintProfiles.resolve(settings)
        val second = FingerprintProfiles.resolve(settings)
        assertEquals(first, second)
        assertEquals(first!!.userAgent, second!!.userAgent)
    }

    @Test
    fun customModeWrapsTheDeviceIndex() {
        val size = FingerprintProfiles.devices.size
        val settings = AppSettings(
            fingerprintMode = FingerprintMode.CUSTOM,
            fingerprintDeviceIndex = size + 2,
        )
        val profile = FingerprintProfiles.resolve(settings)
        assertEquals(FingerprintProfiles.devices[2].name, profile!!.device.name)
        assertEquals(
            FingerprintProfiles.deviceName(2),
            FingerprintProfiles.deviceName(size + 2),
        )
    }

    @Test
    fun jsSpecMatchesTheUserAgentAndSpoofFlags() {
        val settings = AppSettings(
            fingerprintMode = FingerprintMode.CUSTOM,
            fingerprintDeviceIndex = 3,
            spoofCanvas = false,
            spoofAudio = true,
            spoofWebgl = false,
            spoofScreen = true,
        )
        val profile = FingerprintProfiles.resolve(settings)!!
        val spec = profile.jsSpec(settings)

        assertEquals(profile.userAgent, spec.getString("userAgent"))
        assertTrue(spec.getString("userAgent").contains(profile.device.model))
        assertEquals(profile.fullVersion, spec.getString("uaFullVersion"))
        assertEquals("Android", spec.getString("uaPlatform"))
        assertEquals(profile.device.platformVersion, spec.getString("uaPlatformVersion"))
        assertEquals(profile.device.cssWidth, spec.getInt("cssWidth"))
        assertTrue(spec.getDouble("dpr") > 0.0)
        assertEquals(3, spec.getJSONArray("uaBrands").length())

        assertFalse(spec.getBoolean("spoofCanvas"))
        assertTrue(spec.getBoolean("spoofAudio"))
        assertFalse(spec.getBoolean("spoofWebgl"))
        assertTrue(spec.getBoolean("spoofScreen"))
    }

    @Test
    fun differentSeedsGiveDifferentNoise() {
        val first = FingerprintProfiles.resolve(
            AppSettings(fingerprintMode = FingerprintMode.RANDOM, fingerprintSeed = 1L)
        )!!
        val second = FingerprintProfiles.resolve(
            AppSettings(fingerprintMode = FingerprintMode.RANDOM, fingerprintSeed = 2L)
        )!!
        assertNotEquals(first.canvasShift, second.canvasShift, 0.0)
    }

    /**
     * Regression: building the client hints used to throw
     * `IllegalStateException: Brand name, major version and full version should not be
     * blank.` because the brand entries only carried a major version. Every WebView
     * creation with spoofing enabled crashed, i.e. every search.
     */
    @Test
    fun everyProfileBuildsValidClientHints() {
        FingerprintProfiles.devices.forEach { device ->
            val profile = FingerprintProfile(device, canvasShift = 0.0, audioShift = 0.0)
            val metadata = profile.userAgentMetadata()

            assertEquals(profile.fullVersion, metadata.fullVersion)
            assertEquals("Android", metadata.platform)
            assertTrue(metadata.isMobile)
            assertEquals(3, metadata.brandVersionList.size)

            metadata.brandVersionList.forEach { brand ->
                assertTrue(brand.brand.isNotBlank())
                assertTrue(brand.majorVersion.isNotBlank())
                assertTrue(brand.fullVersion.isNotBlank())
                assertTrue(brand.fullVersion.startsWith(brand.majorVersion))
            }

            val chrome = metadata.brandVersionList.single { it.brand == "Google Chrome" }
            assertEquals(device.majorVersion, chrome.majorVersion)
            assertEquals(device.chrome, chrome.fullVersion)
            assertTrue(profile.userAgent.contains("Chrome/${device.chrome}"))
        }
    }

    @Test
    fun desktopIdentityBuildsValidClientHints() {
        val metadata = DesktopUa.metadata()

        assertFalse(metadata.isMobile)
        assertEquals(DesktopUa.FULL_VERSION, metadata.fullVersion)
        assertEquals("Linux", metadata.platform)
        assertEquals(3, metadata.brandVersionList.size)
        metadata.brandVersionList.forEach { brand ->
            assertTrue(brand.majorVersion.isNotBlank())
            assertTrue(brand.fullVersion.startsWith(brand.majorVersion))
        }
        assertTrue(DesktopUa.USER_AGENT.contains("Chrome/${DesktopUa.FULL_VERSION}"))
    }

    @Test
    fun jsSpecCarriesTheMajorAndFullVersionOfEveryBrand() {
        val settings = AppSettings(
            fingerprintMode = FingerprintMode.CUSTOM,
            fingerprintDeviceIndex = 0,
        )
        val profile = FingerprintProfiles.resolve(settings)!!
        val brands = profile.jsSpec(settings).getJSONArray("uaBrands")

        assertEquals(profile.brands.size, brands.length())
        profile.brands.forEachIndexed { index, brand ->
            val entry = brands.getJSONObject(index)
            assertEquals(brand.brand, entry.getString("brand"))
            assertEquals(brand.majorVersion, entry.getString("version"))
            assertEquals(brand.fullVersion, entry.getString("fullVersion"))
        }
    }
}
