package dev.browse.browser.web

import android.annotation.SuppressLint
import android.webkit.WebSettings
import androidx.webkit.UserAgentMetadata

/**
 * The mobile identity WebView reports by itself, recovered from its user-agent string.
 *
 * Client hints are set through `WebSettingsCompat.setUserAgentMetadata`, which takes a value and
 * has no counterpart that unsets one — `WebSettings` exposes no getter and the native setter
 * rejects null. That is fine while an identity is only ever replaced by another one, but "Request
 * mobile site" with fingerprint spoofing off replaces a *custom* identity with no identity at all:
 * the desktop metadata stayed installed, and the tab kept advertising `Sec-CH-UA-Mobile: ?0` and a
 * desktop platform long after it was showing the mobile site again. The user agent string was
 * corrected, so only sites that read the hints noticed — which is exactly the kind of split
 * identity this browser is supposed to avoid.
 *
 * The fix is to write the mobile hints back explicitly, built from the very user-agent string the
 * WebView would send on its own. They are not byte-identical to Chromium's private defaults (the
 * model comes from the UA token, which Android truncates to `K` on recent versions), but they
 * describe the same phone: `mobile = true`, `Android`, and versions that match the UA.
 */
data class NativeUaIdentity(
    val fullVersion: String,
    val platformVersion: String,
    val model: String,
    val mobile: Boolean,
) {

    val majorVersion: String get() = fullVersion.substringBefore('.').ifBlank { "0" }

    /** Brands in Chromium's shape: the GREASE entry first, then the two real ones. */
    val brands: List<UaBrand> get() = listOf(
        UaBrand("Not?A_Brand", "24", "24.0.0.0"),
        UaBrand("Chromium", majorVersion, fullVersion),
        UaBrand("Google Chrome", majorVersion, fullVersion),
    )

    /** The `Sec-CH-UA` metadata handed to WebView; see [FingerprintProfile.userAgentMetadata]. */
    @SuppressLint("RequiresFeature")
    fun userAgentMetadata(includeFormFactors: Boolean = false): UserAgentMetadata {
        val builder = UserAgentMetadata.Builder()
            .setBrandVersionList(brands.toBrandVersions())
            .setFullVersion(fullVersion)
            .setPlatform("Android")
            .setPlatformVersion(platformVersion)
            .setArchitecture("arm")
            .setModel(model)
            .setMobile(mobile)
            .setBitness(64)
        if (includeFormFactors) {
            builder.setFormFactors(
                if (mobile) {
                    listOf(UserAgentMetadata.FORM_FACTOR_MOBILE)
                } else {
                    listOf(UserAgentMetadata.FORM_FACTOR_DESKTOP)
                }
            )
        }
        return builder.build()
    }
}

object NativeUserAgent {

    private val CHROME = Regex("""Chrome/(\d+(?:\.\d+)*)""")
    private val ANDROID = Regex("""Android (\d+(?:\.\d+)*)""")
    /** `(Linux; Android 14; Pixel 8 Pro Build/UQ1A…)` — the model sits before the build tag. */
    private val MODEL = Regex("""Android [^;)]*;\s*([^;)]+?)\s+Build/""")

    /**
     * Parses [userAgent], or null when it is not a Chromium user agent (a WebView older than the
     * one this app requires, or a stub in a test).
     *
     * A null result means the caller cannot rebuild the hints and keeps whatever is installed;
     * that is the old behaviour, not a new failure.
     */
    fun parse(userAgent: String): NativeUaIdentity? {
        val version = CHROME.find(userAgent)?.groupValues?.get(1)?.takeIf { it.isNotBlank() }
            ?: return null
        val android = ANDROID.find(userAgent)?.groupValues?.get(1)
        val model = MODEL.find(userAgent)?.groupValues?.get(1)?.trim().orEmpty()
        return NativeUaIdentity(
            fullVersion = version,
            platformVersion = android?.let { "$it.0.0" }.orEmpty(),
            model = model,
            mobile = userAgent.contains("Mobile"),
        )
    }

    /** [parse] for a live WebView, using the user agent it would send without any override. */
    fun forWebView(webView: android.webkit.WebView): NativeUaIdentity? =
        parse(WebSettings.getDefaultUserAgent(webView.context))
}
