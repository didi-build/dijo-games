package build.didi.dijo.tv.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import build.didi.dijo.tv.core.game.GameLibrary
import build.didi.dijo.tv.core.game.night.Character
import build.didi.dijo.tv.core.game.night.Night
import build.didi.dijo.tv.core.game.tv.TvGame
import build.didi.dijo.tv.core.game.tv.TvState
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Not a check: records each game's page (the lobby) alive, its stage moving and its people
 * breathing, as video frames. Runs only when asked: `tvapp/scripts/lobby-video.sh`, which cuts it
 * into one clip per game. Writes JPEG frames at 31.25 fps plus `events.txt` (when each game starts).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi", sdk = [34], application = android.app.Application::class)
class LobbyVideoTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun `record every game page`() {
        assumeTrue("run with -PlobbyVideo", System.getProperty("lobbyVideo") != null)
        val out = File(System.getProperty("lobbyVideoDir")!!).apply { deleteRecursively(); mkdirs() }
        val catalog = GameLibrary.fromDir(File(System.getProperty("gamesDir") ?: "../../games")).playable
        val night = Night { 1_000_000L }
        listOf("Ama" to Character("iris", "cat", "happy"), "Kwesi" to Character("sky", "square", "cool"), "Leo" to Character("mint", "ghost", "silly"),
            "Maya" to Character("mango", "round", "pleading"), "Mo" to Character("lime", "square", "cool")).forEach { (n, c) -> night.join(n, c) }
        val state = mutableStateOf<TvGame?>(null)
        compose.mainClock.autoAdvance = false
        val view = compose.activity.window.decorView
        var frame = 0
        val events = StringBuilder()
        catalog.forEachIndexed { i, g ->
            night.closeGame(); night.pickGame(g)
            listOf("ama", "kwesi", "leo", "maya").forEach { night.optIn(it, true) }
            night.optIn("mo", false)
            val game = TvState.of(night).game
            if (i == 0) {
                state.value = game
                compose.setContent { LiveCharacters { state.value?.let { LobbyScreen(it, "http://192.168.1.24:8090/", "192.168.1.24:8090", onHowToPlay = {}) } } }
            } else compose.runOnUiThread { state.value = game }
            events.append("select ${frame * FRAME_MS} ${g.id}\n")
            var left = CLIP_MS
            while (left > 0) {
                compose.runOnUiThread { Snapshot.sendApplyNotifications() }
                compose.mainClock.advanceTimeBy(FRAME_MS)
                left -= FRAME_MS
                val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                compose.runOnUiThread { view.draw(Canvas(bmp)) }
                File(out, "frame-%05d.jpg".format(frame++)).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
                bmp.recycle()
            }
        }
        File(out, "events.txt").writeText(events.toString())
    }

    private companion object {
        /** Two of Robolectric's 16 ms frames: a 31.25 fps video, as the other recorders. */
        const val FRAME_MS = 32L
        /** How long each game's page is recorded. */
        const val CLIP_MS = 8_000L
    }
}
