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
import kotlin.concurrent.thread

/**
 * Foreground service that keeps the game server ([DijoHost]) running for the phones.
 *
 * Why a foreground service: when the TV's screen saver starts, our activity is stopped and
 * the process would become a background process that Android may kill; a foreground service
 * keeps the night reachable. Backing out of the launcher stops this service.
 */
class HostService : Service() {
    override fun onCreate() {
        super.onCreate()
        startAsForeground()
        thread(name = "host-start") {
            try {
                DijoHost.start(applicationContext)
            } catch (e: Exception) {
                Log.e(TAG, "game server failed", e)
                HostState.error = "server: ${e.message}"
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        DijoHost.stop()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startAsForeground() {
        val nm = getSystemService(NotificationManager::class.java)!!
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Game server", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, CHANNEL)
            .setContentTitle("dijo games is hosting")
            .setContentText("Phones on this Wi-Fi can join")
            .setSmallIcon(R.drawable.ic_notification)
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
