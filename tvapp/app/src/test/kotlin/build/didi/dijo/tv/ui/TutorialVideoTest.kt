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
import build.didi.dijo.tv.core.game.night.Character
import build.didi.dijo.tv.core.game.night.Night
import build.didi.dijo.tv.core.game.tv.TvState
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
 * ships. Runs only when asked (`-PtutorialVideo=imposter -PvoiceDir=<clips>`): each beat waits
 * for its clip's real length (from `durations.txt` in the clips folder, "name seconds" lines).
 * Writes JPEG frames at 30 fps plus `events.txt` (when the tutorial opened, each clip started,
 * the voice ended) for scripts to lay the audio under.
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
        val tutorial = Tutorials.of(gameId!!)!!
        val manifest = System.getProperty("voiceDir")?.let { File(it, "manifest.json") }?.takeIf { it.exists() }?.let { VoiceManifest.parse(it.readText()) }
        val durations = System.getProperty("voiceDir")?.let { File(it, "durations.txt") }?.takeIf { it.exists() }?.readLines()
            ?.associate { line -> line.split(" ").let { it[0] to (it[1].toDouble() * 1000).toLong() } }.orEmpty()
        val out = File(System.getProperty("videoDir")!!).apply { deleteRecursively(); mkdirs() }
        val events = StringBuilder()
        fun now() = compose.mainClock.currentTime

        val night = Night { 1_000_000L }
        listOf(
            Triple("Ama", "iris", "cat" to "happy"), Triple("Kwesi", "sky", "square" to "cool"),
            Triple("Leo", "mint", "ghost" to "silly"), Triple("Maya", "mango", "round" to "pleading"),
        ).forEach { (n, c, sf) -> night.join(n, Character(c, sf.first, sf.second)) }
        val games = GameLibrary.fromDir(File(System.getProperty("gamesDir") ?: "../../games")).playable
        night.pickGame(games.first { it.id == gameId })
        listOf("ama", "kwesi", "leo").forEach { night.optIn(it, true) }
        val tv = TvState.of(night)

        val narrator = object : Narrator {
            override suspend fun speak(gameId: String, beat: Int, text: String) {
                val clip = "$gameId-${beat + 1}.mp3"
                events.append("clip ${now()} $clip\n")
                delay(durations[clip] ?: 3_000L)
            }
            override fun stop() {}
            override fun cues(gameId: String, beat: Int, text: String) =
                manifest?.clipFor(gameId, beat, text)?.let { CueTimes(text, it.wordStarts) }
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
        val start = now()
        events.append("start $start\n")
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
        // Long enough for every beat at its clip's length, then back to the lobby.
        val longest = tutorial.beats.indices.sumOf { maxOf(tutorial.beats[it].millis, (durations["$gameId-${it + 1}.mp3"] ?: 0L) + 1_500) + 350 }
        shoot(longest + 2_500)
        File(out, "events.txt").writeText(events.toString())
        File(out, "fps.txt").writeText("${1000.0 / FRAME_MS}\n")
    }

    private companion object {
        /** Robolectric's frame clock ticks in 16 ms steps; 2 of them make a ~30 fps video. */
        const val FRAME_MS = 32L
    }
}
