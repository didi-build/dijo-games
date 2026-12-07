package build.didi.dijo.tv.launcher

import android.graphics.Bitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.activity.ComponentActivity
import android.graphics.Canvas
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import build.didi.dijo.tv.HostState
import build.didi.dijo.tv.core.launcher.Game
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Drives the native launcher with D-pad keys on a 1080p TV-sized screen and saves what it
 * draws (build/screens/). Needs the real games site: run with -PsiteDir=<static Doot build>.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
// Plain Application: the real one starts the update engine, which has no place in a screen test.
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi", sdk = [34], application = android.app.Application::class)
@OptIn(ExperimentalTestApi::class)
class LauncherScreensTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val site = File(System.getProperty("siteDir") ?: "")
    private val out = File(System.getProperty("screensDir") ?: "build/screens").apply { mkdirs() }

    private fun save(name: String) {
        compose.waitForIdle()
        // captureToImage() waits for a hardware frame that never comes under Robolectric, so
        // draw the window's views into a bitmap in software instead.
        val view = compose.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(Canvas(bmp)) }
        File(out, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun `home, filter and detail`() {
        assumeTrue("needs -PsiteDir with a real Doot build", File(site, "games/catalog.json").isFile)
        HostState.siteDir = site.path
        val catalog = CatalogSource.parse(File(site, "games/catalog.json").readText())
        val hosted = mutableListOf<Game>()
        compose.setContent {
            LauncherApp(catalog, null, HostStatus("192.168.1.20:8090", relayHealthy = true)) { hosted += it }
        }
        // Covers decode on a background dispatcher; give them a moment.
        compose.mainClock.advanceTimeBy(600); Thread.sleep(1500); compose.mainClock.advanceTimeBy(600)
        save("1-home")

        val root = compose.onRoot()
        root.performKeyInput { repeat(2) { pressKey(Key.DirectionRight) } }
        root.performKeyInput { pressKey(Key.DirectionDown) }
        compose.mainClock.advanceTimeBy(800); Thread.sleep(1000); compose.mainClock.advanceTimeBy(600)
        save("2-home-moved")

        root.performKeyInput { pressKey(Key.DirectionCenter) }
        compose.mainClock.advanceTimeBy(800); Thread.sleep(1000); compose.mainClock.advanceTimeBy(600)
        compose.onNodeWithText("Host game").assertExists()
        save("3-detail")

        root.performKeyInput { pressKey(Key.DirectionCenter) }
        compose.waitForIdle()
        check(hosted.size == 1) { "Host game should start exactly one game, got $hosted" }

        // Back to home, up to the chips, pick "2".
        compose.onNodeWithText("Back").assertExists()
        root.performKeyInput { pressKey(Key.DirectionRight); pressKey(Key.DirectionCenter) }
        compose.mainClock.advanceTimeBy(800)
        root.performKeyInput { repeat(6) { pressKey(Key.DirectionUp) } }
        root.performKeyInput { repeat(8) { pressKey(Key.DirectionLeft) } }
        root.performKeyInput { pressKey(Key.DirectionRight); pressKey(Key.DirectionCenter) }
        compose.mainClock.advanceTimeBy(800); Thread.sleep(1000); compose.mainClock.advanceTimeBy(600)
        save("4-filter-2-players")
    }

    @Test fun `update ready - pill on home, then the install panel`() {
        assumeTrue("needs -PsiteDir with a real Doot build", File(site, "games/catalog.json").isFile)
        HostState.siteDir = site.path
        val catalog = CatalogSource.parse(File(site, "games/catalog.json").readText())
        var installs = 0
        compose.setContent {
            LauncherApp(
                catalog, null, HostStatus("192.168.1.20:8090", relayHealthy = true, updateReady = "v4", checkLabel = null),
                onInstallUpdate = { installs++ },
            ) {}
        }
        compose.mainClock.advanceTimeBy(600); Thread.sleep(1500); compose.mainClock.advanceTimeBy(600)
        save("5-update-ready")

        compose.onNodeWithText("Update ready").requestFocus()
        compose.mainClock.advanceTimeBy(400)
        save("6-update-pill-focused")

        compose.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }   // OK on the remote
        compose.mainClock.advanceTimeBy(600)
        compose.onNodeWithText("Dijo Games v4 is ready").assertExists()
        save("7-update-panel")

        // Focus starts on Install and can't leave the panel.
        val root = compose.onRoot()
        root.performKeyInput { repeat(3) { pressKey(Key.DirectionDown) }; repeat(3) { pressKey(Key.DirectionUp) } }
        root.performKeyInput { pressKey(Key.DirectionCenter) }
        compose.waitForIdle()
        check(installs == 1) { "Install should run once, ran $installs" }
        compose.onNodeWithText("Dijo Games v4 is ready").assertDoesNotExist()
    }
}
