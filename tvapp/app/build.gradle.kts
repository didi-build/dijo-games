import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction

plugins {
    id("com.android.application") version "8.7.3"
    kotlin("android") version "2.2.21"
}

// Which static site goes into the APK (assets/www): the committed stand-in by default, or a
// real Doot build from spike S1 with -PsiteDir=/path/to/site (not committed: ~15 MB).
val siteDir: String = (findProperty("siteDir") as String?) ?: rootProject.file("site-standin").path

android {
    namespace = "build.didi.dijo.tv"
    compileSdk = 35

    defaultConfig {
        applicationId = "build.didi.dijo.tv"
        // 28 = Android 9. Sony's Google TV models run Android TV 10-12 (some older Brava
        // models 9), so 28 covers every set we could plausibly meet while letting us use
        // startForegroundService, NotificationChannel and nativeLibraryDir execution
        // without compat shims.
        minSdk = 28
        targetSdk = 34
        // Bump for every update build: -PversionCode=2 (the update check compares this).
        versionCode = ((findProperty("versionCode") as String?) ?: "1").toInt()
        versionName = (findProperty("versionName") as String?) ?: "0.1.$versionCode-spike"
        // Many Android TVs run a 32-bit userspace on a 64-bit CPU, so ship both ARM ABIs.
        ndk { abiFilters += listOf("armeabi-v7a", "arm64-v8a") }
        buildConfigField("int", "HTTP_PORT", "8090")
        // Public GHCR package that CI pushes the APK to (no token in the APK). Proposed name.
        buildConfigField("String", "UPDATE_REPO", "\"didi-build/dijo-tv-apk\"")
    }

    buildFeatures { buildConfig = true }

    packaging {
        jniLibs {
            // = android:extractNativeLibs="true": Android must unpack lib*.so files to
            // nativeLibraryDir, the only app-owned place it lets us exec() from. Our
            // libclasprelay.so is really the relay executable.
            useLegacyPackaging = true
            // It is already a release build of a static binary; don't let AGP try to strip it
            // (that would need the NDK).
            keepDebugSymbols += "**/libclasprelay.so"
        }
        // Ktor/kotlinx jars carry these duplicate metadata files; the APK doesn't need them.
        resources.excludes += listOf("/META-INF/{AL2.0,LGPL2.1}", "/META-INF/INDEX.LIST", "/META-INF/DEPENDENCIES")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
}

dependencies {
    implementation(project(":core"))
}

/** Copies the chosen site into a generated assets dir as assets/www/. */
abstract class CopySite : DefaultTask() {
    @get:InputDirectory abstract val source: DirectoryProperty
    @get:OutputDirectory abstract val outputDir: DirectoryProperty
    @TaskAction fun copy() {
        val out = outputDir.get().asFile.resolve("www")
        out.deleteRecursively()
        source.get().asFile.copyRecursively(out)
        out.resolve("README.md").delete()
    }
}
val copySite = tasks.register<CopySite>("copySite") { source.set(file(siteDir)) }
androidComponents {
    onVariants { variant -> variant.sources.assets?.addGeneratedSourceDirectory(copySite, CopySite::outputDir) }
}

// The relay binaries are built, not committed. Fail early with the fix instead of shipping
// an APK whose relay cannot start.
tasks.named("preBuild") {
    doFirst {
        for (abi in listOf("armeabi-v7a", "arm64-v8a")) {
            check(file("src/main/jniLibs/$abi/libclasprelay.so").isFile) {
                "missing jniLibs/$abi/libclasprelay.so: run spikes/tv-host/build-relay-android.sh first"
            }
        }
    }
}
