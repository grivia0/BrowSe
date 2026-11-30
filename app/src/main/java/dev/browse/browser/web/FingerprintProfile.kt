package dev.browse.browser.web

import android.annotation.SuppressLint
import androidx.webkit.UserAgentMetadata
import dev.browse.browser.data.AppSettings
import dev.browse.browser.data.FingerprintMode
import org.json.JSONArray
import org.json.JSONObject
import kotlin.random.Random

/** The GREASE entry every Chromium build sends first; its versions are fixed by the spec. */
private const val GREASE_BRAND = "Not?A_Brand"
private const val GREASE_MAJOR = "24"
private const val GREASE_FULL = "24.0.0.0"

/**
 * One entry of the `Sec-CH-UA` brand list.
 *
 * `UserAgentMetadata.BrandVersion.build()` rejects an entry whose brand, major version or
 * full version is blank, and Chrome sends the major version in
 * `navigator.userAgentData.brands` but the full version in `fullVersionList` — so both
 * versions are part of the identity.
 */
data class UaBrand(
    val brand: String,
    val majorVersion: String,
    val fullVersion: String,
)

/**
 * One spoofable device profile.
 *
 * The UA string, client hints, `screen.*`, `devicePixelRatio` and the WebGL strings are
 * taken from the same model, so a page cannot spot the disguise by comparing them.
 */
data class FingerprintDevice(
    val name: String,
    val model: String,
    val android: String,
    val chrome: String,
    val dpr: Double,
    val cssWidth: Int,
    val cssHeight: Int,
    val hardwareConcurrency: Int = 8,
    val deviceMemory: Int = 8,
    val webglVendor: String = "Qualcomm",
    val webglRenderer: String,
) {
    val platformVersion: String get() = "$android.0.0"

    val majorVersion: String get() = chrome.substringBefore('.')

    fun userAgent(): String =
        "Mozilla/5.0 (Linux; Android $android; $model) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/$chrome Mobile Safari/537.36"
}

/**
 * A resolved identity: the device plus the two per-seed noise values.
 *
 * Everything here is derived from the persisted seed, so the identity survives restarts
 * and stays identical between the HTTP headers and the injected JS spec.
 */
data class FingerprintProfile(
    val device: FingerprintDevice,
    val canvasShift: Double,
    val audioShift: Double,
) {
    val userAgent: String get() = device.userAgent()
    val fullVersion: String get() = device.chrome

    /** Brands exactly as Chrome reports them: a grease entry plus two real ones. */
    val brands: List<UaBrand> get() = listOf(
        UaBrand(GREASE_BRAND, GREASE_MAJOR, GREASE_FULL),
        UaBrand("Chromium", device.majorVersion, device.chrome),
        UaBrand("Google Chrome", device.majorVersion, device.chrome),
    )

    /**
     * The `Sec-CH-UA` metadata handed to WebView.
     *
     * @param includeFormFactors must only be true when WebView advertises the
     *   `USER_AGENT_METADATA_FORM_FACTORS` feature; the setter throws on older builds. The
     *   flag keeps this function free of WebView calls so it stays unit-testable;
     *   `BrowseWebView.applyUserAgentMetadata` performs the feature check.
     */
    @SuppressLint("RequiresFeature")
    fun userAgentMetadata(includeFormFactors: Boolean = false): UserAgentMetadata {
        val builder = UserAgentMetadata.Builder()
            .setBrandVersionList(brands.toBrandVersions())
            .setFullVersion(fullVersion)
            .setPlatform("Android")
            .setPlatformVersion(device.platformVersion)
            .setArchitecture("arm")
            .setModel(device.model)
            .setMobile(true)
            .setBitness(64)
        if (includeFormFactors) {
            builder.setFormFactors(listOf(UserAgentMetadata.FORM_FACTOR_MOBILE))
        }
        return builder.build()
    }
}

/**
 * Maps [UaBrand] entries to the WebKit type.
 *
 * Every brand gets all three fields: `BrandVersion.Builder.build()` throws
 * `IllegalStateException` when any of them is missing, which used to kill the WebView on
 * the first navigation.
 */
fun List<UaBrand>.toBrandVersions(): List<UserAgentMetadata.BrandVersion> = map { entry ->
    UserAgentMetadata.BrandVersion.Builder()
        .setBrand(entry.brand)
        .setMajorVersion(entry.majorVersion)
        .setFullVersion(entry.fullVersion)
        .build()
}

/** The Chrome desktop identity served by "Request desktop site". */
object DesktopUa {
    const val MAJOR_VERSION = "131"
    const val FULL_VERSION = "131.0.0.0"
    const val USER_AGENT =
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/$FULL_VERSION Safari/537.36"

    val brands: List<UaBrand> = listOf(
        UaBrand(GREASE_BRAND, GREASE_MAJOR, GREASE_FULL),
        UaBrand("Chromium", MAJOR_VERSION, FULL_VERSION),
        UaBrand("Google Chrome", MAJOR_VERSION, FULL_VERSION),
    )

    /** Desktop client hints; see [FingerprintProfile.userAgentMetadata] for the flag. */
    @SuppressLint("RequiresFeature")
    fun metadata(includeFormFactors: Boolean = false): UserAgentMetadata {
        val builder = UserAgentMetadata.Builder()
            .setBrandVersionList(brands.toBrandVersions())
            .setFullVersion(FULL_VERSION)
            .setPlatform("Linux")
            .setPlatformVersion("")
            .setArchitecture("x86")
            .setModel("")
            .setMobile(false)
            .setBitness(64)
        if (includeFormFactors) {
            builder.setFormFactors(listOf(UserAgentMetadata.FORM_FACTOR_DESKTOP))
        }
        return builder.build()
    }
}

