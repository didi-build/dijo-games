package build.didi.dijo.tv.core.game.night

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The TV and the phones draw the same characters: the phone's avatar.js must match CharacterArt. */
class CharacterArtTest {
    private val js = File(System.getProperty("phoneDir") ?: "../phone", "avatar.js").readText()

    @Test fun `the art covers exactly the characters the rules allow`() {
        assertEquals(Character.COLORS, CharacterArt.COLORS.keys.toList())
        assertEquals(Character.SHAPES, CharacterArt.BODIES.keys.toList())
        assertEquals(Character.FACES, CharacterArt.FACES.keys.toList())
    }

    @Test fun `the phone uses the same colours, bodies and face lines`() {
        CharacterArt.COLORS.forEach { (id, argb) ->
            val hex = "#%06x".format(argb and 0xFFFFFF)
            assertTrue("$id: '$hex'" in js, "avatar.js colour $id should be $hex")
        }
        CharacterArt.BODIES.forEach { (id, d) -> assertTrue("'$d'" in js, "avatar.js body $id differs") }
        CharacterArt.FACES.forEach { (id, f) ->
            for (part in f.parts.filter { it.paint == CharacterArt.Paint.LINE || it.paint == CharacterArt.Paint.TONGUE }.map { it.d }.filter { it.isNotEmpty() && !it.startsWith("M58 53") }) {
                assertTrue(part in js, "avatar.js face $id differs: $part")
            }
        }
        CharacterArt.OPTION_SHAPES.forEach { assertTrue("'$it'" in js, "avatar.js option shape differs: $it") }
    }

    @Test fun `dot is written the way the phone writes it`() {
        assertEquals("M30 52a6 6 0 1 0 12 0a6 6 0 1 0 -12 0Z", CharacterArt.dot(36, 52, 6))
    }
}
