package build.didi.dijo.tv.core.game.night

import build.didi.dijo.tv.core.game.night.CharacterArt.Body
import build.didi.dijo.tv.core.game.night.CharacterArt.Extra
import build.didi.dijo.tv.core.game.night.CharacterArt.Move
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Characters are always alive (D35): the whole character sways and breathes, and each face part
 * moves to suit its expression. Pure functions of the time in ms (and a [seed] so characters don't
 * move in step), giving offsets in the character's 100 x 100 units. The design is
 * `docs/design/game-screens/living-characters.html`.
 */
object CharacterMotion {
    /** An offset to draw a body or part with: move by [dx], [dy], turn [rot] degrees, scale [sx], [sy]. */
    data class Pose(val dx: Float = 0f, val dy: Float = 0f, val rot: Float = 0f, val sx: Float = 1f, val sy: Float = 1f, val alpha: Float = 1f) {
        companion object { val REST = Pose() }
    }

    /** How long each motion takes to repeat (ms). */
    fun period(move: Move): Long = when (move) {
        Move.NONE -> 1L
        Move.BLINK -> 4_000
        Move.GRIN, Move.SMIRK -> 3_200
        Move.WINK -> 3_000
        Move.OH, Move.PUCKER -> 1_600
        Move.YAWN -> 6_000
        Move.WAVE, Move.ARCH, Move.SIDE_EYE, Move.HMM -> 2_800
        Move.TONGUE, Move.SQUINT -> 1_800
        Move.BROW_LIFT, Move.GAZE -> 4_000
        Move.LIP -> 8_000 // the frown's 4 s with its 320 ms quiver
        Move.SHINE -> 84_000 // the 4 s drift, 2.8 s size and 240 ms tremble line up
    }

    /** The whole character, turning and scaling about the middle of its base (50, 100). */
    fun body(kind: Body, t: Long, seed: Int = 0): Pose {
        val u = t + phase(seed)
        val breathe = bump(u, 2_400)
        return when (kind) {
            Body.SWAY -> Pose(rot = 3f * wave(u, 6_400), sx = 1f + 0.02f * breathe, sy = 1f - 0.03f * breathe)
            Body.NOD -> Pose(dy = 2f * bump(u, 1_200), rot = 3f * wave(u, 6_400), sx = 1f + 0.02f * breathe, sy = 1f - 0.03f * breathe)
            Body.SLOW -> { val b = bump(u, 4_000); Pose(rot = 3f * wave(u, 10_000), sx = 1f + 0.02f * b, sy = 1f - 0.03f * b) }
            Body.WOBBLE -> { val a = angle(u, 3_000); Pose(dx = -2f * cos(a), dy = -2f * sin(a), rot = -5f * cos(a)) }
            Body.LEAN -> Pose(dx = 3f * wave(u, 4_000), dy = 0.5f * bump(u, 4_000), rot = 4f * wave(u, 4_000))
            Body.TILT -> { val h = hold(frac(u, 2_800), 0.45f, 0.60f, 0.80f, 1f); Pose(dx = 2f * h, rot = 3f * wave(u, 6_400), sx = 1f + 0.02f * breathe, sy = 1f - 0.03f * breathe) }
        }
    }

    /** One face part, turning and scaling about its own middle (a tongue: its top). */
    fun part(move: Move, t: Long, seed: Int = 0): Pose {
        val u = t + phase(seed)
        return when (move) {
            Move.NONE -> Pose.REST
            Move.BLINK -> Pose(sy = 1f - 0.9f * spike(frac(u, 4_000), 0.93f, 0.95f, 0.97f))
            Move.GRIN -> bump(u, 3_200).let { Pose(sx = 1f + 0.15f * it, sy = 1f + 0.1f * it) }
            Move.SMIRK -> bump(u, 3_200).let { Pose(rot = -6f * it, sx = 1f + 0.08f * it, sy = 1f + 0.08f * it) }
            Move.WINK -> spike(frac(u, 3_000), 0.80f, 0.88f, 0.96f).let { Pose(sx = 1f + 0.2f * it, sy = 1f - 0.5f * it) }
            Move.OH -> bump(u, 1_600).let { Pose(sx = 1f + 0.35f * it, sy = 1f + 0.35f * it) }
            Move.YAWN -> spike(frac(u, 6_000), 0.60f, 0.75f, 1f).let { Pose(sx = 1f - 0.3f * it, sy = 1f + 5f * it) }
            Move.WAVE -> Pose(dx = 3f * bump(u, 2_800))
            Move.TONGUE -> Pose(rot = 14f * wave(u, 1_800))
            Move.SQUINT -> Pose(sx = 1f - 0.15f * bump(u, 1_800))
            Move.PUCKER -> bump(u, 1_600).let { Pose(dx = 2f * it, sx = 1f + 0.3f * it, sy = 1f + 0.3f * it) }
            Move.ARCH -> hold(frac(u, 2_800), 0.45f, 0.60f, 0.80f, 1f).let { Pose(dy = -4f * it, rot = -6f * it) }
            Move.SIDE_EYE -> Pose(dx = sideEye(frac(u, 2_800)))
            Move.HMM -> hold(frac(u, 2_800), 0.45f, 0.60f, 0.80f, 1f).let { Pose(dx = 1f * it, rot = -5f * it) }
            Move.BROW_LIFT -> bump(u, 4_000).let { Pose(dy = -2f * it, sy = 1f + 0.15f * it) }
            Move.LIP -> bump(u, 4_000).let { Pose(dy = 0.5f * it + tremble(u, 160, 0.35f), sx = 1f - 0.1f * it, sy = 1f + 0.35f * it) }
            Move.GAZE -> Pose(dx = 0.8f * cos(angle(u, 4_000)))
            // A slight drift with the lean, a minor tremble, and a barely-there change of size.
            Move.SHINE -> Pose(dx = 0.25f * cos(angle(u, 4_000)) + tremble(u, 120, 0.3f), dy = -tremble(u, 120, 0.2f), sx = 0.98f + 0.06f * bump(u, 2_800), sy = 0.98f + 0.06f * bump(u, 2_800))
        }
    }

