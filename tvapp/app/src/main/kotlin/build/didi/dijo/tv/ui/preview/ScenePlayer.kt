package build.didi.dijo.tv.ui.preview

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.rememberTextMeasurer
import build.didi.dijo.tv.core.tutorial.Beat
import build.didi.dijo.tv.core.tutorial.Tutorial
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Reads a tutorial's captions aloud (D33): a recorded clip when the APK has one, else the TV's
 * own voice. [speak] returns when the line has been read (or straight away if it can't be).
 */
interface Narrator {
    suspend fun speak(gameId: String, beat: Int, text: String)
    fun stop()
}

/** The voice for tutorials; null means silent (no voice, or the music toggle is off). */
val LocalNarrator = compositionLocalOf<Narrator?> { null }

/** Which beat is showing and how far into it we are (ms, on the frame clock). */
@Stable
class BeatClock(val tutorial: Tutorial) {
    var index by mutableIntStateOf(0)
        internal set
    var elapsed by mutableLongStateOf(0L)
        internal set
    val beat: Beat get() = tutorial.beats[index]
    /** How far through the current beat, 0 to 1 (for its progress bar). */
    val fraction: Float get() = (elapsed.toFloat() / beat.millis).coerceIn(0f, 1f)
}

/**
 * Runs [tutorial] beat by beat: each beat stays at least its own length and, with a [narrator],
 * until its caption has been read. Then the next; at the end it starts over ([loop]) or calls [onEnd].
 */
@Composable
fun rememberBeatClock(tutorial: Tutorial, loop: Boolean, narrator: Narrator? = null, onEnd: () -> Unit = {}): BeatClock {
    val clock = remember(tutorial) { BeatClock(tutorial) }
    val end by rememberUpdatedState(onEnd)
    LaunchedEffect(tutorial, narrator) {
        var beatStart = withFrameMillis { it }
        launch { while (true) withFrameMillis { clock.elapsed = it - beatStart } }
        var i = 0
        while (true) {
            clock.index = i
            beatStart = withFrameMillis { it }
            clock.elapsed = 0
            val beat = tutorial.beats[i]
            coroutineScope {
                val shortest = async { delay(beat.millis) }
                if (narrator != null) {
                    // A voice that never finishes mustn't hold the tutorial up.
                    withTimeoutOrNull(beat.millis * 3) { narrator.speak(tutorial.gameId, i, beat.caption) }
                }
                shortest.await()
            }
            if (narrator != null) delay(VOICE_GAP_MS)
            i++
            if (i == tutorial.beats.size) {
                if (!loop) { narrator?.stop(); end(); return@LaunchedEffect }
                i = 0
            }
        }
    }
    return clock
}

/** A breath between one spoken line and the next. */
private const val VOICE_GAP_MS = 350L

/**
 * Where the 1600 x 900 stage sits in its box: stage x 800 at [centreX] of the width, stage y 0 at
 * [top] of the height, and the stage's full height spans [height] of the box's height.
 */
data class StageFrame(val centreX: Float, val top: Float, val height: Float) {
    companion object {
        /** Behind the launcher: left of the game list, above the title (the description steps aside while it plays). */
        val Launcher = StageFrame(centreX = 0.351f, top = 0.15f, height = 0.68f)
        /** The lobby tutorial: centred, above the caption. */
        val Tutorial = StageFrame(centreX = 0.5f, top = 0.03f, height = 0.86f)
    }
}

/** The current beat of [clock], acted out. */
@Composable
fun ScenePicture(clock: BeatClock, frame: StageFrame, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer(cacheSize = 96)
    Canvas(modifier) {
        val k = size.height * frame.height / StagePainter.HEIGHT
        translate(size.width * frame.centreX - StagePainter.CENTRE * k, size.height * frame.top) {
            scale(k, k, pivot = Offset.Zero) {
                with(StagePainter(measurer, clock.beat.scene, clock.elapsed, clock.beat.millis)) { paint() }
            }
        }
    }
}
