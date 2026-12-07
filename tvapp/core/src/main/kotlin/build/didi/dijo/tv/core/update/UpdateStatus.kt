package build.didi.dijo.tv.core.update

import java.time.Instant

/** App updates as the launcher sees them (docs/self-update.md). */
sealed interface UpdateStatus {
    /** Nothing newer. [lastChecked] is null before the first successful check. */
    data class UpToDate(val lastChecked: Instant?) : UpdateStatus

    /** A newer version is downloading quietly; [progress] is 0..1. Nothing for anyone to do. */
    data class Downloading(val version: String, val progress: Float) : UpdateStatus

    /** Downloaded and verified: the launcher shows "Update ready" and offers Install. */
    data class ReadyToInstall(val version: String) : UpdateStatus
}