/** The `spec` object consumed by `assets/fingerprint.js`. */
fun FingerprintProfile.jsSpec(settings: AppSettings): JSONObject = JSONObject().apply {
    put("userAgent", userAgent)
    put(
        "uaBrands",
        JSONArray().apply {
            brands.forEach { brand ->
                put(
                    JSONObject()
                        .put("brand", brand.brand)
                        .put("version", brand.majorVersion)
                        .put("fullVersion", brand.fullVersion)
                )
            }
        },
    )
    put("uaFullVersion", fullVersion)
    put("uaMobile", true)
    put("uaModel", device.model)
    put("uaPlatform", "Android")
    put("uaPlatformVersion", device.platformVersion)
    put("platform", "Linux armv8l")
    put("hardwareConcurrency", device.hardwareConcurrency)
    put("deviceMemory", device.deviceMemory)
    put("maxTouchPoints", 5)
    put("dpr", device.dpr)
    put("colorDepth", 24)
    put("cssWidth", device.cssWidth)
    put("cssHeight", device.cssHeight)
    put("availWidth", device.cssWidth)
    put("availHeight", device.cssHeight - 56)
    put("webglVendor", device.webglVendor)
    put("webglRenderer", device.webglRenderer)
    put("canvasShift", canvasShift)
    put("audioShift", audioShift)
    put("spoofScreen", settings.spoofScreen)
    put("spoofWebgl", settings.spoofWebgl)
    put("spoofCanvas", settings.spoofCanvas)
    put("spoofAudio", settings.spoofAudio)
}

/** The built-in device catalogue and the seed-to-profile mapping. */
object FingerprintProfiles {

    val devices: List<FingerprintDevice> = listOf(
        FingerprintDevice(
            name = "Pixel 8 Pro",
            model = "Pixel 8 Pro",
            android = "14",
            chrome = "131.0.6778.135",
            dpr = 2.625,
            cssWidth = 412,
            cssHeight = 915,
            deviceMemory = 12,
            webglRenderer = "Adreno (TM) 740",
        ),
        FingerprintDevice(
            name = "Pixel 7a",
            model = "Pixel 7a",
            android = "14",
            chrome = "131.0.6778.135",
            dpr = 2.625,
            cssWidth = 412,
            cssHeight = 892,
            webglRenderer = "Adreno (TM) 730",
        ),
        FingerprintDevice(
            name = "Galaxy S23 Ultra",
            model = "SM-S918B",
            android = "14",
            chrome = "131.0.6778.135",
            dpr = 3.0,
            cssWidth = 384,
            cssHeight = 854,
            deviceMemory = 12,
            webglRenderer = "Adreno (TM) 740",
        ),
        FingerprintDevice(
            name = "Galaxy A54",
            model = "SM-A546B",
            android = "14",
            chrome = "130.0.6723.107",
            dpr = 2.625,
            cssWidth = 412,
            cssHeight = 915,
            deviceMemory = 6,
            webglVendor = "ARM",
            webglRenderer = "Mali-G68",
        ),
        FingerprintDevice(
            name = "OnePlus 11",
            model = "CPH2449",
            android = "14",
            chrome = "131.0.6778.135",
            dpr = 3.5,
            cssWidth = 360,
            cssHeight = 804,
            deviceMemory = 12,
            webglRenderer = "Adreno (TM) 740",
        ),
        FingerprintDevice(
            name = "Xiaomi 13",
            model = "2211133G",
            android = "14",
            chrome = "130.0.6723.107",
            dpr = 3.0,
            cssWidth = 393,
            cssHeight = 873,
            webglRenderer = "Adreno (TM) 740",
        ),
        FingerprintDevice(
            name = "Moto G Power",
            model = "moto g power (2023)",
            android = "13",
            chrome = "129.0.6668.100",
            dpr = 2.0,
            cssWidth = 412,
            cssHeight = 915,
            deviceMemory = 4,
            webglRenderer = "Adreno (TM) 619",
        ),
        FingerprintDevice(
            name = "Zenfone 10",
            model = "ASUS_AI2202",
            android = "14",
            chrome = "131.0.6778.135",
            dpr = 2.75,
            cssWidth = 393,
            cssHeight = 852,
            webglRenderer = "Adreno (TM) 740",
        ),
    )

    /** Null when spoofing is off; otherwise the profile for the current settings. */
    fun resolve(settings: AppSettings): FingerprintProfile? {
        if (settings.fingerprintMode == FingerprintMode.OFF) return null
        val device = when (settings.fingerprintMode) {
            FingerprintMode.OFF -> return null
            FingerprintMode.CUSTOM -> devices[normalize(settings.fingerprintDeviceIndex)]
            FingerprintMode.RANDOM -> devices[Random(settings.fingerprintSeed).nextInt(devices.size)]
        }
        val mixed = settings.fingerprintSeed xor (device.model.hashCode().toLong() * 0x5DEECE66DL)
        val random = Random(mixed)
        return FingerprintProfile(
            device = device,
            canvasShift = (random.nextDouble() - 0.5) * 0.0004,
            audioShift = (random.nextDouble() - 0.5) * 2.0e-7,
        )
    }

    /** The device index a profile resolves to, for the settings UI. */
    fun currentDeviceIndex(settings: AppSettings): Int = when (settings.fingerprintMode) {
        FingerprintMode.OFF -> 0
        FingerprintMode.CUSTOM -> normalize(settings.fingerprintDeviceIndex)
        FingerprintMode.RANDOM -> normalize(Random(settings.fingerprintSeed).nextInt())
    }

    fun deviceName(index: Int): String = devices[normalize(index)].name

    fun normalize(raw: Int): Int = ((raw % devices.size) + devices.size) % devices.size
}

