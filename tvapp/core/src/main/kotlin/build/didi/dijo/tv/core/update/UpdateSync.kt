package build.didi.dijo.tv.core.update

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import java.time.Duration
import java.time.Instant
import kotlin.random.Random

/**
 * When updates are checked, for as long as [run] is collected (the app runs it for the whole process):
 * - **at start**, as soon as the network is up, however recent the last check was (Dijo Games is
 *   only open on game nights, so this is the check that matters most);
 * - then every [interval] (12 h) while the app runs;
 * - after a failure, sooner, with backoff (30 s, 1, 2, 5, 15 min, then 30 min);
 * - never while offline. Coming back online checks at once if nothing has succeeded since start,
 *   otherwise when the interval since the last success is up.
 */
class UpdateSync(
    private val checker: UpdateChecker,
    private val networkUp: Flow<Boolean>,
    private val interval: Duration = Duration.ofHours(12),
    private val clock: () -> Instant = Instant::now,
    private val random: Random = Random.Default,
) {
    suspend fun run() {
        var succeededSinceStart = false
        networkUp.distinctUntilChanged().collectLatest { up ->
            if (!up) return@collectLatest // Offline: paused until the network returns.
            var failures = 0
            var wait = if (succeededSinceStart) dueIn() else Duration.ZERO
            while (true) {
                delay(wait.toMillis())
                val ok = checker.check()
                if (ok) succeededSinceStart = true
                failures = if (ok) 0 else failures + 1
                wait = if (ok) interval else Backoff.delayAfter(failures, random)
            }
        }
    }

    private fun dueIn(): Duration {
        val last = checker.lastChecked ?: return Duration.ZERO
        val left = interval - Duration.between(last, clock())
        return if (left.isNegative) Duration.ZERO else left
    }

    companion object {
        /** Reopening the app checks again unless a check succeeded in the last [gap]. */
        fun dueOnOpen(lastChecked: Instant?, now: Instant, gap: Duration = Duration.ofMinutes(30)): Boolean =
            lastChecked == null || Duration.between(lastChecked, now) >= gap
    }
}