    /** A face's extra: the glint's sweep (dx across the lenses), the z rising, the heart popping out. */
    fun extra(kind: Extra, t: Long, seed: Int = 0): Pose {
        val u = t + phase(seed)
        return when (kind) {
            Extra.GLINT -> Pose(dx = 75f * ramp(frac(u, 1_800), 0.35f, 0.75f))
            Extra.ZZ -> frac(u, 4_000).let { p -> Pose(dx = 10f * p, dy = -26f * p, sx = 1f + 0.4f * p, sy = 1f + 0.4f * p, alpha = if (p < 0.3f) p / 0.3f else (1f - p) / 0.7f) }
            Extra.HEART -> frac(u, 3_200).let { p ->
                if (p < 0.4f) Pose(alpha = 0f, sx = 0.4f, sy = 0.4f)
                else { val q = (p - 0.4f) / 0.6f; val s = if (q < 0.25f) 0.4f + 0.6f * q / 0.25f else 1f + 0.1f * (q - 0.25f) / 0.75f
                    Pose(dx = 8f * q, dy = -30f * q, sx = s, sy = s, alpha = if (q < 0.25f) q / 0.25f else 1f - (q - 0.25f) / 0.75f) }
            }
        }
    }

    // A different start for each seed, so a room of characters never moves in step.
    private fun phase(seed: Int) = ((seed.toLong() * 2_654_435_761L) and 0x7fffffffL) % 10_000L
    private fun frac(t: Long, period: Long) = ((t % period + period) % period).toFloat() / period
    private fun angle(t: Long, period: Long) = (2 * PI * frac(t, period)).toFloat()
    private fun wave(t: Long, period: Long) = sin(angle(t, period))
    /** 0 to 1 and back, smoothly, once a period. */
    private fun bump(t: Long, period: Long) = (1f - cos(angle(t, period))) / 2f
    /** 0, up to 1 by [peak], down to 0 by [end]; starting at [start]. */
    private fun spike(p: Float, start: Float, peak: Float, end: Float) = when {
        p <= start || p >= end -> 0f
        p < peak -> (p - start) / (peak - start)
        else -> (end - p) / (end - peak)
    }
    /** 0 until [a], rises to 1 by [b], holds to [c], falls to 0 by [d]. */
    private fun hold(p: Float, a: Float, b: Float, c: Float, d: Float) = when {
        p <= a || p >= d -> 0f
        p < b -> ease((p - a) / (b - a))
        p <= c -> 1f
        else -> ease((d - p) / (d - c))
    }
    private fun ramp(p: Float, a: Float, b: Float) = when { p <= a -> 0f; p >= b -> 1f; else -> ease((p - a) / (b - a)) }
    private fun ease(x: Float) = (1f - cos(PI.toFloat() * x)) / 2f
    /** A tiny two-step shake. */
    private fun tremble(t: Long, stepMs: Long, size: Float) = if ((abs(t) / stepMs) % 2 == 0L) 0f else size
    /** Glance to one side, then the other, then back. */
    private fun sideEye(p: Float) = when {
        p < 0.20f -> 0f
        p < 0.35f -> 4f * ease((p - 0.20f) / 0.15f)
        p < 0.55f -> 4f
        p < 0.70f -> 4f - 6f * ease((p - 0.55f) / 0.15f)
        p < 0.90f -> -2f
        else -> -2f + 2f * ease((p - 0.90f) / 0.10f)
    }
}
