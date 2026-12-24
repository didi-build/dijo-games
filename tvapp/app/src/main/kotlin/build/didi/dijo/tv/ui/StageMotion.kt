package build.didi.dijo.tv.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import build.didi.dijo.tv.ui.sunny.Sunny
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sin

/**
 * The moving parts of a game page's stage (D34, from the design's scenes): Fake Out's magnifier
 * sweeping, Heads Up's arrows floating up, the Most Likely To crown hopping from head to head,
 * Doodle Dash's scribble drawing itself and its timer ticking, the Mixed Signals slip travelling
 * the chain, Wavelength's needle swinging; a slow pulse round Quip Clash's VS, and Trivia Escape's
 * bats flapping about the haunted corridor. The stage image underneath is the still scene without them.
 *
 * Drawn in the scene's own 704 x 664 units (scaled 0.9 from the top centre into the stage box, as
 * the design does), on the living [clock]; with no clock (animations off) it holds one calm pose.
 * [heads] are the tops of the players' heads (scene units), for the crown.
 */
@Composable
fun StageMotion(gameId: String, clock: State<Long>?, heads: List<Offset>, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val time = clock?.value
        // The stage box is 704 design units wide: one scene unit is this many pixels, before the 0.9.
        val unit = size.width / 704f
        val t = time ?: STILL_AT
        val moving = time != null
        translate(352f * unit * (1 - SCENE_K), 0f) {
            scale(unit * SCENE_K, unit * SCENE_K, Offset.Zero) {
                when (gameId) {
                    "imposter" -> magnifier(t)
                    "heads-up" -> arrows(t)
                    "most-likely-to" -> crown(t, heads.ifEmpty { CROWN_SPOTS }, moving)
                    "pictionary" -> { scribble(t, moving); timer(t) }
                    "quip-clash" -> vsPulse(t)
                    "telestrations" -> slip(t)
                    "trivia" -> { bat(t, 420f, 70f, 70f, 0L); bat(t, 150f, 300f, 48f, 600L) }
                    "wavelength" -> needle(t)
                }
            }
        }
    }
}

/** The scene's scale inside the stage box (as in the design and [stageSpots]). */
private const val SCENE_K = 0.9f

/** The pose shown with animations off: a moment where every scene reads well. */
private const val STILL_AT = 1_200L

private val INK = Sunny.Ink

private fun easeInOut(p: Float) = if (p < 0.5f) 2 * p * p else 1 - (-2 * p + 2).let { it * it } / 2

/** 0 to 1 and back, [period] ms each way, eased (CSS "ease-in-out infinite alternate"). */
private fun swing(t: Long, period: Long): Float {
    val k = (t % (period * 2)).toFloat() / period
    return easeInOut(if (k <= 1f) k else 2f - k)
}

/** Fake Out: the magnifier sweeps across the spotlights and back, tilting as it goes. */
private fun DrawScope.magnifier(t: Long) {
    val p = swing(t, 5_000)
    val k = 110f / 48f
    // The design's box is 110 units square at (40, 170), turning about its centre.
    translate(40f + 480f * p, 170f) {
        rotate(-10f + 20f * p, Offset(55f, 55f)) {
            scale(k, k, Offset.Zero) {
                drawLine(INK, Offset(30f, 30f), Offset(43f, 43f), 7f, cap = StrokeCap.Round)
                drawCircle(Color.White.copy(alpha = 0.35f), 15f, Offset(20f, 20f))
                drawCircle(Color.White, 15f, Offset(20f, 20f), style = Stroke(4f))
            }
        }
    }
}

/** Heads Up: chunky arrows floating up and fading, each on its own beat. */
private fun DrawScope.arrows(t: Long) {
    listOf(80, 200, 330, 460, 600).forEachIndexed { i, x ->
        val p = (((t + i * 600L) % 3_000L).toFloat() / 3_000f)
        val y = 420f + (i % 2) * 80f + 40f - 160f * p
        val alpha = if (p < 0.3f) p / 0.3f * 0.5f else (1f - p) / 0.7f * 0.5f
        val arrow = Path().apply {
            moveTo(x + 20f, y); lineTo(x + 44f, y + 26f); lineTo(x + 30f, y + 26f); lineTo(x + 30f, y + 52f)
            lineTo(x + 10f, y + 52f); lineTo(x + 10f, y + 26f); lineTo(x - 4f, y + 26f); close()
        }
        drawPath(arrow, Color.White, alpha = alpha)
    }
}

/** Where the crown hops when nobody's in yet: over the design's first four spots. */
private val CROWN_SPOTS = listOf(Offset(150f, 480f), Offset(230f, 300f), Offset(352f, 250f), Offset(474f, 300f))

/** Most Likely To: the crown hops from head to head, overshooting a little as it lands. */
private fun DrawScope.crown(t: Long, heads: List<Offset>, moving: Boolean) {
    val step = 1_400L
    val n = heads.size
    val k = if (moving) floor(t.toDouble() / step).toInt() else 0
    val from = heads[Math.floorMod(k - 1, n)]
    val to = heads[Math.floorMod(k, n)]
    val q = if (moving) min(1f, (t % step).toFloat() / 600f) else 1f
    val e = 1 + 2.7f * (q - 1).let { it * it * it } + 1.7f * (q - 1).let { it * it } // ease out, overshooting
    val at = from + (to - from) * e
    val hop = if (moving) -sin(q * PI).toFloat() * 40f else 0f
    // The crown sits above the head ([heads] are the tops of heads, scene units).
    val k2 = 64f / 24f
    translate(at.x - 32f, at.y - 70f + hop) {
        rotate(-8f, Offset(32f, 32f)) {
            scale(k2, k2, Offset.Zero) {
                val d = svgPath("M3 8l4.5 4L12 5l4.5 7L21 8l-2 11H5z")
                drawPath(d, Sunny.Sun)
                drawPath(d, INK, style = Stroke(1.6f, join = StrokeJoin.Round))
            }
        }
    }
}

