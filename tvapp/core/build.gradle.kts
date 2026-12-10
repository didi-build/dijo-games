plugins {
    kotlin("jvm") version "2.2.21"
}

// Java 11 bytecode: readable by Android's D8 at minSdk 28 and by any JDK >= 11.
kotlin { jvmToolchain(21); compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11) } }
java { sourceCompatibility = JavaVersion.VERSION_11; targetCompatibility = JavaVersion.VERSION_11 }

dependencies {
    // Ktor's CIO engine: pure Kotlin coroutines + java.nio, no servlet container, actively
    // maintained by JetBrains and known to run on Android. (NanoHTTPD is smaller but has had
    // no release since 2016.)
    api("io.ktor:ktor-server-cio:3.3.3")
    api("io.ktor:ktor-server-partial-content:3.3.3")   // HTTP Range, so audio can seek
    // Live game state to and from phones (game/wire).
    api("io.ktor:ktor-server-websockets:3.3.3")
    // JSON tree API only (no compiler plugin needed) for registry manifests.
    api("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
    // Self-update engine (update/): coroutines and flows, also used by Ktor.
    api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
    testImplementation(kotlin("test"))
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
    // In-memory server + client for the WebSocket tests.
    testImplementation("io.ktor:ktor-server-test-host:3.3.3")
    testImplementation("io.ktor:ktor-client-websockets:3.3.3")
    testImplementation("org.junit.jupiter:junit-jupiter:5.11.4")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
    // Optional: point at a real Doot static build (spike S1) to test against it too.
    System.getenv("DOOT_SITE")?.let { environment("DOOT_SITE", it) }
    systemProperty("standinSite", rootProject.file("site-standin").absolutePath)
    systemProperty("phoneDir", rootProject.file("phone").absolutePath)
    // Optional: a built release's update.json + APK for ReleaseArtifactsTest.
    for (v in listOf("RELEASE_MANIFEST", "RELEASE_APK")) System.getenv(v)?.let { environment(v, it) }
    testLogging { events("passed", "failed", "skipped"); showStandardStreams = true }
}

tasks.register<JavaExec>("runSite") {
    description = "Run the TV web server on this machine (host-side testing)."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("build.didi.dijo.tv.core.DevMainKt")
    args(
        (findProperty("site") as String?) ?: rootProject.file("site-standin").path,
        (findProperty("port") as String?) ?: "8090",
        (findProperty("relayPort") as String?) ?: "7330",
    )
}

tasks.register<JavaExec>("runGame") {
    description = "Run the game server (phone pages + WebSocket) on this machine, with dev routes to pick a game."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("build.didi.dijo.tv.core.game.server.DevGameMainKt")
    args(
        rootProject.file("phone").path,
        rootProject.file("../games").path,
        (findProperty("port") as String?) ?: "8095",
    )
}
