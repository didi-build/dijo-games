package build.didi.dijo.tv.core.update

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant

/** Hands a verified APK to Android. The real one is the app's PackageInstallerApkInstaller. */
fun interface ApkInstaller {
    /** Blocking: copies the APK into an install session. Android takes over from there. */
    fun install(apk: File)
}

/** What [UpdateSync] needs: one check, and when the last one succeeded. */
interface UpdateChecker {
    val lastChecked: Instant?

    /** True when the manifest was read and acted on (404 included); false means try again sooner. */
    suspend fun check(): Boolean
}

/** What [UpdateEngine.install] did. */
enum class InstallResult {
    /** Handed to Android; the app is about to be replaced (after a dialog, if Android asks). */
    STARTED,

    /** Nothing verified to install. */
    NOTHING_READY,

    /** The APK changed or vanished since it was verified: not installed, deleted; check again. */
    FILE_CHANGED,
}

/**
 * The update engine, following dijo-tv's design. A check reads `update.json`; when it names a newer
 * version than [installedVersionCode], the APK downloads quietly, and only once its SHA-256 matches
 * is Install offered. A verified APK survives restarts. Nothing is installed without Install, and the
 * APK's checksum is checked again just before it is handed to Android.
 *
 * No release yet (the manifest URL answers 404) counts as up to date.
 */
class UpdateEngine(
    private val installedVersionCode: Long,
    private val manifestUrl: String,
    private val fetcher: HttpFetcher,
    private val downloader: FileDownloader,
    private val files: UpdateFiles,
    private val installer: ApkInstaller,
    private val clock: () -> Instant = Instant::now,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : UpdateChecker {
    private val mutex = Mutex()
    private var record: UpdateRecord = restore()
    private val _status = MutableStateFlow(statusOf(record))
    val status: StateFlow<UpdateStatus> = _status.asStateFlow()
    override val lastChecked: Instant? get() = record.lastChecked

    override suspend fun check(): Boolean = mutex.withLock { withContext(io) { checkLocked() } }

    suspend fun install(): InstallResult = mutex.withLock {
        val ready = record.ready ?: return@withLock InstallResult.NOTHING_READY
        withContext(io) {
            if (files.apk.exists() && files.apk.sha256Hex() == ready.sha256) {
                files.markInstalling(clock())
                installer.install(files.apk)
                InstallResult.STARTED
            } else {
                // Changed or gone since it was verified: never install it.
                files.deleteApks()
                save(record.copy(ready = null))
                InstallResult.FILE_CHANGED
            }
        }
    }

    private suspend fun checkLocked(): Boolean {
        val body = when (val answer = fetcher.get(manifestUrl)) {
            is FetchResult.Ok -> answer.body
            is FetchResult.Failed -> return if (answer.httpCode == HTTP_NOT_FOUND) upToDate(clock()) else false
        }
        val manifest = UpdateManifest.parse(body) ?: return false
        val now = clock()
        val ready = record.ready
        return when {
            manifest.versionCode <= installedVersionCode -> upToDate(now)
            ready != null && ready.versionCode == manifest.versionCode && ready.sha256 == manifest.sha256 && files.apk.exists() -> {
                save(record.copy(lastChecked = now))
                true
            }
            else -> download(manifest, now)
        }
    }

    private suspend fun download(manifest: UpdateManifest, now: Instant): Boolean {
        files.deleteApks()
        save(UpdateRecord(record.lastChecked, ready = null))
        var shown = 0f
        _status.value = UpdateStatus.Downloading(manifest.versionName, 0f)
        val error = downloader.download(manifest.apkUrl, files.partial) { progress ->
            // About a hundred updates per download, not one per buffer.
            if (progress - shown >= PROGRESS_STEP || progress >= 1f) {
                shown = progress
                _status.value = UpdateStatus.Downloading(manifest.versionName, progress)
            }
        }
        if (error != null || !files.partial.exists() || files.partial.sha256Hex() != manifest.sha256) {
            files.deleteApks()
            save(record) // Back to up to date; the schedule retries soon, still quietly.
            return false
        }
        files.promotePartial()
        save(UpdateRecord(now, ReadyApk(manifest.versionCode, manifest.versionName, manifest.sha256)))
        return true
    }

    private fun upToDate(now: Instant): Boolean {
        if (record.ready != null) files.deleteApks()
        save(UpdateRecord(now, ready = null))
        return true
    }

    private fun save(new: UpdateRecord) {
        record = new
        files.write(new)
        _status.value = statusOf(new)
    }

    /**
     * A leftover partial download is dropped. A ready APK for a version already installed (the update
     * went through) or missing on disk is deleted.
     */
    private fun restore(): UpdateRecord {
        files.partial.delete()
        val stored = files.read()
        val ready = stored.ready
        if (ready != null && (ready.versionCode <= installedVersionCode || !files.apk.exists())) {
            files.deleteApks()
            return stored.copy(ready = null).also(files::write)
        }
        if (ready == null) files.apk.delete() // A stray APK nobody vouches for.
        return stored
    }

    private companion object {
        const val HTTP_NOT_FOUND = 404
        const val PROGRESS_STEP = 0.01f

        fun statusOf(record: UpdateRecord): UpdateStatus =
            record.ready?.let { UpdateStatus.ReadyToInstall(it.versionName) } ?: UpdateStatus.UpToDate(record.lastChecked)
    }
}
