package build.didi.dijo.tv

import java.util.ArrayDeque

/**
 * What the service knows, for the on-screen status line and /__tv/status. One process,
 * one TV: a plain singleton is enough.
 */
object HostState {
    @Volatile var lanIp: String? = null
    @Volatile var serverRunning = false
    @Volatile var siteDir: String? = null
    @Volatile var relayRunning = false
    @Volatile var relayHealthy = false
    @Volatile var relayRestarts = 0
    @Volatile var relayLastExit: Int? = null
    @Volatile var updateStatus: String = "idle"
    @Volatile var error: String? = null
    /** Test switches, set from the phone page (/__tv/): theme look for Doot pages, FPS meter. */
    @Volatile var look = build.didi.dijo.tv.core.SiteRules.Look.FULL
    @Volatile var fps = false

    private val log = ArrayDeque<String>()

    /** Last ~200 lines of relay output (stdout+stderr), for /__tv/relay-log. */
    fun appendRelayLog(line: String) = synchronized(log) {
        log.addLast(line); while (log.size > 200) log.removeFirst()
    }
    fun relayLog(): List<String> = synchronized(log) { log.toList() }

    fun statusLine(port: Int): String = buildString {
        append("http://${lanIp ?: "NO-LAN-IP"}:$port")
        append("  ·  server ${if (serverRunning) "up" else "DOWN"}")
        append("  ·  relay ${if (relayHealthy) "healthy" else if (relayRunning) "starting/unhealthy" else "DOWN"}")
        if (relayRestarts > 0) append(" (restarts $relayRestarts)")
        append("  ·  v${BuildConfig.VERSION_NAME}")
        error?.let { append("  ·  ERROR $it") }
    }
}
