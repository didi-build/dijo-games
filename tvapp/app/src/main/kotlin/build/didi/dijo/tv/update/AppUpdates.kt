package build.didi.dijo.tv.update

import android.content.Context
import android.util.Log
import build.didi.dijo.tv.BuildConfig
import build.didi.dijo.tv.HostState
import build.didi.dijo.tv.core.update.InstallResult
import build.didi.dijo.tv.core.update.UpdateEngine
import build.didi.dijo.tv.core.update.UpdateFiles
import build.didi.dijo.tv.core.update.UpdateStatus
import build.didi.dijo.tv.core.update.UpdateSync
import build.didi.dijo.tv.core.update.UrlFetcher
import build.didi.dijo.tv.core.update.UrlFileDownloader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.time.Instant

/**
 * The app's one update engine and its schedule (docs/self-update.md), started with the process
 * ([build.didi.dijo.tv.DijoApp]). The launcher reads [status] and calls [install]; nothing else does.
 */
object AppUpdates {
    private const val TAG = "dijo-update"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @Volatile private var engine: UpdateEngine? = null

    fun files(context: Context) = UpdateFiles(context.filesDir.resolve("updates"))

    fun start(context: Context) {
        if (engine != null) return
        val app = context.applicationContext
        val e = UpdateEngine(
            installedVersionCode = BuildConfig.VERSION_CODE.toLong(),
            manifestUrl = BuildConfig.UPDATE_MANIFEST_URL,
            fetcher = UrlFetcher(),
            downloader = UrlFileDownloader(),
            files = files(app),
            installer = PackageInstallerApkInstaller(app),
        )
        engine = e
        scope.launch { UpdateSync(e, NetworkMonitor.networkUp(app)).run() }
        scope.launch { e.status.collect { note(describe(it)) } }
    }

    val status: StateFlow<UpdateStatus> get() = checkNotNull(engine) { "AppUpdates.start not called" }.status

    /** The process can outlive a game night (Android keeps it cached), so reopening checks too. */
    fun onAppOpened() {
        val e = engine ?: return
        if (UpdateSync.dueOnOpen(e.lastChecked, Instant.now())) scope.launch { e.check() }
    }

    /** "Check now" on the debug page (/__tv/). */
    fun checkNow() { engine?.let { e -> scope.launch { e.check() } } }

    /** The launcher's "Check for updates": one check now; true when it succeeded (404 included). */
    suspend fun checkAndWait(): Boolean = engine?.check() ?: false

    /** Install, from the launcher. A file that changed since it was verified is fetched again. */
    fun install() {
        val e = engine ?: return
        scope.launch {
            val result = runCatching { e.install() }.getOrElse { note("install failed: $it"); return@launch }
            if (result == InstallResult.FILE_CHANGED) { note("downloaded file changed, fetching it again"); e.check() }
        }
    }

    /** One line for the TV tools page (HostState.updateStatus) and logcat. */
    fun note(s: String) { HostState.updateStatus = s; Log.i(TAG, s) }

    private fun describe(s: UpdateStatus) = when (s) {
        is UpdateStatus.UpToDate -> "up to date (v${BuildConfig.VERSION_CODE}), last checked ${s.lastChecked ?: "never"}"
        is UpdateStatus.Downloading -> "downloading ${s.version}: ${(s.progress * 100).toInt()}%"
        is UpdateStatus.ReadyToInstall -> "ready to install: ${s.version}"
    }
}
