package build.didi.dijo.tv.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import build.didi.dijo.tv.core.game.GameLibrary
import build.didi.dijo.tv.core.game.night.Night
import build.didi.dijo.tv.core.game.server.GameServer
import build.didi.dijo.tv.core.game.tv.TvState
import build.didi.dijo.tv.core.game.wire.GameHub
import io.ktor.server.response.respondText
import io.ktor.server.routing.post
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Not a check: films a real game night on the TV. Runs the real game server (phone pages and
 * WebSocket) on the given port and draws the real TV app from the same game, in real time, while
 * phones in a browser (`tvapp/phone/test/film-a-game.mjs`) join and play. Each frame is saved with
 * the wall-clock time it shows, so `tvapp/scripts/game-video.sh` can line it up with the phones'
 * own recordings. The TV's remote is stood in for by the dev routes `POST /__dev/pick/{id}` and
 * `POST /__dev/close`; `POST /__dev/done` ends the filming.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-land-television-mdpi", sdk = [34], application = android.app.Application::class)
class GameVideoTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun `film a game night`() {
        val port = System.getProperty("gameVideo")?.toIntOrNull()
        assumeTrue("run with -PgameVideo=<port>", port != null)
        val out = File(System.getProperty("gameVideoDir")!!).apply { deleteRecursively(); mkdirs() }
        val gamesDir = File(System.getProperty("gamesDir") ?: "../../games")
        val library = GameLibrary.fromDir(gamesDir)
        val hub = GameHub(Night(clock = System::currentTimeMillis), System::currentTimeMillis)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        hub.startTicker(scope)
        val done = java.util.concurrent.atomic.AtomicBoolean(false)
        val server = GameServer(File(System.getProperty("phoneDir")!!), port!!, hub, extraRoutes = {
            post("/__dev/pick/{id}") {
                val game = library.byId(call.parameters["id"].orEmpty()) ?: return@post call.respondText("no such game")
                call.respondText(hub.act { it.pickGame(game) }.toString())
            }
            post("/__dev/close") { hub.act { it.closeGame() }; call.respondText("ok") }
            post("/__dev/done") { done.set(true); call.respondText("ok") }
        })
        server.start()
        try {
            val tv = mutableStateOf(runBlocking { hub.act { TvState.of(it) } })
            val now = mutableLongStateOf(System.currentTimeMillis())
            compose.mainClock.autoAdvance = false
            compose.setContent {
                TvApp(
                    tv = tv.value, games = library.playable, joinUrl = "http://192.168.1.24:8090/", joinAddress = "192.168.1.24:8090",
                    now = now.longValue, musicOn = true, update = UpdateUi("Check for updates", null),
                    actions = TvActions(onPlay = {}, onClose = {}, onPlayAgain = {}, onToggleMusic = {}, onCheckUpdates = {}, onInstallUpdate = {}),
                )
            }
            val view = compose.activity.window.decorView
            File(out, "ready").writeText("ok")
            val times = StringBuilder()
            var frame = 0
            var last = System.currentTimeMillis()
            val stopAt = last + MAX_MS
            while (!done.get() && System.currentTimeMillis() < stopAt) {
                // At most FRAME_MS apart: smooth enough, and the frames stay a sensible size on disk.
                val wait = last + FRAME_MS - System.currentTimeMillis()
                if (frame > 0 && wait > 0) Thread.sleep(wait)
                val t = System.currentTimeMillis()
                // The TV's clock and its game state follow the real clock the phones are playing on.
                val state = runBlocking { hub.act { TvState.of(it) } }
                compose.runOnUiThread { tv.value = state; now.longValue = t; Snapshot.sendApplyNotifications() }
                compose.mainClock.advanceTimeBy(((t - last) / 16 * 16).coerceAtLeast(16))
                last = t
                val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                compose.runOnUiThread { view.draw(Canvas(bmp)) }
                File(out, "tv-%05d.jpg".format(frame)).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
                bmp.recycle()
                times.append("$frame $t\n")
                frame++
            }
            File(out, "tv-times.txt").writeText(times.toString())
        } finally {
            server.stop()
            scope.cancel()
        }
    }

    private companion object {
        /** The longest a filming runs, if the phones never say they're done. */
        const val MAX_MS = 8 * 60_000L
        /** About 30 frames a second. */
        const val FRAME_MS = 33L
    }
}
