package build.didi.dijo.tv

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import build.didi.dijo.tv.core.BlobStore
import build.didi.dijo.tv.core.SiteServer
import java.io.File
import kotlin.concurrent.thread

/**
 * Foreground service that owns the two servers: the web server (Ktor, port 8090) and the
 * clasp-relay child process (7330, health 7360).
 *
 * Why a foreground service: when the TV's screen saver starts, our activity is stopped and
 * the process would become a background process that Android may kill; a foreground service
 * keeps the game reachable for the phones. When the app is closed (Back out of the activity)
 * the activity stops this service, which stops the relay.
 */
class HostService : Service() {
    private var server: SiteServer? = null
    private lateinit var relay: RelaySupervisor

    override fun onCreate() {
        super.onCreate()
        startAsForeground()
        relay = RelaySupervisor(this)
        thread(name = "host-start") {
            try {
                val site = SiteInstaller.install(this)
                HostState.siteDir = site.path
                server = SiteServer(
                    siteRoot = site,
                    port = BuildConfig.HTTP_PORT,
                    host = "0.0.0.0",   // phones on the Wi-Fi must reach it
                    blobs = BlobStore(File(cacheDir, "blobs")),
                    extraRoutes = tvRoutes(applicationContext),
                    look = { HostState.look to HostState.fps },
                ).also { it.start() }
                HostState.serverRunning = true
            } catch (e: Exception) {
                Log.e(TAG, "web server failed", e)
                HostState.error = "server: ${e.message}"
            }
            relay.start()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        relay.stop()
        server?.stop()
        HostState.serverRunning = false
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startAsForeground() {
        val nm = getSystemService(NotificationManager::class.java)!!
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Game server", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, CHANNEL)
            .setContentTitle("dijo games is hosting")
            .setContentText("Phones on this Wi-Fi can join")
            .setSmallIcon(R.drawable.ic_launcher)
            .build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(1, n)   // API 29-33 take the type from the manifest
    }

    companion object {
        private const val TAG = "dijo-host"
        private const val CHANNEL = "host"
        fun start(context: Context) = context.startForegroundService(Intent(context, HostService::class.java))
        fun stop(context: Context) = context.stopService(Intent(context, HostService::class.java))
    }
}
