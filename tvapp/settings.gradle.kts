// dijo TV host: an Android TV app that hosts party games for phones on the home Wi-Fi.
//
// Two modules:
//   :core  plain Kotlin/JVM (no Android): the game engine (Markdown games, the night, phone
//          protocol, game server) and the self-update engine. Built and unit-tested anywhere.
//   :app   the Android TV app. Needs the Android SDK (and the Android Gradle Plugin, which
//          is hosted on dl.google.com). It is only included when an SDK is configured, so
//          `./gradlew :core:test` works on machines without one.
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}
rootProject.name = "dijo-tv"
include(":core")

val sdkConfigured = System.getenv("ANDROID_HOME") != null ||
    System.getenv("ANDROID_SDK_ROOT") != null ||
    file("local.properties").let { it.exists() && it.readText().contains("sdk.dir") }
if (sdkConfigured) include(":app") else println("dijo-tv: no Android SDK configured, building :core only")
