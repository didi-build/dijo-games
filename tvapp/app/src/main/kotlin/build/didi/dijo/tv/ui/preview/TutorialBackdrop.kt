package build.didi.dijo.tv.ui.preview

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import build.didi.dijo.tv.ui.svgPath
import kotlin.math.PI
import kotlin.math.sin

/**
 * The tutorial stage's backdrop motion: a few faint motifs of the game drifting up the stage's
 * sides, swaying as they go, away from the cast in the middle: Fake Out's question marks, Heads
 * Up's arrows, Most Likely To's crowns, Doodle Dash's squiggles, Quip Clash's speech bubbles, Mixed
 * Signals' paper slips, Trivia's stars, Wavelength's dial arcs. Drawn on the living [clock]; with
 * no clock (animations off) nothing is drawn, leaving the stage as it was.
 */
@Composable
fun TutorialBackdrop(gameId: String, clock: State<Long>?, modifier: Modifier = Modifier) {
    val motif = MOTIFS[gameId] ?: return
    Canvas(modifier) {
        val t = clock?.value ?: return@Canvas
        // The motifs live in 1280 x 720 design units, as the page does.
        val k = size.width / 1280f
        scale(k, k, Offset.Zero) {
            LANES.forEachIndexed { i, lane ->
                val p = ((t + lane.offset) % lane.period).toFloat() / lane.period
                // Rise from below the panel to above the top, fading in and out at the ends.
                val y = 600f - p * 640f
                val x = lane.x + sin((t + lane.offset) / 1_700.0 * 2 * PI).toFloat() * 14f
                val alpha = 0.42f * minOf(1f, minOf(p, 1 - p) / 0.2f)
                val tilt = sin((t + lane.offset) / 2_300.0 * 2 * PI).toFloat() * 12f
                translate(x, y) { rotate(tilt + lane.tilt, Offset.Zero) { scale(lane.size, lane.size, Offset.Zero) { motif(alpha, i) } } }
            }
        }
    }
}

/** One drifting motif's path up the stage: its column, speed, size and phase. */
private class Lane(val x: Float, val period: Long, val offset: Long, val size: Float, val tilt: Float)

/** Six lanes, three down each side of the stage, kept clear of the cast in the middle. */
private val LANES = listOf(
    Lane(70f, 11_000, 0, 1.1f, -8f), Lane(170f, 13_500, 5_200, 0.8f, 6f), Lane(250f, 12_000, 9_000, 0.65f, -4f),
    Lane(1210f, 12_500, 2_600, 1.1f, 8f), Lane(1110f, 11_500, 7_400, 0.8f, -6f), Lane(1030f, 14_000, 11_000, 0.65f, 4f),
)

private val WHITE = Color.White

/** Each game's motif, drawn about the origin in a roughly 60-unit box. */
private val MOTIFS: Map<String, DrawScope.(Float, Int) -> Unit> = mapOf(
    "imposter" to { a, _ ->
        val q = Path().apply { moveTo(-14f, -14f); cubicTo(-14f, -34f, 16f, -34f, 16f, -14f); cubicTo(16f, -2f, 2f, -2f, 2f, 10f) }
        drawPath(q, WHITE, alpha = a, style = Stroke(9f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(WHITE, 5.5f, Offset(2f, 26f), alpha = a)
    },
    "heads-up" to { a, _ ->
        val arrow = Path().apply { moveTo(0f, -30f); lineTo(26f, -2f); lineTo(10f, -2f); lineTo(10f, 30f); lineTo(-10f, 30f); lineTo(-10f, -2f); lineTo(-26f, -2f); close() }
        drawPath(arrow, WHITE, alpha = a)
    },
    "most-likely-to" to { a, _ ->
        translate(-30f, -30f) { scale(2.5f, 2.5f, Offset.Zero) { drawPath(svgPath("M3 8l4.5 4L12 5l4.5 7L21 8l-2 11H5z"), WHITE, alpha = a) } }
    },
    "pictionary" to { a, _ ->
        val squiggle = Path().apply { moveTo(-30f, 6f); cubicTo(-20f, -24f, -6f, -24f, -2f, 0f); cubicTo(2f, 24f, 18f, 24f, 30f, -8f) }
        drawPath(squiggle, WHITE, alpha = a, style = Stroke(8f, cap = StrokeCap.Round))
    },
    "quip-clash" to { a, _ ->
        drawRoundRect(WHITE, Offset(-32f, -22f), Size(64f, 38f), CornerRadius(14f), alpha = a)
        val tail = Path().apply { moveTo(-12f, 14f); lineTo(-18f, 30f); lineTo(2f, 14f); close() }
        drawPath(tail, WHITE, alpha = a)
    },
    "telestrations" to { a, _ ->
        drawRoundRect(WHITE, Offset(-30f, -20f), Size(60f, 40f), CornerRadius(5f), alpha = a)
    },
    "trivia" to { a, _ ->
        val star = Path().apply {
            for (j in 0 until 10) {
                val r = if (j % 2 == 0) 30f else 13f
                val ang = -PI / 2 + j * PI / 5
                val px = (r * kotlin.math.cos(ang)).toFloat(); val py = (r * sin(ang)).toFloat()
                if (j == 0) moveTo(px, py) else lineTo(px, py)
            }
            close()
        }
        drawPath(star, WHITE, alpha = a)
    },
    "wavelength" to { a, _ ->
        listOf(30f, 18f).forEach { r -> drawArc(WHITE, 180f, 180f, false, Offset(-r, -r + 10f), Size(r * 2, r * 2), alpha = a, style = Stroke(7f, cap = StrokeCap.Round)) }
    },
)
