package build.didi.dijo.tv.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import build.didi.dijo.tv.core.game.GameLibrary
import build.didi.dijo.tv.core.game.night.Night
import build.didi.dijo.tv.core.game.tv.TvState
import build.didi.dijo.tv.core.tutorial.Cast
import build.didi.dijo.tv.core.tutorial.CueTimes
import build.didi.dijo.tv.core.tutorial.Tutorials
import build.didi.dijo.tv.core.tutorial.VoiceManifest
import build.didi.dijo.tv.ui.preview.LocalNarrator
import build.didi.dijo.tv.ui.preview.Narrator
import kotlinx.coroutines.delay
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Not a check: records a game's lobby tutorial as video frames, to see and hear it before it
 * ships. Runs only when asked: `tvapp/scripts/tutorial-video.sh <game>` (which also lays the
 * voice and music under it). Each beat waits for its recorded clip's length from the voice
 * manifest; a line with no clip (or a stale one) is timed as the TV's own voice would read it, so
 * a script can be watched before it's recorded. Writes JPEG frames at 31.25 fps plus `events.txt`
 * (when the tutorial opened, each clip started, the voice ended).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi", sdk = [34], application = android.app.Application::class)
@OptIn(ExperimentalTestApi::class)
class TutorialVideoTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun `record a tutorial`() {
        val gameId = System.getProperty("tutorialVideo")
        assumeTrue("run with -PtutorialVideo=<game>", gameId != null)
        val tutorial = Tutorials.of(gameId!!) ?: error("no tutorial for $gameId (add one in core/tutorial/Tutorials.kt)")
        val voiceDir = File(System.getProperty("voiceDir") ?: "src/main/assets/voice")
        val manifest = File(voiceDir, "manifest.json").takeIf { it.exists() }?.let { VoiceManifest.parse(it.readText()) }
        fun clipOf(beat: Int) = manifest?.clipFor(gameId, beat, tutorial.beats[beat].narration)?.takeIf { File(voiceDir, VoiceManifest.clipName(gameId, beat)).exists() }
        /** How long a line takes: its clip, or as the TV's own voice would read it. */
        fun lineMs(beat: Int) = clipOf(beat)?.durationMs
            ?: (tutorial.beats[beat].narration.split(' ').size * CueTimes.ESTIMATED_MS_PER_WORD + 300)
        val out = File(System.getProperty("videoDir")!!).apply { deleteRecursively(); mkdirs() }
        val events = StringBuilder()
        fun now() = compose.mainClock.currentTime

        val night = Night { 1_000_000L }
        Cast.entries.forEach { night.join(it.label, it.character) }
        val games = GameLibrary.fromDir(File(System.getProperty("gamesDir") ?: "../../games")).playable
        night.pickGame(games.first { it.id == gameId })
        Cast.entries.take(3).forEach { night.optIn(it.label.lowercase(), true) }
        val tv = TvState.of(night)

        val narrator = object : Narrator {
            override suspend fun speak(gameId: String, beat: Int, text: String) {
                // Only a recorded clip is played under the video; other lines are timed but silent.
                if (clipOf(beat) != null) events.append("clip ${now()} ${VoiceManifest.clipName(gameId, beat)}\n")
                delay(lineMs(beat))
            }
            override fun stop() {}
            override fun cues(gameId: String, beat: Int, text: String) = clipOf(beat)?.let { CueTimes(text, it.wordStarts) }
        }
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CompositionLocalProvider(LocalNarrator provides narrator) {
                TvApp(
                    tv = tv, games = games, joinUrl = "http://192.168.1.24:8090/", joinAddress = "192.168.1.24:8090",
                    now = 1_000_000L, musicOn = true, update = UpdateUi(null, null),
                    actions = TvActions({}, {}, {}, {}, {}, {}, onVoice = { events.append("voice ${now()} $it\n") }),
                )
            }
        }
        events.append("start ${now()}\n")
        var frame = 0
        val view = compose.activity.window.decorView
        fun shoot(ms: Long) {
            var left = ms
            while (left > 0) {
                compose.runOnUiThread { Snapshot.sendApplyNotifications() }
                compose.mainClock.advanceTimeBy(FRAME_MS)
                left -= FRAME_MS
                val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                compose.runOnUiThread { view.draw(Canvas(bmp)) }
                File(out, "frame-%05d.jpg".format(frame++)).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
                bmp.recycle()
            }
        }
        shoot(1_800) // the lobby, How to play focused
        compose.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        events.append("ok ${now()}\n")
        // Shoot until the tutorial hands back to the lobby, then a moment of the lobby.
        var guard = tutorial.beats.indices.sumOf { maxOf(tutorial.beats[it].millis, lineMs(it) + 1_500) + 400 } + 5_000
        while (!events.contains("voice ") || !events.lines().any { it.startsWith("voice ") && it.endsWith("false") }) {
            shoot(FRAME_MS)
            guard -= FRAME_MS
            check(guard > 0) { "the tutorial never ended" }
        }
        shoot(2_000)
        File(out, "events.txt").writeText(events.toString())
    }

    private companion object {
        /** Robolectric's frame clock ticks in 16 ms steps; 2 of them make a 31.25 fps video. */
        const val FRAME_MS = 32L
    }
}
