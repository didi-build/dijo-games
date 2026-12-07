package build.didi.dijo.tv.core.update

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.time.Instant
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals

/** The check schedule on virtual time: at start, every 12 h, offline, failures. */
@OptIn(ExperimentalCoroutinesApi::class)
class UpdateSyncTest {
    private val hour = 3_600_000L
    private val minute = 60_000L

    private val noJitter = object : Random() {
        override fun nextBits(bitCount: Int) = 0
        override fun nextDouble(from: Double, until: Double) = 0.0
    }

    private class FakeChecker(private val clock: () -> Instant, override var lastChecked: Instant?) : UpdateChecker {
        var calls = 0
        var ok = true
        override suspend fun check(): Boolean {
            calls++
            if (ok) lastChecked = clock()
            return ok
        }
    }

    private fun TestScope.setup(networkUp: Boolean = true, checkedHoursAgo: Long? = null): Triple<FakeChecker, MutableStateFlow<Boolean>, UpdateSync> {
        val clock = { Instant.ofEpochMilli(testScheduler.currentTime) }
        val checker = FakeChecker(clock, checkedHoursAgo?.let { Instant.ofEpochMilli(testScheduler.currentTime - it * hour) })
        val network = MutableStateFlow(networkUp)
        return Triple(checker, network, UpdateSync(checker, network, clock = clock, random = noJitter))
    }

    @Test fun `checks at start even if the last check was an hour ago, then every 12 hours`() = runTest {
        val (checker, _, sync) = setup(checkedHoursAgo = 1)
        val job = launch { sync.run() }
        runCurrent()
        assertEquals(1, checker.calls)
        advanceTimeBy(12 * hour - 1); runCurrent()
        assertEquals(1, checker.calls)
        advanceTimeBy(1); runCurrent()
        assertEquals(2, checker.calls)
        advanceTimeBy(12 * hour); runCurrent()
        assertEquals(3, checker.calls)
        job.cancel()
    }

    @Test fun `offline at start, checks as soon as the network is up`() = runTest {
        val (checker, network, sync) = setup(networkUp = false)
        val job = launch { sync.run() }
        advanceTimeBy(48 * hour); runCurrent()
        assertEquals(0, checker.calls)
        network.value = true
        runCurrent()
        assertEquals(1, checker.calls)
        job.cancel()
    }

    @Test fun `going offline pauses, coming back waits for the rest of the 12 hours`() = runTest {
        val (checker, network, sync) = setup()
        val job = launch { sync.run() }
        runCurrent()
        assertEquals(1, checker.calls)
        advanceTimeBy(2 * hour); network.value = false; runCurrent()
        advanceTimeBy(20 * hour); runCurrent()
        assertEquals(1, checker.calls, "nothing while offline, even past 12 h")
        network.value = true; runCurrent()
        assertEquals(2, checker.calls, "22 h since the last success: due at once")
        advanceTimeBy(1 * hour); network.value = false; runCurrent()
        network.value = true; runCurrent()
        assertEquals(2, checker.calls, "1 h since the last success: not due")
        advanceTimeBy(11 * hour - 1); runCurrent()
        assertEquals(2, checker.calls)
        advanceTimeBy(1); runCurrent()
        assertEquals(3, checker.calls)
        job.cancel()
    }

    @Test fun `failures retry with backoff, then the 12 hour schedule resumes`() = runTest {
        val (checker, _, sync) = setup()
        checker.ok = false
        val job = launch { sync.run() }
        runCurrent()
        assertEquals(1, checker.calls)
        advanceTimeBy(30_000 - 1); runCurrent()
        assertEquals(1, checker.calls)
        advanceTimeBy(1); runCurrent()
        assertEquals(2, checker.calls, "first retry after 30 s")
        advanceTimeBy(1 * minute); runCurrent()
        assertEquals(3, checker.calls, "then 1 min")
        advanceTimeBy(2 * minute); runCurrent()
        assertEquals(4, checker.calls, "then 2 min")
        checker.ok = true
        advanceTimeBy(5 * minute); runCurrent()
        assertEquals(5, checker.calls, "then 5 min, which succeeds")
        advanceTimeBy(12 * hour - 1); runCurrent()
        assertEquals(5, checker.calls)
        advanceTimeBy(1); runCurrent()
        assertEquals(6, checker.calls, "back on 12 h")
        job.cancel()
    }

    @Test fun `failed start check, a reconnect retries at once`() = runTest {
        val (checker, network, sync) = setup()
        checker.ok = false
        val job = launch { sync.run() }
        runCurrent()
        network.value = false; runCurrent()
        checker.ok = true
        network.value = true; runCurrent()
        assertEquals(2, checker.calls)
        job.cancel()
    }

    @Test fun `backoff steps and ceiling`() {
        val steps = (1..7).map { Backoff.delayAfter(it, noJitter).seconds }
        assertEquals(listOf(30L, 60, 120, 300, 900, 1800, 1800), steps)
    }

    @Test fun `reopening the app checks unless one succeeded in the last 30 minutes`() {
        val now = Instant.parse("2026-12-24T20:00:00Z")
        assertEquals(true, UpdateSync.dueOnOpen(null, now))
        assertEquals(false, UpdateSync.dueOnOpen(now.minusSeconds(29 * 60), now))
        assertEquals(true, UpdateSync.dueOnOpen(now.minusSeconds(30 * 60), now))
    }
}
