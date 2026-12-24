package build.didi.dijo.tv.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.background
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import build.didi.dijo.tv.core.game.GameLibrary
import build.didi.dijo.tv.core.game.night.Character
import build.didi.dijo.tv.core.game.night.Member
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The launcher with exactly the catalog's 8 games, as on the TV, saved for review (D34). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi", sdk = [34], application = android.app.Application::class)
@OptIn(ExperimentalTestApi::class)
class LauncherLookTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val out = File(System.getProperty("screensDir") ?: "build/screens").apply { mkdirs() }
    private val catalog = GameLibrary.fromDir(File(System.getProperty("gamesDir") ?: "../../games")).playable

    private fun save(name: String) {
        compose.mainClock.advanceTimeBy(2_500)
        val view = compose.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(Canvas(bmp)) }
        File(out, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun `a game page with players and watchers`() {
        val night = build.didi.dijo.tv.core.game.night.Night { 1_000_000L }
        listOf("Ama" to Character("iris", "cat", "happy"), "Kwesi" to Character("sky", "square", "cool"), "Leo" to Character("mint", "ghost", "silly"),
            "Maya" to Character("mango", "round", "pleading"), "Mo" to Character("lime", "square", "cool"), "Ade" to Character("bubblegum", "drop", "kiss"))
            .forEach { (n, c) -> night.join(n, c) }
        catalog.forEach { g ->
            night.closeGame(); night.pickGame(g)
            listOf("ama", "kwesi", "leo", "maya").forEach { night.optIn(it, true) }
            listOf("mo", "ade").forEach { night.optIn(it, false) }
            val tv = build.didi.dijo.tv.core.game.tv.TvState.of(night)
            compose.mainClock.autoAdvance = false
            if (g == catalog.first()) {
                state.value = tv.game
                compose.setContent { state.value?.let { LobbyScreen(it, "http://192.168.1.24:8090/", "192.168.1.24:8090", onHowToPlay = {}) } }
            } else compose.runOnUiThread { state.value = tv.game }
            save("lobby-${g.id}")
        }
    }
    private val state = androidx.compose.runtime.mutableStateOf<build.didi.dijo.tv.core.game.tv.TvGame?>(null)

    @Test fun `the catalog on the sticker wall`() {
        val here = listOf("Ama" to Character("iris", "cat", "happy"), "Kwesi" to Character("sky", "square", "cool"), "Leo" to Character("mint", "ghost", "silly"))
            .map { (n, c) -> Member(n.lowercase(), n, c, connected = true) }
        compose.mainClock.autoAdvance = false
        compose.setContent {
            LauncherScreen(catalog, here, "http://192.168.1.24:8090/", true, UpdateUi("Check for updates", null), {}, {}, {}, {})
        }
        save("launcher-catalog-1")
        repeat(3) { compose.onRoot().performKeyInput { pressKey(Key.DirectionRight) } }
        save("launcher-catalog-4")
        // On round to Trivia Escape, for its haunted-corridor preview.
        repeat(catalog.size) {
            if (compose.onAllNodesWithContentDescription("Trivia Escape").fetchSemanticsNodes().size > 1) return@repeat
            compose.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
            compose.mainClock.advanceTimeBy(400)
        }
        save("launcher-catalog-trivia")
    }

    /** Every expression, alive (D35): drawn at two moments so the motion can be checked. */
    @Test fun `the ten expressions alive`() {
        val faces = build.didi.dijo.tv.core.game.night.Character.FACES
        val shapes = listOf("cat", "square", "ghost", "round", "drop")
        val colours = listOf("iris", "sky", "mint", "mango", "bubblegum", "lime")
        compose.mainClock.autoAdvance = false
        compose.setContent {
            LiveCharacters {
                androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFFFFF4D6))) {
                    faces.chunked(5).forEachIndexed { r, row ->
                        androidx.compose.foundation.layout.Row {
                            row.forEachIndexed { i, f -> Avatar(Character(colours[(r * 5 + i) % 6], shapes[i], f), 170.dp, androidx.compose.ui.Modifier.padding(10.dp), label = f) }
                        }
                    }
                }
            }
        }
        save("faces-a")
        compose.mainClock.advanceTimeBy(1_300)
        save("faces-b")
    }
}
