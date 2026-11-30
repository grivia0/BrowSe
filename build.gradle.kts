// Top-level build file. The toolchain is pinned to the same proven setup as the
// other Compose projects on this machine (see gradle.properties):
//   Gradle 8.13 + AGP 8.13.2 + Kotlin 2.3.21 + JDK 21 + compileSdk 36.
plugins {
    id("com.android.application") version "8.13.2" apply false
    id("org.jetbrains.kotlin.android") version "2.3.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.3.21" apply false
}
