package build.didi.dijo.tv.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import build.didi.dijo.tv.core.update.ApkInstaller
import java.io.File
import java.time.Instant

/**
 * Installs the app's own update through [PackageInstaller], as dijo-tv does. Asks Android to skip
 * the confirmation where it can (Android 12+, once this app installed the previous version); when
 * Android still wants one, [InstallResultReceiver] shows it.
 */
class PackageInstallerApkInstaller(private val context: Context) : ApkInstaller {
    override fun install(apk: File) {
        val pm = context.packageManager
        if (!pm.canRequestPackageInstalls()) {
            // "Install unknown apps" not allowed yet (it is allowed once, on install day).
            openUnknownSourcesSettings()
            AppUpdates.note("needs permission: allow 'Install unknown apps' for dijo games, then press Install again")
            return
        }
        val installer = pm.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(apk.length())
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val sessionId = installer.createSession(params)
        installer.openSession(sessionId).use { session ->
            apk.inputStream().use { input ->
                session.openWrite("dijo-games.apk", 0, apk.length()).use { out ->
                    input.copyTo(out)
                    session.fsync(out)
                }
            }
            val result = PendingIntent.getBroadcast(
                context, sessionId, Intent(context, InstallResultReceiver::class.java),
                // Mutable: Android adds the result extras to this intent.
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            session.commit(result.intentSender)
        }
        AppUpdates.note("install session $sessionId committed, waiting for Android")
    }

    /** Some Android TV builds lack the per-app screen; fall back to app details, then Security. */
    private fun openUnknownSourcesSettings() {
        val pkg = Uri.parse("package:${context.packageName}")
        for (intent in listOf(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, pkg),
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg),
            Intent(Settings.ACTION_SECURITY_SETTINGS),
        )) {
            try { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return } catch (_: Exception) { }
        }
    }
}

/** Shows Android's confirmation when it asks for one. Success needs nothing: the new version takes over. */
class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                else @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_INTENT)
                AppUpdates.note("waiting for the confirmation on screen")
                // Allowed: the launcher is in front when Install is pressed.
                confirm?.let { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
            PackageInstaller.STATUS_SUCCESS -> AppUpdates.note("installed")
            else -> AppUpdates.note("install failed ($status): ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}")
        }
    }
}

/** Runs in the new version after an update: reopens the app, but only if it started the update. */
class UpdatedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        if (!AppUpdates.files(context).takeInstalling(Instant.now())) return
        val open = context.packageManager.getLeanbackLaunchIntentForPackage(context.packageName)
            ?: context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return
        context.startActivity(open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
