package build.didi.dijo.tv.core.game.tv

/**
 * The final results' "Drop in" (D35): who finished where, and the spring physics that drops each
 * character onto their spot, last place first, the winner last and hardest. Pure, so the order,
 * the ties and the motion are tested without a screen.
 */
object DropIn {
    /** One player's finish: their [score] and [place] (1 = first; equal scores share a place). */
    data class Finish<T>(val who: T, val score: Int, val place: Int)

    /** Everyone's finish, best first; players on equal scores share the place. */
    fun <T> finishes(scores: List<Pair<T, Int>>): List<Finish<T>> {
        val sorted = scores.sortedByDescending { it.second }
        return sorted.map { (who, s) -> Finish(who, s, 1 + sorted.count { it.second > s }) }
    }

    /** Who won: everyone in first place, as long as they scored at all. */
    fun <T> winners(finishes: List<Finish<T>>): List<Finish<T>> = finishes.filter { it.place == 1 && it.score > 0 }

    /** Seconds after the screen opens that each finish (in [finishes]' order) starts to fall. */
    fun <T> dropTimes(finishes: List<Finish<T>>): List<Double> {
        val n = finishes.size
        // Last place first, half a second apart; the winners wait a beat longer.
        return finishes.mapIndexed { i, f -> 0.3 + (n - 1 - i) * 0.5 + if (f.place == 1) 0.6 else 0.0 }
    }

    /** When the last character lands and the banner can spring out. */
    fun <T> settleTime(finishes: List<Finish<T>>): Double = (dropTimes(finishes).maxOrNull() ?: 0.0) + FALL_SECONDS

    /** About how long a fall from above the screen takes. */
    const val FALL_SECONDS = 0.45

    const val GRAVITY = 4200.0
    const val BOUNCE = 0.42
    const val STIFF = 180.0
    const val DAMP = 13.0
    const val SCALE_STIFF = 150.0
    const val SCALE_DAMP = 11.0

    /**
     * One falling character, in design units: [y] is how far above their spot they are (negative
     * is up), [scale] their size (1 at rest). They fall under gravity, bounce on landing with a
     * squash ([heavy] for the winner), then spring to rest.
     */
    class Fall(start: Double, private val heavy: Boolean) {
        var y = start; private set
        var vy = 0.0; private set
        var scale = 1.0; private set
        private var vs = 0.0
        var landed = false; private set

        /** Moves on by [dt] seconds (capped so a slow frame can't explode the spring). */
        fun step(dt: Double) {
            val t = dt.coerceIn(0.0, 0.033)
            if (!landed) {
                vy += GRAVITY * t
                y += vy * t
                if (y >= 0) {
                    y = 0.0
                    vy = -vy * BOUNCE
                    vs = if (heavy) -9.0 else -6.0
                    landed = true
                }
            } else {
                vy += (STIFF * -y - DAMP * vy) * t
                y += vy * t
            }
            vs += (SCALE_STIFF * (1 - scale) - SCALE_DAMP * vs) * t
            scale += vs * t
        }

        /** Squash and stretch from speed: taller while moving fast, back to 1 at rest. */
        val stretch: Double get() = 1 + minOf(0.22, kotlin.math.abs(vy) * 0.00022)
    }
}
