import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

/*
 * Release signing.
 *
 * The keystore is deliberately not in this repository: `keystore.properties` is untracked and
 * carries the store path plus both passwords (see keystore.properties.example). When the file
 * is absent — a fresh clone, CI, anyone building for themselves — the release build falls back
 * to the debug key so `assembleRelease` still produces an installable APK, and Gradle warns
 * when that fallback is about to be used for a release artefact.
 */
val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties().apply {
    if (keystorePropertiesFile.isFile) keystorePropertiesFile.inputStream().use(::load)
}
val hasReleaseKey = keystoreProperties.getProperty("storeFile")?.isNotBlank() == true

android {
    namespace = "dev.browse.browser"
    compileSdk = 36

    defaultConfig {
        applicationId = "dev.browse.browser"
        minSdk = 28
        targetSdk = 36
        versionCode = 5
        versionName = "1.2.1"

        vectorDrawables.useSupportLibrary = true

        // Instrumented tests (app/src/androidTest) run on a device or emulator:
        //   ./gradlew :app:connectedDebugAndroidTest
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    signingConfigs {
        if (hasReleaseKey) {
            create("release") {
                storeFile = rootProject.file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias", "browse")
                keyPassword = keystoreProperties.getProperty("keyPassword")
                    ?: keystoreProperties.getProperty("storePassword")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            // R8 matters here: without it the dex is ~45 MB because icons-extended carries
            // every Material icon as a class, and the APK ships at 47 MB. Shrinking takes the
            // whole thing to ~4 MB. No keep rules are needed — see proguard-rules.pro.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // Published APKs are signed with the project's release key. A checkout without
            // keystore.properties falls back to the debug key so the build still runs.
            signingConfig = if (hasReleaseKey) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources {
            excludes += setOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "/META-INF/DEPENDENCIES",
                "/META-INF/LICENSE*",
                "/META-INF/NOTICE*",
            )
        }
    }

    lint {
        abortOnError = false
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    // Pinned to the newest AndroidX line that still builds against compileSdk 36,
    // matching the other working Compose projects in this workspace.
    implementation("androidx.core:core-ktx:1.18.0")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.10.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.10.0")
    implementation("androidx.lifecycle:lifecycle-process:2.10.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    // addDocumentStartJavaScript, setUserAgentMetadata, WebSettingsCompat.
    implementation("androidx.webkit:webkit:1.18.0")

    // The scheduled filter-list refresh. WorkManager owns the periodic wake-up, the network
    // constraint, the battery-friendly batching and the process lifetime of the download, none
    // of which an AlarmManager broadcast can promise on its own. Everything the app renders and
    // filters still runs on-device.
    implementation("androidx.work:work-runtime-ktx:2.10.0")

    implementation(platform("androidx.compose:compose-bom:2025.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    // Extra icons (Fingerprint, Shield, History, BookmarkBorder, ...). The icons
    // artifact stopped at 1.6.8; it is API-stable and cached locally.
    implementation("androidx.compose.material:material-icons-extended:1.6.8")

    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")

    // Instrumented UI and model tests. The Compose test artifacts come from the same BOM as the
    // app, so the test runtime never disagrees with the app's Compose version.
    androidTestImplementation(platform("androidx.compose:compose-bom:2025.12.01"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test:core:1.7.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

// A release artefact signed with the debug key is only useful locally, so say so instead of
// letting it slip into a release upload unnoticed.
tasks.matching { it.name == "assembleRelease" || it.name == "bundleRelease" }.configureEach {
    if (!hasReleaseKey) {
        doFirst {
            logger.warn(
                "keystore.properties is missing: this release artefact is signed with the " +
                    "debug key. See keystore.properties.example."
            )
        }
    }
}
