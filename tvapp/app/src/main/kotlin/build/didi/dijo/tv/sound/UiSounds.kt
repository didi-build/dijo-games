package build.didi.dijo.tv.sound

import android.content.Context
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
}

/** No sounds (tests, previews, or muted). */
val LocalUiSounds = staticCompositionLocalOf<UiSounds?> { null }

/**
 * [UiSounds] from res/raw (rendered by scripts/render-sounds.mjs) through a [SoundPool]; silent
 * while [enabled] says no (the music button mutes these too).
 */
class PoolUiSounds(context: Context, private val enabled: () -> Boolean) : UiSounds {
    private val pool = SoundPool.Builder().setMaxStreams(4)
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

    private fun play(id: Int) { if (enabled()) pool.play(id, VOLUME, VOLUME, 1, 0, 1f) }
    override fun move(index: Int) = play(moves[index.mod(moves.size)])
    override fun ok() = play(okId)
    override fun back() = play(backId)
    override fun open() = play(openId)
    override fun close() = play(closeId)

    fun release() = pool.release()

    private companion object { const val VOLUME = 0.7f }
}
