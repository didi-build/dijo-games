package build.didi.dijo.tv.core.music

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Fades and play/pause on virtual time, against a recording player. */
@OptIn(ExperimentalCoroutinesApi::class)
class LauncherMusicTest {
    /** Past any fade. (advanceUntilIdle ignores backgroundScope, where the fades run.) */
    private fun TestScope.settle() = advanceTimeBy(5_000)

    private class FakePlayer : MusicPlayer {
        var playing = false
        var released = false
        val volumes = mutableListOf<Float>()
        val volume get() = volumes.lastOrNull() ?: 1f
        override fun play() { playing = true }
        override fun pause() { playing = false }
        override fun setVolume(volume: Float) { volumes += volume }
        override fun release() { released = true }
    }

    @Test fun `showing the launcher starts silent and fades up to the quiet level`() = runTest {
        val player = FakePlayer()
        val music = LauncherMusic(player, backgroundScope)
        music.onShown()
        assertTrue(player.playing)
        assertEquals(0f, player.volumes.first())
        advanceTimeBy(750)
        assertTrue(player.volume > 0f && player.volume < LauncherMusic.VOLUME)
        settle()
        assertEquals(LauncherMusic.VOLUME, player.volume)
        assertTrue(player.volumes.all { it <= LauncherMusic.VOLUME })
    }

    @Test fun `the music stays well below full volume`() {
        assertTrue(LauncherMusic.VOLUME <= 0.2f)
    }

    @Test fun `hiding the launcher fades out, then pauses`() = runTest {
        val player = FakePlayer()
        val music = LauncherMusic(player, backgroundScope)
        music.onShown(); settle()
        music.onHidden()
        advanceTimeBy(200)
        assertTrue(player.playing)
        settle()
        assertEquals(0f, player.volume)
        assertTrue(!player.playing)
    }

    @Test fun `coming back mid fade-out picks up from the current level, with no jump`() = runTest {
        val player = FakePlayer()
        val music = LauncherMusic(player, backgroundScope)
        music.onShown(); settle()
        music.onHidden(); advanceTimeBy(200)
        val mid = player.volume
        music.onShown()
        assertEquals(mid, player.volume)
        settle()
        assertTrue(player.playing)
        assertEquals(LauncherMusic.VOLUME, player.volume)
    }

    @Test fun `a game lowers the music to the game level and back, without stopping it`() = runTest {
        val player = FakePlayer()
        val music = LauncherMusic(player, backgroundScope)
        music.onShown(); settle()
        music.setInGame(true)
        advanceTimeBy(500)
        assertTrue(player.volume < LauncherMusic.VOLUME && player.volume > LauncherMusic.GAME_VOLUME) // gliding
        settle()
        assertEquals(LauncherMusic.GAME_VOLUME, player.volume, 1e-6f)
        assertTrue(player.playing)
        music.setInGame(false); settle()
        assertEquals(LauncherMusic.VOLUME, player.volume, 1e-6f)
    }

    @Test fun `opening the app during a game fades up to the game level only`() = runTest {
        val player = FakePlayer()
        val music = LauncherMusic(player, backgroundScope)
        music.setInGame(true)
        assertTrue(!player.playing) // hidden: nothing starts
        music.onShown(); settle()
        assertEquals(LauncherMusic.GAME_VOLUME, player.volume, 1e-6f)
        assertTrue(player.volumes.all { it <= LauncherMusic.GAME_VOLUME + 1e-6f })
    }

    @Test fun `a tutorial's voice dips the music, then it comes back to the game level`() = runTest {
        val player = FakePlayer()
        val music = LauncherMusic(player, backgroundScope)
        music.setInGame(true)
        music.onShown(); settle()
        music.setUnderVoice(true)
        advanceTimeBy(LauncherMusic.VOICE_DIP_MS + 100)
        assertEquals(LauncherMusic.VOICE_VOLUME, player.volume, 0.0001f)
        assertTrue(player.playing)
        music.setUnderVoice(false); settle()
        assertEquals(LauncherMusic.GAME_VOLUME, player.volume)
    }

    @Test fun `release stops any fade and frees the player`() = runTest {
        val player = FakePlayer()
        val music = LauncherMusic(player, backgroundScope)
        music.onShown()
        music.release()
        val count = player.volumes.size
        settle()
        assertTrue(player.released)
        assertEquals(count, player.volumes.size)
    }
}