private val SCRIBBLE = svgPath("M80 200c20-90 80-120 130-100s60 80 20 110-110 10-90-40 120-60 170-20")

/** Doodle Dash: the scribble draws itself on the paper, holds, and starts again. */
private fun DrawScope.scribble(t: Long, moving: Boolean) {
    val p = if (moving) min(1f, ((t % 4_800L).toFloat() / 2_880f)) else 1f
    val measure = PathMeasure().apply { setPath(SCRIBBLE, false) }
    val shown = min(measure.length, 900f * easeInOut(p))
    val part = Path()
    measure.getSegment(0f, shown, part, true)
    // The paper: 360 x 250 at (250, 110), tilted -2 degrees about its centre; the drawing inside its edge.
    rotate(-2f, Offset(434f, 239f)) {
        translate(254f, 114f) { drawPath(part, INK, style = Stroke(7f, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
    }
}

/** Doodle Dash: the stopwatch's needle ticking back and forth. */
private fun DrawScope.timer(t: Long) {
    val a = -60f + 120f * swing(t, 1_200)
    val k = 70f / 24f
    translate(150f, 300f) {
        scale(k, k, Offset.Zero) {
            rotate(a, Offset(12f, 15f)) { drawLine(Color(0xFF3FCB6B), Offset(12f, 15f), Offset(12f, 10f), 2.4f, cap = StrokeCap.Round) }
        }
    }
}

/** Quip Clash: a ring pulsing out from the VS now and then. */
private fun DrawScope.vsPulse(t: Long) {
    val c = Offset(352f, 302f)
    repeat(2) { i ->
        val p = (((t + i * 1_100L) % 2_200L).toFloat() / 2_200f)
        drawCircle(INK, 56f + 70f * p, c, alpha = 0.45f * (1 - p), style = Stroke(5f * (1 - p) + 1f))
    }
}

private val CHAIN = svgPath("M110 520C170 380 200 380 250 450S330 560 352 420S430 330 474 470S560 560 594 430")

/** Mixed Signals: a paper slip travelling along the dotted chain, fading in and out at its ends. */
private fun DrawScope.slip(t: Long) {
    val p = (t % 5_000L).toFloat() / 5_000f
    val measure = PathMeasure().apply { setPath(CHAIN, false) }
    val at = measure.getPosition(measure.length * p)
    val alpha = min(1f, min(p, 1 - p) / 0.06f)
    translate(at.x, at.y) {
        rotate(-8f, Offset.Zero) {
            drawRoundRect(Color.White, Offset(-20f, -14f), Size(40f, 28f), androidx.compose.ui.geometry.CornerRadius(3f), alpha = alpha)
            drawRoundRect(INK, Offset(-20f, -14f), Size(40f, 28f), androidx.compose.ui.geometry.CornerRadius(3f), alpha = alpha, style = Stroke(3f))
            drawLine(Color(0xFFE0782A), Offset(-10f, -2f), Offset(10f, -2f), 3f, cap = StrokeCap.Round, alpha = alpha)
            drawLine(Color(0xFFE0782A), Offset(-10f, 5f), Offset(2f, 5f), 3f, cap = StrokeCap.Round, alpha = alpha)
        }
    }
}

/** Trivia Escape: a bat at ([x], [y]), [w] wide, flapping and drifting (as the design's preview does). */
private fun DrawScope.bat(t: Long, x: Float, y: Float, w: Float, delay: Long) {
    val f = swing(t + delay, 1_200)
    val k = w / 60f
    translate(x + 16f * f, y - 10f * f) {
        scale(k, k * (1f - 0.3f * f), Offset(0f, 15f)) {
            drawPath(svgPath(BAT), INK)
            drawCircle(Sunny.Sun, 1.4f, Offset(27f, 13f)); drawCircle(Sunny.Sun, 1.4f, Offset(33f, 13f))
        }
    }
}

private const val BAT = "M30 12c-3-6-8-8-13-6 2 2 2 5 0 7-3-3-9-3-14 0 5 1 8 5 9 9 3-3 8-4 12-2 2-2 4-3 6-3s4 1 6 3c4-2 9-1 12 2 1-4 4-8 9-9-5-3-11-3-14 0-2-2-2-5 0-7-5-2-10 0-13 6z"

/** Wavelength: the needle swinging across the dial, on its pivot. */
private fun DrawScope.needle(t: Long) {
    val a = -60f + 120f * swing(t, 4_000)
    rotate(a, Offset(352f, 600f)) {
        drawRoundRect(INK, Offset(347f, 330f), Size(10f, 270f), androidx.compose.ui.geometry.CornerRadius(5f))
    }
    drawCircle(INK, 20f, Offset(352f, 600f))
}

