package build.didi.dijo.tv

/** What the service knows, for /__tv/status. One process, one TV: a plain singleton is enough. */
object HostState {
    @Volatile var lanIp: String? = null
    @Volatile var serverRunning = false
    @Volatile var updateStatus: String = "idle"
    @Volatile var error: String? = null
}
