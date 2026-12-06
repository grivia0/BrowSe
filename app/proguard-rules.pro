# Minification and resource shrinking are on for the release build (see build.gradle.kts),
# but this project needs no keep rules of its own. The only symbols reached from outside
# Kotlin are the @JavascriptInterface methods on LinkPressBridge, and AGP's default
# proguard-android-optimize rules already keep every annotated method; Compose, Material 3
# and AndroidX ship their consumer rules. Nothing here reflects over class or member names.
#
# Add rules below if that ever changes — a new JS bridge that is not annotated, a
# getIdentifier-based resource lookup, or a class named in a string.

# WorkManager builds its workers through a constructor lookup on a class name that is only known
# at run time, so the class and its (Context, WorkerParameters) constructor have to survive
# shrinking even though nothing in our code calls them directly.
-keep class dev.browse.browser.filter.FilterRefreshWorker {
    <init>(android.content.Context, androidx.work.WorkerParameters);
}
