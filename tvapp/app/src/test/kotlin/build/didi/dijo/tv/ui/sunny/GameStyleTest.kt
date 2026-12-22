package build.didi.dijo.tv.ui.sunny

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

    @Test fun `three one-word vibes and a short hook each`() {
        GAME_STYLES.forEach { (id, s) ->
            assertEquals("$id vibes", 3, s.vibes.size)
            s.vibes.forEach { v -> assertTrue("$id vibe '$v' must be one word", v.matches(Regex("[A-Z][a-z]+"))) }
            assertTrue("$id hook too long", s.hook.split(' ').size <= 6)
        }
    }
}
