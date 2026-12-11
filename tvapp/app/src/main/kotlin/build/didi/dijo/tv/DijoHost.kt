package build.didi.dijo.tv

import android.content.Context
import build.didi.dijo.tv.core.game.GameLibrary
import build.didi.dijo.tv.core.game.night.Night
import build.didi.dijo.tv.core.game.server.GameServer
import build.didi.dijo.tv.core.game.wire.GameHub
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The night and its server, one per process (D22): the night lasts as long as the app
 * process, so the TV can show the screen saver or go Home and phones stay in. [HostService]
 * starts and stops the server; the TV screens read [hub] and [library].
 */
object DijoHost {
    private val clock: () -> Long = System::currentTimeMillis
    val hub = GameHub(Night(clock = clock), clock)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _library = MutableStateFlow(GameLibrary(emptyList()))
    val library: StateFlow<GameLibrary> = _library.asStateFlow()
    @Volatile private var server: GameServer? = null
    @Volatile private var ticker: Job? = null

    /** Unpacks the phone pages and games, then starts serving. Call off the main thread. */
    @Synchronized fun start(context: Context) {
        if (server != null) return
        val phone = AssetInstaller.install(context, "phone")
        val games = AssetInstaller.install(context, "games")
        _library.value = GameLibrary.fromDir(games)
        server = GameServer(phone, BuildConfig.HTTP_PORT, hub, extraRoutes = tvRoutes()).also { it.start() }
        ticker = hub.startTicker(scope)
        HostState.serverRunning = true
    }

    @Synchronized fun stop() {
        ticker?.cancel(); ticker = null
        server?.stop(); server = null
        HostState.serverRunning = false
    }

    fun now() = clock()
}
