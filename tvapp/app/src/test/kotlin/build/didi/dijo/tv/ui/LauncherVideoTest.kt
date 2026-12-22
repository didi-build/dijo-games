package build.didi.dijo.tv.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import build.didi.dijo.tv.core.game.GameLibrary
import build.didi.dijo.tv.core.game.night.Character
import build.didi.dijo.tv.core.game.night.Member
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Not a check: records the launcher's tour over the catalog as video frames, to see each game's
 * hover (the hero and its sticker) as the TV shows it. Runs only when asked:
 * `tvapp/scripts/launcher-video.sh`, which cuts it into one clip per game. Writes JPEG frames at
 * 31.25 fps plus `events.txt` (when each game was selected, in catalog order).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi", sdk = [34], application = android.app.Application::class)
class LauncherVideoTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun `record the launcher tour`() {
        assumeTrue("run with -PlauncherVideo", System.getProperty("launcherVideo") != null)
        val out = File(System.getProperty("launcherVideoDir")!!).apply { deleteRecursively(); mkdirs() }
        val catalog = GameLibrary.fromDir(File(System.getProperty("gamesDir") ?: "../../games")).playable
        val here = listOf("Ama" to Character("iris", "cat", "happy"), "Kwesi" to Character("sky", "square", "cool"), "Leo" to Character("mint", "ghost", "silly"))
            .map { (n, c) -> Member(n.lowercase(), n, c, connected = true) }
        compose.mainClock.autoAdvance = false
        compose.setContent {
            LauncherScreen(catalog, here, "http://192.168.1.24:8090/", true, UpdateUi("Check for updates", null), {}, {}, {}, {})
        }
        val view = compose.activity.window.decorView
        var frame = 0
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
        // The tour waits TOUR_IDLE_MS on the first game, then moves on every TOUR_STEP_MS.
        val events = StringBuilder("select 0 ${catalog[0].id}\n")
        shoot(TOUR_IDLE_MS)
        for (i in 1 until catalog.size) {
            events.append("select ${frame * FRAME_MS} ${catalog[i].id}\n")
            shoot(TOUR_STEP_MS)
        }
        File(out, "events.txt").writeText(events.toString())
    }

    private companion object {
        /** Two of Robolectric's 16 ms frames: a 31.25 fps video, as the tutorial recorder. */
        const val FRAME_MS = 32L
    }
}
