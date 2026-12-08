package build.didi.dijo.tv.music

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import build.didi.dijo.tv.R
import build.didi.dijo.tv.core.music.MusicPlayer

/**
 * The launcher's track (res/raw/launcher_music.ogg, "Jump" by ThePixel, CC0), looped by
 * MediaPlayer. OGG loops gaplessly on Android, MP3 would not. Returns null if the device can't
 * open it: the launcher then simply runs without music.
 */
class MediaPlayerMusic private constructor(private val mp: MediaPlayer) : MusicPlayer {
    override fun play() { if (!mp.isPlaying) mp.start() }
    override fun pause() { if (mp.isPlaying) mp.pause() }
    override fun setVolume(volume: Float) = mp.setVolume(volume, volume)
    override fun release() = mp.release()

    companion object {
        fun create(context: Context): MediaPlayerMusic? = runCatching {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
            MediaPlayer.create(context, R.raw.launcher_music, attrs, 0)?.apply { isLooping = true }
        }.getOrNull()?.let(::MediaPlayerMusic)
    }
}
