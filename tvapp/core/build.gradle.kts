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
    // JSON tree API only (no compiler plugin needed) for registry manifests.
    api("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
    testImplementation(kotlin("test"))
    testImplementation("org.junit.jupiter:junit-jupiter:5.11.4")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
    // Optional: point at a real Doot static build (spike S1) to test against it too.
    System.getenv("DOOT_SITE")?.let { environment("DOOT_SITE", it) }
    systemProperty("standinSite", rootProject.file("site-standin").absolutePath)
    testLogging { events("passed", "failed", "skipped"); showStandardStreams = true }
}
