package build.didi.dijo.tv.ui

import build.didi.dijo.tv.sound.sound
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import build.didi.dijo.tv.core.tutorial.CueTimes
import build.didi.dijo.tv.core.tutorial.VoiceManifest
import build.didi.dijo.tv.sound.LocalUiSounds
import build.didi.dijo.tv.sound.UiSounds
import build.didi.dijo.tv.ui.preview.LocalNarrator
import build.didi.dijo.tv.ui.preview.Narrator
import kotlinx.coroutines.delay
import build.didi.dijo.tv.core.game.GameLibrary
import build.didi.dijo.tv.core.game.night.Night
import build.didi.dijo.tv.core.game.server.GameServer
import build.didi.dijo.tv.core.game.tv.TvState
import build.didi.dijo.tv.core.game.wire.GameHub
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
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

/** The open step's answer as JSON, for scripting a filmed game (Trivia Escape's steps). */
private fun filmAnswer(play: build.didi.dijo.tv.core.game.block.RoundPlay?): String = when (play) {
    is build.didi.dijo.tv.core.game.escape.RoomQuestionPlay -> """{"correct":${play.content.guess.correct}}"""
    is build.didi.dijo.tv.core.game.escape.RunPlay -> """{"correct":[${play.content.correct.sorted().joinToString(",")}]}"""
    is build.didi.dijo.tv.core.game.escape.LockPlay -> when (val item = play.item) {
        is build.didi.dijo.tv.core.game.escape.CodeContent -> """{"type":"code","answer":${item.answer}}"""
        is build.didi.dijo.tv.core.game.escape.ScrambleContent -> """{"type":"scramble","word":"${item.word}","letters":"${play.letters}"}"""
        else -> """{"type":"door"}"""
    }
    else -> "{}"
}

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
@OptIn(ExperimentalTestApi::class)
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
        val howToPlay = java.util.concurrent.atomic.AtomicBoolean(false)
        val tutorial = java.util.concurrent.atomic.AtomicReference("idle")
        // What the TV played, with the wall-clock time: the composer mixes these under the video.
        val sounds = java.util.Collections.synchronizedList(mutableListOf<String>())
        fun sound(what: String) { sounds += "${System.currentTimeMillis()} $what" }
        val voiceDir = File(System.getProperty("voiceDir") ?: "src/main/assets/voice")
        val manifest = File(voiceDir, "manifest.json").takeIf { it.exists() }?.let { VoiceManifest.parse(it.readText()) }
        fun clipOf(gameId: String, beat: Int, text: String) = manifest?.clipFor(gameId, beat, text)?.takeIf { File(voiceDir, VoiceManifest.clipName(gameId, beat)).exists() }
        val narrator = object : Narrator {
            override suspend fun speak(gameId: String, beat: Int, text: String) {
                val clip = clipOf(gameId, beat, text)
                if (clip != null) sound("clip ${VoiceManifest.clipName(gameId, beat)}")
                delay(clip?.durationMs ?: (text.split(' ').size * CueTimes.ESTIMATED_MS_PER_WORD + 300L))
            }
            override fun stop() {}
            override fun cues(gameId: String, beat: Int, text: String) = clipOf(gameId, beat, text)?.let { CueTimes(text, it.wordStarts) }
        }
        val uiSounds = object : UiSounds {
            override fun move(index: Int) = sound("sfx sfx_move_${index.mod(8)}.ogg")
            override fun ok() = sound("sfx sfx_ok.ogg")
            override fun back() = sound("sfx sfx_back.ogg")
            override fun open() = sound("sfx sfx_open.ogg")
            override fun close() = sound("sfx sfx_close.ogg")
            override fun cue(cue: build.didi.dijo.tv.core.game.tv.GameCue) = sound("sfx ${cue.sound()}.ogg")
        }
        val server = GameServer(File(System.getProperty("phoneDir")!!), port!!, hub, extraRoutes = {
            post("/__dev/pick/{id}") {
                val game = library.byId(call.parameters["id"].orEmpty()) ?: return@post call.respondText("no such game")
                call.respondText(hub.act { it.pickGame(game) }.toString())
            }
            post("/__dev/close") { hub.act { it.closeGame() }; call.respondText("ok") }
            post("/__dev/done") { done.set(true); call.respondText("ok") }
            // The remote's OK on the game page's "How to play"; then whether the tutorial's still on.
            post("/__dev/howtoplay") { howToPlay.set(true); call.respondText("ok") }
            get("/__dev/tutorial") { call.respondText(tutorial.get()) }
            // The film's script only (never the app): the open step's answer, so the players can
            // be scripted to get it right or wrong on purpose.
            get("/__dev/answer") { call.respondText(hub.act { filmAnswer(it.session?.play) }) }
        })
        server.start()
        try {
            val tv = mutableStateOf(runBlocking { hub.act { TvState.of(it) } })
            val now = mutableLongStateOf(System.currentTimeMillis())
            compose.mainClock.autoAdvance = false
            compose.setContent {
                CompositionLocalProvider(LocalNarrator provides narrator, LocalUiSounds provides uiSounds) {
                    TvApp(
                        tv = tv.value, games = library.playable, joinUrl = "http://192.168.1.24:8090/", joinAddress = "192.168.1.24:8090",
                        now = now.longValue, musicOn = true, update = UpdateUi("Check for updates", null),
                        actions = TvActions(
                            onPlay = {}, onClose = {}, onPlayAgain = {}, onToggleMusic = {}, onCheckUpdates = {}, onInstallUpdate = {},
                            onVoice = { on -> sound("voice $on"); tutorial.set(if (on) "playing" else "done") },
                        ),
                    )
                }
            }
            val view = compose.activity.window.decorView
            File(out, "ready").writeText("ok")
            val times = StringBuilder()
            var frame = 0
            var last = System.currentTimeMillis()
            val start = last
            var advanced = 0L
            var inGame = false
            sound("music start")
            val stopAt = last + MAX_MS
            while (!done.get() && System.currentTimeMillis() < stopAt) {
                // At most FRAME_MS apart: smooth enough, and the frames stay a sensible size on disk.
                val wait = last + FRAME_MS - System.currentTimeMillis()
                if (frame > 0 && wait > 0) Thread.sleep(wait)
                val t = System.currentTimeMillis()
                // The TV's clock and its game state follow the real clock the phones are playing on.
                val state = runBlocking { hub.act { TvState.of(it) } }
                compose.runOnUiThread { tv.value = state; now.longValue = t; Snapshot.sendApplyNotifications() }
                if ((state.game != null) != inGame) { inGame = state.game != null; sound("game $inGame") }
                // Keep the TV's frame clock on the real clock: whole 16 ms frames, carrying the rest over.
                val step = (t - start - advanced) / 16 * 16
                if (step > 0) { compose.mainClock.advanceTimeBy(step); advanced += step }
                if (howToPlay.getAndSet(false)) compose.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
                last = t
                val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                compose.runOnUiThread { view.draw(Canvas(bmp)) }
                File(out, "tv-%05d.jpg".format(frame)).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
                bmp.recycle()
                times.append("$frame $t\n")
                frame++
            }
            File(out, "tv-times.txt").writeText(times.toString())
            File(out, "sounds.txt").writeText(synchronized(sounds) { sounds.joinToString("\n") } + "\n")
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
