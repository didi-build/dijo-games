package build.didi.dijo.tv.launcher

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.LaunchedEffect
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
import build.didi.dijo.tv.Updater
import build.didi.dijo.tv.core.GithubReleases
import build.didi.dijo.tv.core.launcher.Catalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.concurrent.thread
import kotlinx.coroutines.delay

/**
 * Spike: the launcher drawn natively with Compose for TV, to compare against the web launcher
 * (MainActivity at /games/). Same server, relay, catalog and covers; picking a game opens
 * Doot's host page in MainActivity's WebView, and Back returns here.
 */
class NativeLauncherActivity : ComponentActivity() {
    /** A newer release found on GitHub, if any. */
    private var release by mutableStateOf<GithubReleases.ApkRelease?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        HostService.start(this)
        setContent {
            var catalog by remember { mutableStateOf<Catalog?>(null) }
            var error by remember { mutableStateOf<String?>(null) }
            var status by remember { mutableStateOf(currentStatus()) }
            // Update check: on start, then every 15 min while open (GitHub allows 60 anonymous calls/h).
            LaunchedEffect(Unit) {
                while (true) {
                    release = withContext(Dispatchers.IO) { runCatching { Updater.newerRelease() }.getOrNull() } ?: release
                    delay(15 * 60_000L)
                }
            }
            LaunchedEffect(Unit) {
                try { catalog = CatalogSource.load() } catch (e: Exception) { error = e.message ?: e.toString() }
            }
            LaunchedEffect(Unit) { while (true) { status = currentStatus(); delay(1000) } }
            LauncherApp(catalog, error, status, onUpdate = {
                release?.let { rel -> thread(name = "update") { runCatching { Updater.installRelease(this, rel) }.onFailure { Updater.status("update failed: $it") } } }
            }, onTools = {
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
    }

    private fun currentStatus(): HostStatus {
        val ip = LanAddress.current(this).also { HostState.lanIp = it }
        val update = release?.let { rel ->
            val s = HostState.updateStatus
            when {
                s.startsWith("downloading") -> "Downloading ${s.substringAfterLast(": ", "")}".trim()
                s.startsWith("install session") -> "Installing…"
                s.startsWith("needs permission") -> "Allow installs, then retry"
                s.startsWith("update failed") || s.startsWith("download failed") -> "Update failed, retry"
                else -> "Update to ${rel.tag}"
            }
        }
        return HostStatus(ip?.let { "$it:${BuildConfig.HTTP_PORT}" }, HostState.relayHealthy, HostState.fps, update)
    }
}
