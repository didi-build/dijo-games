package build.didi.dijo.tv.ui.sunny

import androidx.compose.ui.graphics.toArgb
import build.didi.dijo.tv.core.game.GameLibrary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Every catalog game has its own look (D34), not the fallback for unknown games. */
class GameStyleTest {
    private val catalog = GameLibrary.fromDir(File(System.getProperty("gamesDir") ?: "../../games")).playable

    @Test fun `every catalog game has a style of its own`() {
        assertEquals(8, catalog.size)
        catalog.forEach { g -> assertTrue("${g.id} has no style", g.id in GAME_STYLES) }
    }

    @Test fun `every catalog game has its sticker art`() {
        catalog.forEach { g -> assertTrue("${g.id} has no sticker art", artOf(styleOf(g)) != null) }
    }

    /** The phones take each game's colour in a game (C3): avatar.js keeps the same colours. */
    @Test fun `the phones use the same game colours`() {
        val js = File(System.getProperty("phoneDir") ?: "../phone", "avatar.js").readText()
        GAME_STYLES.forEach { (id, s) ->
            val hex = "#%06X".format(s.color.toArgb() and 0xFFFFFF)
            assertTrue("avatar.js colour for $id should be $hex", "'$id': '$hex'" in js)
        }
    }

    @Test fun `three one-word vibes and a short hook each`() {
        GAME_STYLES.forEach { (id, s) ->
            assertEquals("$id vibes", 3, s.vibes.size)
            s.vibes.forEach { v -> assertTrue("$id vibe '$v' must be one word", v.matches(Regex("[A-Z][a-z]+"))) }
            assertTrue("$id hook too long", s.hook.split(' ').size <= 6)
        }
    }

    /**
     * The living preview loop is drawn in the still's place at the still's size, so they must
     * match exactly (both come from the same blob in docs/design, by two render scripts).
     */
    @Test fun `each living preview loop is the size of its still`() {
        val res = File("src/main/res")
        GAME_STYLES.values.mapNotNull { it.art }.forEach { art ->
            val still = File(res, "drawable-nodpi/preview_$art.png").readBytes()
            val loop = File(res, "raw/preview_${art}_loop.webp").readBytes()
            fun u32(b: ByteArray, at: Int) = (0..3).fold(0) { v, k -> (v shl 8) or (b[at + k].toInt() and 0xFF) }
            fun u24le(b: ByteArray, at: Int) = (0..2).sumOf { k -> (b[at + k].toInt() and 0xFF) shl (8 * k) }
            assertEquals("$art loop is not an animated WebP", "VP8X", String(loop, 12, 4))
            val stillSize = u32(still, 16) to u32(still, 20)          // PNG IHDR width, height
            val loopSize = u24le(loop, 24) + 1 to u24le(loop, 27) + 1 // WebP VP8X canvas
            assertEquals("$art loop size", stillSize, loopSize)
        }
    }
}
