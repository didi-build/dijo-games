package build.didi.dijo.tv.core.update

/** Where a "Check for updates" press is: nothing pressed, checking, or showing the result. */
enum class CheckPhase { IDLE, CHECKING, UP_TO_DATE, FAILED }

/**
 * The launcher's "Check for updates" chip label, or null to hide it because the "Update ready"
 * pill has taken its place. A download in progress shows wherever it was started from (the
 * schedule or the button), so the button never claims "Up to date" while one is running.
 */
fun checkButtonLabel(status: UpdateStatus, phase: CheckPhase): String? = when {
    status is UpdateStatus.ReadyToInstall -> null
    status is UpdateStatus.Downloading -> "Downloading ${(status.progress * 100).toInt()}%"
    phase == CheckPhase.CHECKING -> "Checking…"
    phase == CheckPhase.UP_TO_DATE -> "Up to date"
    phase == CheckPhase.FAILED -> "Couldn't check, try again"
    else -> "Check for updates"
}
