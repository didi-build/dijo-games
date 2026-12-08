package build.didi.dijo.tv.core.music

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The bits of a looping audio player that [LauncherMusic] drives (MediaPlayer on the TV). */
interface MusicPlayer {
    fun play()
    fun pause()
    /** Linear gain, 0 (silent) to 1 (the file's own level). */
    fun setVolume(volume: Float)
    fun release()
}

/**
 * Background music for the launcher: fades in when the launcher shows, fades out and pauses
 * when it doesn't (a game opened, Home pressed). Played well below full level so it sits under
 * the room rather than over it.
 */
class LauncherMusic(
    private val player: MusicPlayer,
    private val scope: CoroutineScope,
    val volume: Float = VOLUME,
    private val fadeInMs: Long = 1_500,
    private val fadeOutMs: Long = 400,
) {
    private var level = 0f
    private var fade: Job? = null

    fun onShown() {
        fade?.cancel()
        player.setVolume(level)
        player.play()
        fade = scope.launch { rampTo(volume, fadeInMs) }
    }

    fun onHidden() {
        fade?.cancel()
        fade = scope.launch {
            rampTo(0f, fadeOutMs)
            player.pause()
        }
    }

    fun release() {
        fade?.cancel()
        player.release()
    }

    /** Linear ramp from the current level, in [STEP_MS] steps; a cancelled ramp keeps its level. */
    private suspend fun rampTo(target: Float, durationMs: Long) {
        val start = level
        val steps = (durationMs / STEP_MS).coerceAtLeast(1)
        for (i in 1..steps) {
            delay(STEP_MS)
            level = start + (target - start) * i / steps
            player.setVolume(level)
        }
    }

    companion object {
        /** About -16 dB: clearly there, never in the way. */
        const val VOLUME = 0.15f
        const val STEP_MS = 50L
    }
}
