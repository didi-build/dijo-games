package build.didi.dijo.tv.ui.preview

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.rememberTextMeasurer
import build.didi.dijo.tv.core.tutorial.Beat
import build.didi.dijo.tv.core.tutorial.CueTimes
import build.didi.dijo.tv.core.tutorial.Pose
import build.didi.dijo.tv.core.tutorial.Tutorial
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Reads a tutorial's narration aloud (D33): a recorded clip when the APK has one, else the TV's
 * own voice. [speak] returns when the line has been read (or straight away if it can't be).
 */
interface Narrator {
    suspend fun speak(gameId: String, beat: Int, text: String)
    fun stop()
    /** When each word of [text] will be said, if known (a recorded clip); null: estimate it. */
    fun cues(gameId: String, beat: Int, text: String): CueTimes? = null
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
    /** Time since the tutorial started, on one clock across beats (for motion that mustn't jump). */
    var total by mutableLongStateOf(0L)
        internal set
    /** When the current beat's cue words are said; null without a voice (cues ignored). */
    var cues by mutableStateOf<CueTimes?>(null)
        internal set
    /** The beat before, fading out for [CROSSFADE_MS] as this one starts: how it looked as it ended. */
    var previous by mutableStateOf<Ended?>(null)
        internal set

    class Ended(val beat: Beat, val elapsed: Long, val cues: CueTimes?)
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
        val runStart = beatStart
        launch { while (true) withFrameMillis { clock.elapsed = it - beatStart; clock.total = it - runStart } }
        var i = 0
        while (true) {
            val beat = tutorial.beats[i]
            val cues = narrator?.let { it.cues(tutorial.gameId, i, beat.narration) ?: CueTimes.estimate(beat.narration) }
            // Switch beats in one go, inside a frame: the new scene must never be drawn at the old
            // scene's time (that showed its last frame for a moment before it played).
            withFrameMillis { frame ->
                if (clock.index != i || clock.elapsed > 0) clock.previous = BeatClock.Ended(clock.beat, clock.elapsed, clock.cues)
                beatStart = frame
                clock.index = i
                clock.cues = cues
                clock.elapsed = 0
            }
            // Long enough for the last cued moment to land and be seen.
            val lastCue = cues?.let { c -> (beat.scene.cues.values + listOfNotNull(beat.scene.poseCue)).mapNotNull(c::at).maxOrNull() } ?: 0
            coroutineScope {
                val shortest = async { delay(maxOf(beat.millis, lastCue + 1_200)) }
                if (narrator != null) {
                    // A voice that never finishes mustn't hold the tutorial up.
                    withTimeoutOrNull(beat.millis * 3) { narrator.speak(tutorial.gameId, i, beat.narration) }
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
private const val VOICE_GAP_MS = 300L

/** How long the beat before takes to fade out under the new one. */
const val CROSSFADE_MS = 260L

/**
 * Where the 1600 x 900 stage sits in its box: stage x 800 at [centreX] of the width, stage y 0 at
 * [top] of the height, and the stage's full height spans [height] of the box's height.
 */
data class StageFrame(val centreX: Float, val top: Float, val height: Float) {
    companion object {
        /** Behind the launcher: left of the game list, above the title (the description steps aside while it plays). */
        val Launcher = StageFrame(centreX = 0.351f, top = 0.115f, height = 0.68f)
        /** The lobby tutorial: centred, above the caption. */
        val Tutorial = StageFrame(centreX = 0.5f, top = 0.03f, height = 0.86f)
    }
}

/** The current beat of [clock], acted out. */
@Composable
fun ScenePicture(clock: BeatClock, frame: StageFrame, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer(cacheSize = 96)
    val liveClock = build.didi.dijo.tv.ui.LocalLiveClock.current
    Canvas(modifier) {
        val live = liveClock?.value
        val k = size.height * frame.height / StagePainter.HEIGHT
        translate(size.width * frame.centreX - StagePainter.CENTRE * k, size.height * frame.top) {
            scale(k, k, pivot = Offset.Zero) {
                // The beat before fades out (its marks and centre stage; the cast stay put) as this one starts.
                val before = clock.previous?.takeIf { clock.elapsed < CROSSFADE_MS }
                if (before != null) {
                    val fade = 1f - clock.elapsed.toFloat() / CROSSFADE_MS
                    drawIntoCanvas { it.saveLayer(Rect(-400f, -400f, StagePainter.WIDTH + 400f, StagePainter.HEIGHT + 400f), Paint().apply { alpha = fade }) }
                    val keep = clock.beat.scene.let { s -> s.parts.take(s.carried) }
                    with(StagePainter(measurer, before.beat.scene, before.elapsed, before.beat.millis, before.cues?.let { c -> c::at }, outgoing = keep)) { paint() }
                    drawIntoCanvas { it.restore() }
                }
                val cues = clock.cues
                val poseBefore = clock.previous?.beat?.scene?.pose ?: Pose()
                with(StagePainter(measurer, clock.beat.scene, clock.elapsed, clock.beat.millis, cues?.let { c -> c::at }, poseBefore = poseBefore, now = clock.total, live = live)) { paint() }
            }
        }
    }
}
