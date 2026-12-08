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
import build.didi.dijo.tv.update.AppUpdates
import build.didi.dijo.tv.core.update.CheckPhase
import build.didi.dijo.tv.core.update.UpdateStatus
import build.didi.dijo.tv.core.update.checkButtonLabel
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import build.didi.dijo.tv.core.launcher.Catalog
import kotlinx.coroutines.delay
import androidx.lifecycle.lifecycleScope
import build.didi.dijo.tv.core.music.LauncherMusic
import build.didi.dijo.tv.music.MediaPlayerMusic

/**
 * The app's home screen: the games launcher, drawn natively with Compose for TV. Picking a game
 * opens Doot's host page in [GameActivity]; Back returns here. Backing out of the launcher closes
 * the app and stops the web server and relay (Home keeps them running). Quiet background music
 * plays while the launcher is on screen and fades out when it isn't.
 */
class NativeLauncherActivity : ComponentActivity() {
    private var music: LauncherMusic? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        HostService.start(this)
        music = MediaPlayerMusic.create(this)?.let { LauncherMusic(it, lifecycleScope) }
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
            var checkPhase by remember { mutableStateOf(CheckPhase.IDLE) }
            val scope = rememberCoroutineScope()
            LauncherApp(
                catalog, error,
                status.copy(updateReady = ready, checkLabel = checkButtonLabel(update, checkPhase)),
                onInstallUpdate = AppUpdates::install,
                onCheckUpdates = {
                    if (checkPhase != CheckPhase.CHECKING) scope.launch {
                        checkPhase = CheckPhase.CHECKING
                        checkPhase = if (AppUpdates.checkAndWait()) CheckPhase.UP_TO_DATE else CheckPhase.FAILED
                        delay(4000)
                        checkPhase = CheckPhase.IDLE
                    }
                }, onHost = { game ->
                startActivity(
                    Intent(this, GameActivity::class.java).putExtra(GameActivity.EXTRA_PATH, game.host),
                )
            })
        }
    }

    override fun onResume() {
        super.onResume()
        HostService.start(this)   // idempotent; brings the servers back if something stopped them
        AppUpdates.onAppOpened()
        music?.onShown()
    }

    override fun onPause() {
        music?.onHidden()
        super.onPause()
    }

    override fun onDestroy() {
        music?.release()
        music = null
        if (isFinishing) HostService.stop(this)
        super.onDestroy()
    }

    private fun currentStatus(): HostStatus {
        val ip = LanAddress.current(this).also { HostState.lanIp = it }
        return HostStatus(ip?.let { "$it:${BuildConfig.HTTP_PORT}" }, HostState.relayHealthy, HostState.fps)
    }
}
