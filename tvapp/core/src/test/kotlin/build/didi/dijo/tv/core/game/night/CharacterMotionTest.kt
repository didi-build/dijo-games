package build.didi.dijo.tv.core.game.night

import build.didi.dijo.tv.core.game.night.CharacterArt.Body
import build.didi.dijo.tv.core.game.night.CharacterArt.Move
import build.didi.dijo.tv.core.game.night.CharacterMotion.Pose
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Characters are always alive (D35): every face moves, gently, on repeat, and not in step. */
class CharacterMotionTest {
    private fun close(a: Pose, b: Pose) = abs(a.dx - b.dx) < 1e-3 && abs(a.dy - b.dy) < 1e-3 && abs(a.rot - b.rot) < 1e-3 &&
        abs(a.sx - b.sx) < 1e-3 && abs(a.sy - b.sy) < 1e-3

    @Test fun `every face has something alive in it`() {
        CharacterArt.FACES.forEach { (id, f) ->
            assertTrue(f.parts.any { it.move != Move.NONE } || f.extra != null, "$id has no moving part")
        }
    }

    @Test fun `each part motion repeats exactly on its period`() {
        Move.entries.forEach { m ->
            listOf(0L, 913L, 2_501L).forEach { t ->
                assertTrue(close(CharacterMotion.part(m, t, 7), CharacterMotion.part(m, t + CharacterMotion.period(m), 7)), "$m doesn't repeat")
            }
        }
    }

    @Test fun `motion stays gentle`() {
        (0L..20_000L step 37).forEach { t ->
            Move.entries.forEach { m ->
                val p = CharacterMotion.part(m, t, 3)
                assertTrue(abs(p.dx) <= 6 && abs(p.dy) <= 6 && abs(p.rot) <= 15, "$m moves too far at $t: $p")
                assertTrue(p.sx in 0.05f..1.5f && p.sy in 0.05f..6.1f, "$m scales too much at $t: $p")
            }
            Body.entries.forEach { b ->
                val p = CharacterMotion.body(b, t, 3)
                assertTrue(abs(p.dx) <= 3 && abs(p.dy) <= 3 && abs(p.rot) <= 6 && p.sx in 0.95f..1.05f && p.sy in 0.95f..1.05f, "$b too big at $t: $p")
            }
        }
    }

    @Test fun `a blink is quick`() {
        val shut = (0L until 4_000L step 10).count { CharacterMotion.part(Move.BLINK, it).sy < 0.5f }
        assertTrue(shut in 1..20, "eyes shut for ${shut * 10} ms of every 4 s")
    }

    @Test fun `the shines barely change size`() {
        val sizes = (0L until 10_000L step 20).map { CharacterMotion.part(Move.SHINE, it).sx }
        assertTrue(sizes.max() - sizes.min() <= 0.07f, "the shines change size by ${sizes.max() - sizes.min()}")
    }

    @Test fun `characters don't sway in step`() {
        val a = CharacterMotion.body(Body.SWAY, 1_000, seed = 1)
        val b = CharacterMotion.body(Body.SWAY, 1_000, seed = 2)
        assertTrue(abs(a.rot - b.rot) > 0.1f, "two characters sway in step")
    }

    @Test fun `retired faces map to their replacements`() {
        assertEquals("sleepy", Character("iris", "round", "tired").migrated().face)
        assertEquals("suspicious", Character("iris", "round", "weary").migrated().face)
        assertEquals(Character.DEFAULT, Character.DEFAULT.migrated())
        assertTrue(Character("iris", "round", "weary").migrated().isValid)
    }
}
