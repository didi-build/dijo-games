package build.didi.dijo.tv.core

import java.io.File

/**
 * Runs the TV's web server on a desktop JVM, for host-side tests with the x86_64 (or
 * qemu-run ARM) relay: `./gradlew :core:runSite -Psite=<dir> -Pport=8091 -PrelayPort=7331`.
 */
fun main(args: Array<String>) {
    val site = File(args.getOrElse(0) { "site-standin" })
    val port = args.getOrElse(1) { "8090" }.toInt()
    val relayPort = args.getOrElse(2) { "7330" }.toInt()
    val server = SiteServer(site, port, relayPort = relayPort,
        blobs = BlobStore(kotlin.io.path.createTempDirectory("dijo-blobs").toFile()))
    server.start()
    println("dijo-tv core server on 0.0.0.0:$port serving $site (relay port $relayPort)")
    Runtime.getRuntime().addShutdownHook(Thread { server.stop() })
    Thread.currentThread().join()
}
