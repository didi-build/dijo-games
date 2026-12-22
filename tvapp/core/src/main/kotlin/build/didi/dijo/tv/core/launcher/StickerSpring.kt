package build.didi.dijo.tv.core.launcher

import kotlin.math.pow

/**
 * The launcher stickers' motion (D34, "Jelly" from docs/design/spring-lab.html): one spring per
 * sticker, always running, so a selection's pop flows into one swing and then an endless slow
 * sway in size and tilt; a sticker that loses the selection springs back down to [REST].
 *
 * Pure and deterministic: [step] moves a sticker on by [dtSeconds]; the screen calls it once a
 * frame and draws [Sticker.scale] and [Sticker.tilt].
 */
object StickerSpring {
    /** Size of a sticker that isn't selected, and of the selected one once it has settled. */
    const val REST = 0.84f
    const val SELECTED = 1.38f

    /** Where a sticker is and how fast it moves; [tilt] is in degrees. */
    data class Sticker(val scale: Float = REST, val scaleV: Float = 0f, val tilt: Float = 0f, val tiltV: Float = 0f)

    /** The push a sticker gets as it becomes selected; [lean] (+1 or -1) is the way it tilts. */
    fun select(s: Sticker, lean: Int): Sticker = s.copy(scaleV = s.scaleV + 5f, tiltV = s.tiltV + lean * 6f * 14f)

    /**
     * Moves [s] on by [dtSeconds]. [selected] is whether it is selected; [sinceSelectMs] how long
     * ago it became so; [lean] its tilt direction (+1/-1); [still] (reduced motion) skips the
     * motion and puts it straight at its size.
     */
    fun step(s: Sticker, dtSeconds: Float, selected: Boolean, sinceSelectMs: Long, lean: Int, still: Boolean = false): Sticker {
        if (still) return Sticker(scale = if (selected) 1.3f else REST)
        val dt = dtSeconds.coerceIn(0f, 0.033f)
        val swaying = selected && sinceSelectMs >= POP_MS
        // After the pop, ease over WIND_MS from a quick, big spring to the slow, small sway.
        val p = ((sinceSelectMs - POP_MS) / WIND_MS.toFloat()).coerceIn(0f, 1f)
        val e = 1f - (1f - p) * (1f - p)

        val targetScale = if (selected) SELECTED else REST
        val targetTilt = if (selected) lean * 6f * 0.25f else 0f

        var k = if (selected) 90f else 150f
        var c = if (selected) 5f else 11f
        if (swaying) {
            k = 90f * (12f / 90f).pow(e)
            c = keepAmplitude(s.scale - targetScale, s.scaleV, k, 0.08f * (0.022f / 0.08f).pow(e))
        }
        var kr = if (selected) 40f else 110f
        var cr = if (selected) 4.5f else 8f
        if (swaying) {
            kr = 40f * (8f / 40f).pow(e)
            cr = keepAmplitude(s.tilt - targetTilt, s.tiltV, kr, 6f * (2f / 6f).pow(e))
        }
        // Semi-implicit Euler: velocity first, then position (stable for a spring).
        val v = s.scaleV + (k * (targetScale - s.scale) - c * s.scaleV) * dt
        val w = s.tiltV + (kr * (targetTilt - s.tilt) - cr * s.tiltV) * dt
        return Sticker(scale = s.scale + v * dt, scaleV = v, tilt = s.tilt + w * dt, tiltV = w)
    }

    /**
     * Damping that holds a swing near [amplitude]: positive (calming) when the spring has more
     * energy than that, negative (a gentle push) when it has less, so the sway never dies out.
     */
    private fun keepAmplitude(offset: Float, velocity: Float, k: Float, amplitude: Float): Float {
        val energy = 0.5f * velocity * velocity + 0.5f * k * offset * offset
        val wanted = 0.5f * k * amplitude * amplitude
        return (2.2f * (energy - wanted) / wanted).coerceIn(-1.5f, 3f)
    }

    /** How long the pop runs before the wind-down starts. */
    const val POP_MS = 450L

    /** How long the wind-down takes: about one swing, then the sway. */
    const val WIND_MS = 1600L
}
