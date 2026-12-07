package build.didi.dijo.tv.launcher

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import build.didi.dijo.tv.BuildConfig
import build.didi.dijo.tv.HostService
import build.didi.dijo.tv.HostState
import build.didi.dijo.tv.LanAddress
import build.didi.dijo.tv.GameActivity
import build.didi.dijo.tv.MainActivity
import build.didi.dijo.tv.update.AppUpdates
import build.didi.dijo.tv.core.update.UpdateStatus
import build.didi.dijo.tv.core.launcher.Catalog
import kotlinx.coroutines.delay

/**
 * Spike: the launcher drawn natively with Compose for TV, to compare against the web launcher
 * (MainActivity at /games/). Same server, relay, catalog and covers; picking a game opens
 * Doot's host page in MainActivity's WebView, and Back returns here.
 */
class NativeLauncherActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        HostService.start(this)
        setContent {
            var catalog by remember { mutableStateOf<Catalog?>(null) }
            var error by remember { mutableStateOf<String?>(null) }
            var status by remember { mutableStateOf(currentStatus()) }
            LaunchedEffect(Unit) {
                try { catalog = CatalogSource.load() } catch (e: Exception) { error = e.message ?: e.toString() }
            }
            LaunchedEffect(Unit) { while (true) { status = currentStatus(); delay(1000) } }
            val update by AppUpdates.status.collectAsState()
            val ready = (update as? UpdateStatus.ReadyToInstall)?.version
            LauncherApp(catalog, error, status.copy(updateReady = ready), onInstallUpdate = AppUpdates::install, onTools = {
                startActivity(Intent(this, GameActivity::class.java).putExtra(MainActivity.EXTRA_PATH, "/__tv/"))
            }, onHost = { game ->
                startActivity(
                    Intent(this, GameActivity::class.java).putExtra(MainActivity.EXTRA_PATH, game.host),
                )
            })
        }
    }

    override fun onResume() {
        super.onResume()
        HostService.start(this)   // idempotent; brings the servers back if something stopped them
        AppUpdates.onAppOpened()
    }

    private fun currentStatus(): HostStatus {
        val ip = LanAddress.current(this).also { HostState.lanIp = it }
        return HostStatus(ip?.let { "$it:${BuildConfig.HTTP_PORT}" }, HostState.relayHealthy, HostState.fps)
    }
}
