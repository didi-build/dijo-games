package build.didi.dijo.tv.core.launcher

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.math.abs

class StickerWallTest {
    private fun walk(move: Move, from: Int = 0, count: Int = 8, steps: Int = count): List<Int?> {
        var at: Int? = from
        return (1..steps).map { at = at?.let { StickerWall.next(it, count, move) }; at }
    }

    @Test fun `right and left walk every game in order and wrap`() {
        assertEquals(listOf(1, 2, 3, 4, 5, 6, 7, 0), walk(Move.RIGHT))
        assertEquals(listOf(7, 6, 5, 4, 3, 2, 1, 0), walk(Move.LEFT))
    }

    @Test fun `down follows a column, then the other one, reaching every game`() {
        assertEquals(listOf(2, 4, 6, 1, 3, 5, 7, 0), walk(Move.DOWN))
    }

    @Test fun `up follows a column and leaves the wall from the top row`() {
        assertEquals(5, StickerWall.next(7, 8, Move.UP))
        assertNull(StickerWall.next(1, 8, Move.UP))
        assertNull(StickerWall.next(0, 8, Move.UP))
    }

    @Test fun `odd counts and a single game`() {
        assertEquals(listOf(2, 4, 1, 3, 0), walk(Move.DOWN, count = 5))
        assertEquals(0, StickerWall.next(0, 1, Move.DOWN))
        assertEquals(0, StickerWall.next(0, 1, Move.RIGHT))
    }
}

class StickerSpringTest {
    private val dt = 1f / 60f

    /** Runs a sticker selected for [seconds], returning its scale every frame. */
    private fun run(seconds: Float, still: Boolean = false): List<StickerSpring.Sticker> {
        var s = StickerSpring.select(StickerSpring.Sticker(), lean = 1)
        return (0 until (seconds / dt).toInt()).map { f ->
            s = StickerSpring.step(s, dt, selected = true, sinceSelectMs = (f * dt * 1000).toLong(), lean = 1, still = still); s
        }
    }

    @Test fun `the pop overshoots, then settles round the selected size`() {
        val frames = run(4f)
        val peak = frames.take(30).maxOf { it.scale }
        assertTrue(peak in 1.55f..1.85f, "pop peak $peak")
        val late = frames.takeLast(120).map { it.scale }
        assertTrue(late.min() > 1.3f && late.max() < 1.46f, "sways round ${StickerSpring.SELECTED}: ${late.min()}..${late.max()}")
    }

    @Test fun `it never jumps and never stops while selected`() {
        val frames = run(12f)
        // The pop is fast (about 0.1 a frame at its quickest); a jump would be far bigger.
        frames.zipWithNext().forEach { (a, b) -> assertTrue(abs(b.scale - a.scale) < 0.12f, "jump ${a.scale} -> ${b.scale}") }
        // Every 2-second window late in the run still moves, in size and in tilt.
        frames.drop(300).chunked(120).forEach { w ->
            assertTrue(w.maxOf { it.scale } - w.minOf { it.scale } > 0.02f, "size went still")
            assertTrue(w.maxOf { it.tilt } - w.minOf { it.tilt } > 1f, "tilt went still")
        }
    }

    @Test fun `a sticker that loses the selection settles back to rest`() {
        var s = run(3f).last()
        repeat(180) { s = StickerSpring.step(s, dt, selected = false, sinceSelectMs = 0, lean = 1) }
        assertEquals(StickerSpring.REST, s.scale, 0.01f)
        assertEquals(0f, s.tilt, 0.5f)
    }

    @Test fun `reduced motion puts it straight at its size`() {
        assertEquals(1.3f, run(0.1f, still = true).last().scale)
    }
}
