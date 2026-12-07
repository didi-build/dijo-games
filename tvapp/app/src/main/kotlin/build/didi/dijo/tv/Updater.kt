package build.didi.dijo.tv

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import build.didi.dijo.tv.core.GithubReleases
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Self-update: fetch a newer APK and hand it to PackageInstaller.
 *
 * What the person at the TV sees:
 *  1. First time only: Android's "Install unknown apps" screen for this app. Toggle "Allow"
 *     with the remote, press Back. (Needs REQUEST_INSTALL_PACKAGES in the manifest.)
 *  2. Every update on Android 9-11: a system dialog "Do you want to install an update to this
 *     existing application?" -> select "Install"/"Update", press OK. On Android 12+ we ask for
 *     USER_ACTION_NOT_REQUIRED; once this app is the installer of record (i.e. after its first
 *     self-update) later updates may install without the dialog.
 *  3. Android kills the app to replace it; the person opens it again from the home screen.
 *
 * The new APK must be signed with the same key as the installed one, or the install fails
 * (INSTALL_FAILED_UPDATE_INCOMPATIBLE) and the old app has to be uninstalled first.
 */
object Updater {
    private const val TAG = "dijo-update"

    /** The latest release in the update repo (GitHub Releases), or null if none. Network: call off the main thread. */
    fun checkLatest(): GithubReleases.ApkRelease? = GithubReleases(BuildConfig.UPDATE_REPO).latest()

    /** The latest release if it is newer than this build. */
    fun newerRelease(): GithubReleases.ApkRelease? = checkLatest()?.takeIf { it.versionCode > BuildConfig.VERSION_CODE }

    /** Check and install in one go (debug page). Runs on a background thread. */
    fun installLatest(context: Context): String {
        val rel = checkLatest() ?: return status("no release with an APK in ${BuildConfig.UPDATE_REPO}")
        if (rel.versionCode <= BuildConfig.VERSION_CODE) return status("up to date (latest ${rel.tag}, installed v${BuildConfig.VERSION_CODE})")
        return installRelease(context, rel)
    }

    fun installRelease(context: Context, rel: GithubReleases.ApkRelease): String =
        installFromUrl(context, rel.apkUrl, label = rel.tag)

    /** Download an APK (GitHub release asset, or a laptop's http.server as a fallback) and install it. */
    fun installFromUrl(context: Context, url: String, label: String = url): String {
        val apk = File(context.cacheDir, "update.apk")
        status("downloading $label")
        // Follows GitHub's redirect to its download host (both https).
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000; c.readTimeout = 30_000
        try {
            if (c.responseCode != 200) return status("download failed: HTTP ${c.responseCode}")
            val total = c.contentLengthLong
            var done = 0L; var shown = -1
            c.inputStream.use { input ->
                apk.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf); if (n < 0) break
                        out.write(buf, 0, n); done += n
                        val pct = if (total > 0) (done * 100 / total).toInt() else -1
                        if (pct != shown && pct % 5 == 0) { shown = pct; status("downloading $label: $pct%") }
                    }
                }
            }
        } finally { c.disconnect() }
        return install(context, apk)
    }

    fun install(context: Context, apk: File): String {
        val pm = context.packageManager
        if (!pm.canRequestPackageInstalls()) {
            openUnknownSourcesSettings(context)
            return status("needs permission: allow 'install unknown apps' for dijo games, then retry")
        }
        val installer = pm.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(apk.length())
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("base.apk", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            // The installer reports back (and asks for confirmation) through this broadcast.
            // FLAG_MUTABLE: the system adds the status extras to our intent.
            val pi = PendingIntent.getBroadcast(
                context, id, Intent(context, InstallResultReceiver::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            session.commit(pi.intentSender)
        }
        return status("install session $id committed, waiting for the system")
    }

    /**
     * The per-app "Install unknown apps" screen. Some Android TV builds don't implement this
     * intent, so fall back to the app's details page, then to Security settings.
     */
    private fun openUnknownSourcesSettings(context: Context) {
        val pkg = Uri.parse("package:${context.packageName}")
        val candidates = listOf(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, pkg),
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg),
            Intent(Settings.ACTION_SECURITY_SETTINGS),
        )
        for (intent in candidates) {
            try {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return
            } catch (e: Exception) { Log.w(TAG, "no activity for ${intent.action}") }
        }
    }

    fun status(s: String): String { HostState.updateStatus = s; Log.i(TAG, s); return s }
}
