package build.didi.dijo.tv

import android.content.Context
import android.util.Log
import java.io.File
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URL
import java.util.concurrent.TimeUnit

/**
 * Runs the bundled clasp-relay as a child process and keeps it alive.
 *
 * The binary ships as jniLibs/<abi>/libclasprelay.so; with extractNativeLibs=true Android
 * unpacks it to applicationInfo.nativeLibraryDir with the exec bit set. That directory is the
 * only app-owned place an app targeting API 29+ may exec() from (files/ is noexec for apps).
 *
 * Liveness is judged by the relay's /healthz, not just "process alive": if a port is taken,
 * the relay logs an error but keeps running, so a dead-but-running relay must be restarted.
 */
class RelaySupervisor(private val context: Context) {
    private val binary = File(context.applicationInfo.nativeLibraryDir, "libclasprelay.so")
    @Volatile private var running = false
    @Volatile private var process: Process? = null
    private var thread: Thread? = null

    fun start() {
        if (running) return
        running = true
        thread = Thread(::loop, "relay-supervisor").apply { isDaemon = true; start() }
    }

    fun stop() {
        running = false
        thread?.interrupt()
        kill()
        HostState.relayRunning = false
        HostState.relayHealthy = false
    }

    private fun loop() {
        var backoffMs = 1000L
        while (running) {
            val startedAt = System.currentTimeMillis()
            try {
                val p = ProcessBuilder(
                    binary.path,
                    "--ws-port", "7330", "--health-port", "7360",
                    "--param-ttl", "28800", "--signal-ttl", "28800",   // D2: Doot uses an 8 h TTL
                    "--host", "0.0.0.0",                               // phones on the LAN connect here
                    "--rendezvous-port", "0",                          // WAN discovery: not needed
                    "--drain-timeout", "2",                            // default 30 s holds the ports on restart
                ).directory(context.filesDir).redirectErrorStream(true)
                    .apply { environment()["NO_COLOR"] = "1" }
                    .start()
                process = p
                HostState.relayRunning = true
                Thread({ p.inputStream.bufferedReader().forEachLine { HostState.appendRelayLog(it); Log.i(TAG, it) } },
                    "relay-log").apply { isDaemon = true; start() }
                watchHealth(p)
                HostState.relayLastExit = if (p.isAlive) null else p.exitValue()
            } catch (e: Exception) {
                Log.e(TAG, "relay failed to start", e)
                HostState.appendRelayLog("start failed: $e")
                HostState.error = "relay: ${e.message}"
            }
            kill()
            HostState.relayRunning = false
            HostState.relayHealthy = false
            if (!running) break
            // Restart with backoff (1 s .. 30 s); a relay that ran a while starts fresh.
            if (System.currentTimeMillis() - startedAt > 60_000) backoffMs = 1000L
            HostState.relayRestarts++
            try { Thread.sleep(backoffMs) } catch (_: InterruptedException) { break }
            backoffMs = (backoffMs * 2).coerceAtMost(30_000)
        }
    }

    /** Returns when the process exits, or after 3 failed health checks in a row (~15 s). */
    private fun watchHealth(p: Process) {
        var misses = 0
        var everHealthy = false
        while (running && p.isAlive) {
            if (p.waitFor(5, TimeUnit.SECONDS)) return
            val ok = healthy()
            HostState.relayHealthy = ok
            if (ok) { everHealthy = true; misses = 0 } else misses++
            // Give a fresh process 30 s to come up, then 3 strikes.
            if (misses >= (if (everHealthy) 3 else 6)) {
                HostState.appendRelayLog("health check failing, restarting relay")
                return
            }
        }
    }

    private fun healthy(): Boolean = try {
        val c = URL("http://127.0.0.1:7360/healthz").openConnection(Proxy.NO_PROXY) as HttpURLConnection
        c.connectTimeout = 2000; c.readTimeout = 2000
        try { c.responseCode == 200 } finally { c.disconnect() }
    } catch (_: Exception) { false }

    /** SIGTERM, then SIGKILL after 3 s, so the ports are free for the next start. */
    private fun kill() {
        val p = process ?: return
        p.destroy()
        if (!p.waitFor(3, TimeUnit.SECONDS)) p.destroyForcibly().waitFor(2, TimeUnit.SECONDS)
        process = null
    }

    companion object { private const val TAG = "dijo-relay" }
}
