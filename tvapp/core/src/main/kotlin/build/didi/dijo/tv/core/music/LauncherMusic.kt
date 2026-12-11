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
 * Background music for the app: fades in when the app shows, fades out and pauses when it
 * doesn't (Home pressed, muted). Played well below full level so it sits under the room
 * rather than over it, and lower still during a game ([inGame]), when people are talking.
 */
class LauncherMusic(
    private val player: MusicPlayer,
    private val scope: CoroutineScope,
    val volume: Float = VOLUME,
    val gameVolume: Float = GAME_VOLUME,
    private val fadeInMs: Long = 1_500,
    private val fadeOutMs: Long = 400,
) {
    private var level = 0f
    private var fade: Job? = null
    private var shown = false
    private var inGame = false
    private var underVoice = false
    private val target get() = when {
        underVoice -> VOICE_VOLUME
        inGame -> gameVolume
        else -> volume
    }

    fun onShown() {
        shown = true
        fade?.cancel()
        player.setVolume(level)
        player.play()
        fade = scope.launch { rampTo(target, fadeInMs) }
    }

    /** A game opened or closed: glide to that level if playing (no restart, no jump). */
    fun setInGame(value: Boolean) {
        if (inGame == value) return
        inGame = value
        glide(LEVEL_CHANGE_MS)
    }

    /** A tutorial is reading aloud (D33): dip well under the voice, and come back after. */
    fun setUnderVoice(value: Boolean) {
        if (underVoice == value) return
        underVoice = value
        glide(VOICE_DIP_MS)
    }

    private fun glide(durationMs: Long) {
        if (!shown) return
        fade?.cancel()
        fade = scope.launch { rampTo(target, durationMs) }
    }

    fun onHidden() {
        shown = false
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
        /** During games: about -20 dB, under the talking. */
        const val GAME_VOLUME = 0.10f
        /** Under a tutorial's voice: about -30 dB, there but out of the way. */
        const val VOICE_VOLUME = 0.03f
        const val LEVEL_CHANGE_MS = 1_000L
        const val VOICE_DIP_MS = 400L
        const val STEP_MS = 50L
    }
}
