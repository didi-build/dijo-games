package build.didi.dijo.tv.ui.preview

import androidx.activity.ComponentActivity
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import build.didi.dijo.tv.core.tutorial.Tutorials
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.junit.Assert.assertTrue

/** The beat clock as the screen sees it: what each drawn frame pairs together. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class BeatClockTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun `a new beat is never drawn at the old beat's time`() {
        val tutorial = Tutorials.of("imposter")!!
        val drawn = mutableListOf<Pair<Int, Long>>()
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val clock = rememberBeatClock(tutorial, loop = true)
            // What a frame would draw: the beat and the time into it, read together.
            val now = clock.index to clock.elapsed
            SideEffect { drawn += now }
        }
        repeat((tutorial.silentMillis / 16 + 50).toInt()) { compose.mainClock.advanceTimeByFrame() }

        val firstOfEachBeat = drawn.zipWithNext().filter { (a, b) -> a.first != b.first }.map { it.second }
        assertTrue("every beat was drawn: $firstOfEachBeat", firstOfEachBeat.size >= tutorial.beats.size)
        // The first frame of a beat is at its start, not where the beat before left off.
        firstOfEachBeat.forEach { (beat, elapsed) -> assertTrue("beat ${beat + 1} first drawn $elapsed ms in", elapsed < 50) }
    }
}
