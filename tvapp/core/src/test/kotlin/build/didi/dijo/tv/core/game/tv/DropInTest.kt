package build.didi.dijo.tv.core.game.tv

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DropInTest {
    @Test fun `places go by score and ties share a place`() {
        val f = DropIn.finishes(listOf("ama" to 4, "kwesi" to 11, "leo" to 8, "maya" to 8, "kojo" to 0))
        assertEquals(listOf("kwesi", "leo", "maya", "ama", "kojo"), f.map { it.who })
        assertEquals(listOf(1, 2, 2, 4, 5), f.map { it.place })
    }

    @Test fun `a tie for first gives two winners, and nobody wins on zero`() {
        assertEquals(listOf("leo", "ama"), DropIn.winners(DropIn.finishes(listOf("leo" to 5, "ama" to 5, "kojo" to 2))).map { it.who })
        assertTrue(DropIn.winners(DropIn.finishes(listOf("leo" to 0, "ama" to 0))).isEmpty())
    }

    @Test fun `last place drops first and the winner last, after a beat`() {
        val f = DropIn.finishes(listOf("a" to 9, "b" to 6, "c" to 3, "d" to 1))
        val t = DropIn.dropTimes(f)
        assertTrue(t.zipWithNext().all { (better, worse) -> better > worse }, "each place drops after the one below it: $t")
        assertTrue(t[0] - t[1] > 0.5 + 0.5, "the winner waits longer than the usual half second: $t")
        assertTrue(DropIn.settleTime(f) > t[0])
    }

    @Test fun `a character falls, bounces, squashes and comes to rest on their spot`() {
        val fall = DropIn.Fall(-600.0, heavy = false)
        var squashed = false
        var bounced = false
        repeat(400) {
            fall.step(1 / 60.0)
            if (fall.scale < 0.95) squashed = true
            if (fall.landed && fall.y < -5) bounced = true
        }
        assertTrue(fall.landed)
        assertTrue(squashed, "squashes as it lands")
        assertTrue(bounced, "bounces back up after landing")
        assertTrue(abs(fall.y) < 1 && abs(fall.scale - 1) < 0.01, "settles on its spot at full size: y=${fall.y} scale=${fall.scale}")
    }

    @Test fun `the winner lands harder than everyone else`() {
        fun deepest(heavy: Boolean): Double {
            val f = DropIn.Fall(-600.0, heavy); var min = 1.0
            repeat(200) { f.step(1 / 60.0); min = minOf(min, f.scale) }
            return min
        }
        assertTrue(deepest(heavy = true) < deepest(heavy = false))
    }

    @Test fun `a slow frame can't throw a character off the screen`() {
        val f = DropIn.Fall(-600.0, heavy = true)
        repeat(50) { f.step(2.0) }
        repeat(400) { f.step(1 / 60.0) }
        assertTrue(abs(f.y) < 1)
    }
}
