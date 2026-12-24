import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.OutputFile
import java.security.MessageDigest
import java.util.Locale
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction

plugins {
    id("com.android.application") version "8.7.3"
    kotlin("android") version "2.2.21"
    // Compose compiler for the TV screens (ui/).
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.21"
}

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
        buildConfigField("int", "HTTP_PORT", "8090")
        // Self-update: update.json on this public repo's latest GitHub release (no token in the APK).
        buildConfigField("String", "UPDATE_MANIFEST_URL", "\"https://github.com/didi-build/dijo-games/releases/latest/download/update.json\"")
    }

    // Signing keys never live in the repo. CI decodes them from GitHub secrets into temp files
    // and passes the paths in the environment (see .github/workflows/tvapp-release.yml).
    signingConfigs {
        // Release key, created and held by the owner (secrets DIJO_KEYSTORE_BASE64,
        // DIJO_KEYSTORE_PASSWORD; optional DIJO_KEY_PASSWORD if it differs). Alias "dijo".
        create("release") {
            System.getenv("DIJO_KEYSTORE_FILE")?.let { path ->
                storeFile = file(path)
                storePassword = System.getenv("DIJO_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("DIJO_KEY_ALIAS") ?: "dijo"
                keyPassword = System.getenv("DIJO_KEY_PASSWORD") ?: System.getenv("DIJO_KEYSTORE_PASSWORD")
            }
        }
        // Spike builds: the saved debug key (secret DIJO_SPIKE_KEYSTORE_BASE64), so a spike APK
        // built anywhere can update the spike builds already installed. Without it, the
        // machine's own debug key is used.
        getByName("debug") {
            System.getenv("DIJO_SPIKE_KEYSTORE_FILE")?.let { path ->
                storeFile = file(path)
                storePassword = "android"; keyAlias = "androiddebugkey"; keyPassword = "android"
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = false   // not yet: Ktor and kotlinx need keep rules first
        }
    }

    // aapt's default ignore pattern drops asset folders starting with "_" ("<dir>_*") without a
    // word (it once removed a whole web build's scripts). scripts/check-apk-assets.sh checks it.
    // Same defaults otherwise: still skip VCS folders, dotfiles and editor backups.
    androidResources { ignoreAssetsPattern = "!.svn:!.git:!.ds_store:!*.scc:.*:!CVS:!thumbs.db:!picasa.ini:!*~" }

    buildFeatures { buildConfig = true; compose = true }
    testOptions { unitTests.isIncludeAndroidResources = true }

    packaging {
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
    // Native launcher spike: Compose for TV.
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.tv:tv-material:1.0.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    // QR codes for joining (encoder only, pure Java, no camera code).
    implementation("com.google.zxing:core:3.5.3")

    // Renders the native launcher on the JVM (Robolectric, native graphics) to PNGs, so the
    // layout can be checked without a TV or emulator. See LauncherScreensTest.
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

// Robolectric's Android jar, resolved by Gradle (proxy, retries, cache) rather than by
// Robolectric's own downloader; the tests then run offline.
// 14 = the sdk the test runs on; 15 = compileSdk, which Robolectric reads resources from.
// One configuration each: in a single one, Gradle's conflict resolution keeps only the newer.
val robolectricSdk14: Configuration by configurations.creating
val robolectricSdk15: Configuration by configurations.creating
dependencies {
    robolectricSdk14("org.robolectric:android-all-instrumented:14-robolectric-10818077-i7")
    robolectricSdk15("org.robolectric:android-all-instrumented:15-robolectric-12650502-i7")
}
val robolectricJars = layout.buildDirectory.dir("robolectric-jars")
val copyRobolectricSdk = tasks.register<Copy>("copyRobolectricSdk") { from(robolectricSdk14, robolectricSdk15); into(robolectricJars) }

tasks.withType<Test>().configureEach {
    dependsOn(copyRobolectricSdk)
    systemProperty("robolectric.offline", "true")
    systemProperty("robolectric.dependency.dir", robolectricJars.get().asFile.path)
    systemProperty("gamesDir", rootProject.file("../games").path)
    systemProperty("fixturesDir", rootProject.file("fixtures/games").path)
    systemProperty("screensDir", layout.buildDirectory.dir("screens").get().asFile.path)
    // TutorialVideoTest, run on demand by tvapp/scripts/tutorial-video.sh: -PtutorialVideo=<game id>
    // (and -PvoiceDir=<clips folder> to try clips that aren't in the app yet).
    providers.gradleProperty("tutorialVideo").orNull?.let { systemProperty("tutorialVideo", it) }
    systemProperty("voiceDir", providers.gradleProperty("voiceDir").orNull ?: file("src/main/assets/voice").path)
    systemProperty("videoDir", layout.buildDirectory.dir("tutorial-video").get().asFile.path)
    // LauncherVideoTest, run on demand by tvapp/scripts/launcher-video.sh: -PlauncherVideo
    providers.gradleProperty("launcherVideo").orNull?.let { systemProperty("launcherVideo", it) }
    systemProperty("launcherVideoDir", layout.buildDirectory.dir("launcher-video").get().asFile.path)
    // GameVideoTest, run on demand by tvapp/scripts/game-video.sh: -PgameVideo=<port>
    providers.gradleProperty("gameVideo").orNull?.let { systemProperty("gameVideo", it) }
    systemProperty("gameVideoDir", layout.buildDirectory.dir("game-video").get().asFile.path)
    systemProperty("phoneDir", rootProject.file("phone").absolutePath)
    // LobbyVideoTest, run on demand by tvapp/scripts/lobby-video.sh: -PlobbyVideo
    providers.gradleProperty("lobbyVideo").orNull?.let { systemProperty("lobbyVideo", it) }
    systemProperty("lobbyVideoDir", layout.buildDirectory.dir("lobby-video").get().asFile.path)
}

/**
 * Puts the phone pages (tvapp/phone, without its tests) and the games (the repo's games
 * folder, every .md file) into the APK as assets/phone and assets/games. The app unpacks and serves them (DijoHost).
 */
abstract class CopyGameAssets : DefaultTask() {
    @get:InputDirectory abstract val phone: DirectoryProperty
    @get:InputDirectory abstract val games: DirectoryProperty
    @get:OutputDirectory abstract val outputDir: DirectoryProperty
    @TaskAction fun copy() {
        val out = outputDir.get().asFile
        out.deleteRecursively()
        phone.get().asFile.copyRecursively(out.resolve("phone"))
        out.resolve("phone/test").deleteRecursively()
        games.get().asFile.listFiles { f -> f.extension == "md" }.orEmpty().forEach { it.copyTo(out.resolve("games/${it.name}")) }
    }
}
val copyGameAssets = tasks.register<CopyGameAssets>("copyGameAssets") {
    phone.set(rootProject.file("phone"))
    games.set(rootProject.file("../games"))
}
androidComponents {
    // Not `?.`: a variant without assets must fail the build, never ship an APK with nothing to serve.
    onVariants { variant -> checkNotNull(variant.sources.assets) { "no assets for ${variant.name}" }.addGeneratedSourceDirectory(copyGameAssets, CopyGameAssets::outputDir) }
}

/**
 * `update.json` for a release (docs/self-update.md): the file installed apps read to find updates.
 * Same format as dijo-tv. Written from the same versionCode/versionName the APK is built with and the
 * APK's real SHA-256, never by hand. The app's UpdateManifest.parse reads exactly these fields.
 */
abstract class WriteUpdateManifest : DefaultTask() {
    @get:InputDirectory abstract val apkDir: DirectoryProperty
    @get:Input abstract val versionCode: Property<Int>
    @get:Input abstract val versionName: Property<String>
    @get:Input abstract val apkUrl: Property<String>
    @get:OutputFile abstract val output: RegularFileProperty

    @TaskAction fun write() {
        val apks = apkDir.get().asFile.listFiles { f -> f.extension == "apk" }.orEmpty()
        val apk = apks.singleOrNull() ?: error("Expected one APK in ${apkDir.get().asFile}, found ${apks.size}")
        val url = apkUrl.get()
        require(url.startsWith("https://")) { "apkUrl must be https: $url" }
        require(versionCode.get() > 0) { "versionCode must be positive" }
        val name = versionName.get()
        require(name.isNotBlank() && !name.contains('"') && !name.contains('\\')) { "unsuitable versionName: $name" }
        val digest = MessageDigest.getInstance("SHA-256")
        apk.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) { val n = input.read(buffer); if (n < 0) break; digest.update(buffer, 0, n) }
        }
        val sha = digest.digest().joinToString("") { "%02x".format(Locale.ROOT, it) }
        output.get().asFile.apply { parentFile.mkdirs() }.writeText(
            """
            |{
            |  "versionCode": ${versionCode.get()},
            |  "versionName": "$name",
            |  "apkUrl": "$url",
            |  "sha256": "$sha"
            |}
            |""".trimMargin(),
        )
    }
}

// update.json for a release (tvapp-release.yml): -PapkUrl is where that release will serve the APK.
tasks.register<WriteUpdateManifest>("writeUpdateManifest") {
    dependsOn("assembleRelease")
    apkDir.set(layout.buildDirectory.dir("outputs/apk/release"))
    versionCode.set(((findProperty("versionCode") as String?) ?: "1").toInt())
    versionName.set((findProperty("versionName") as String?) ?: "0.1.${findProperty("versionCode") ?: 1}-spike")
    apkUrl.set(providers.gradleProperty("apkUrl"))
    output.set(layout.buildDirectory.file("release/update.json"))
}

// A release APK must be signed with the owner's key: fail with the fix rather than produce an
// unsigned or debug-signed "release".
tasks.configureEach {
    if (name == "packageRelease") doFirst {
        check(System.getenv("DIJO_KEYSTORE_FILE") != null && System.getenv("DIJO_KEYSTORE_PASSWORD") != null) {
            "release signing needs DIJO_KEYSTORE_FILE and DIJO_KEYSTORE_PASSWORD (CI: secrets DIJO_KEYSTORE_BASE64, DIJO_KEYSTORE_PASSWORD)"
        }
    }
}
