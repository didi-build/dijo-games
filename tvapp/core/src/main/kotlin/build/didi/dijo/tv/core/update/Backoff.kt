package build.didi.dijo.tv.core.update

import java.time.Duration
import kotlin.random.Random

/**
 * Retry delays after consecutive failures (same as dijo-tv): 30 s, 1, 2, 5, 15 min, then every
 * 30 min, each with up to 10% jitter.
 */
object Backoff {
    private val steps: List<Duration> = listOf(
        Duration.ofSeconds(30), Duration.ofMinutes(1), Duration.ofMinutes(2), Duration.ofMinutes(5), Duration.ofMinutes(15),
    )
    val ceiling: Duration = Duration.ofMinutes(30)
    private const val JITTER = 0.10

    /** The wait before the next try after [failures] failures in a row (1 = the first failure). */
    fun delayAfter(failures: Int, random: Random = Random.Default): Duration {
        require(failures >= 1) { "failures starts at 1" }
        val base = steps.getOrNull(failures - 1) ?: ceiling
        val factor = 1.0 + random.nextDouble(-JITTER, JITTER)
        return Duration.ofMillis((base.toMillis() * factor).toLong())
    }
}
