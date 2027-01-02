package build.didi.dijo.tv.sound

import android.content.Context
import build.didi.dijo.tv.core.game.tv.GameCue
import android.media.AudioAttributes
import android.media.SoundPool
import androidx.compose.runtime.staticCompositionLocalOf
import build.didi.dijo.tv.R

/** The launcher and game page's little sounds (D34). Screens play them through [LocalUiSounds]. */
interface UiSounds {
    /** Moving onto the game at [index]: a "bloop" whose note rises through the list. */
    fun move(index: Int)
    fun ok()
    fun back()
    fun open()
    fun close()
    /** A game moving on (D38): a whoosh, pop, ding, buzz or sparkle. */
    fun cue(cue: GameCue) {}
}

/** The sound file (res/raw, by scripts/render-game-sounds.py) each game cue plays. */
fun GameCue.sound(): String = when (this) {
    GameCue.START -> "sfx_whoosh_big"
    GameCue.ROUND_IN -> "sfx_whoosh"
    GameCue.ANSWER_IN -> "sfx_pop"
    GameCue.REVEAL -> "sfx_ding"
    GameCue.BUSTED -> "sfx_buzz"
    GameCue.REACTION -> "sfx_pop_hi"
    GameCue.WINNER -> "sfx_sparkle"
    GameCue.COUNTDOWN -> "sfx_beep"
    GameCue.COUNTDOWN_LAST -> "sfx_beep_last"
}

/** No sounds (tests, previews, or muted). */
val LocalUiSounds = staticCompositionLocalOf<UiSounds?> { null }

/**
 * [UiSounds] from res/raw (rendered by scripts/render-sounds.mjs) through a [SoundPool]; silent
 * while [enabled] says no (the music button mutes these too).
 */
class PoolUiSounds(context: Context, private val enabled: () -> Boolean) : UiSounds {
    private val pool = SoundPool.Builder().setMaxStreams(6)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
        .build()
    private val moves = listOf(
        R.raw.sfx_move_0, R.raw.sfx_move_1, R.raw.sfx_move_2, R.raw.sfx_move_3,
        R.raw.sfx_move_4, R.raw.sfx_move_5, R.raw.sfx_move_6, R.raw.sfx_move_7,
    ).map { pool.load(context, it, 1) }
    private val okId = pool.load(context, R.raw.sfx_ok, 1)
    private val backId = pool.load(context, R.raw.sfx_back, 1)
    private val openId = pool.load(context, R.raw.sfx_open, 1)
    private val closeId = pool.load(context, R.raw.sfx_close, 1)
    private val cues = mapOf(
        GameCue.START to R.raw.sfx_whoosh_big, GameCue.ROUND_IN to R.raw.sfx_whoosh, GameCue.ANSWER_IN to R.raw.sfx_pop,
        GameCue.REVEAL to R.raw.sfx_ding, GameCue.BUSTED to R.raw.sfx_buzz, GameCue.REACTION to R.raw.sfx_pop_hi,
        GameCue.WINNER to R.raw.sfx_sparkle, GameCue.COUNTDOWN to R.raw.sfx_beep, GameCue.COUNTDOWN_LAST to R.raw.sfx_beep_last,
    ).mapValues { (_, res) -> pool.load(context, res, 1) }

    private fun play(id: Int) { if (enabled()) pool.play(id, VOLUME, VOLUME, 1, 0, 1f) }
    override fun move(index: Int) = play(moves[index.mod(moves.size)])
    override fun ok() = play(okId)
    override fun back() = play(backId)
    override fun open() = play(openId)
    override fun close() = play(closeId)
    override fun cue(cue: GameCue) = play(cues.getValue(cue))

    fun release() = pool.release()

    private companion object { const val VOLUME = 0.7f }
}
