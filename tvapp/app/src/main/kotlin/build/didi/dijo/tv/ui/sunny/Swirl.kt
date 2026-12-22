package build.didi.dijo.tv.ui.sunny

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * A pinwheel swirl wipe (D34): [ARMS] curved arms spin out from the centre and widen until they
 * close up, showing the content only inside them. [progress] 0 shows nothing, 1 shows it all.
 */
fun Modifier.swirlReveal(progress: () -> Float): Modifier = drawWithContent {
    val p = progress().coerceIn(0f, 1f)
    when {
        p >= 1f -> drawContent()
        p > 0f -> clipPath(swirlPath(size, p)) { this@drawWithContent.drawContent() }
    }
}

/** The swirl's arms at [p] (0 to 1), over a box of [size], as one path. */
fun swirlPath(size: Size, p: Float): Path {
    val c = Offset(size.width / 2, size.height / 2)
    // Past the corners (plus a little, for a drop shadow), so the closed swirl covers the whole box.
    val far = hypot(size.width, size.height) / 2 * 1.15f
    val radius = far * (0.25f + 0.75f * p)
    // A touch wider than a share of the circle, so the arms overlap as they close (no seams).
    val width = (2 * PI / ARMS).toFloat() * p * 1.12f
    val spin = (1f - p) * SPIN
    val twist = (1f - p) * TWIST
    return Path().apply {
        repeat(ARMS) { arm ->
            val start = arm * (2 * PI / ARMS).toFloat() + spin
            fun at(angle: Float, r: Float) = Offset(c.x + r * cos(angle), c.y + r * sin(angle))
            moveTo(c.x, c.y)
            // Out along the leading edge, curving as it goes...
            for (k in 1..STEPS) { val t = k / STEPS.toFloat(); at(start + twist * t, radius * t).let { lineTo(it.x, it.y) } }
            // ...round the rim to the trailing edge...
            for (k in 1..STEPS) { val a = start + twist + width * k / STEPS; at(a, radius).let { lineTo(it.x, it.y) } }
            // ...and back in.
            for (k in STEPS - 1 downTo 0) { val t = k / STEPS.toFloat(); at(start + width + twist * t, radius * t).let { lineTo(it.x, it.y) } }
            close()
        }
    }
}

private const val ARMS = 6
private const val STEPS = 16
/** How far the arms turn (radians) as they open. */
private const val SPIN = 2.6f
/** How much each arm curls from centre to rim at the start (radians); it straightens as it opens. */
private const val TWIST = 1.8f
