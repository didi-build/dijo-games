package build.didi.dijo.tv.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke as PenStroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import build.didi.dijo.tv.core.game.block.Drawing
import build.didi.dijo.tv.core.game.block.Stroke

// Drawings from the phones (D31), as the drawing games show them (SunnyDrawing.kt).

/** White, as the phones draw on. */
private val Paper = Color.White

/** A drawing on paper, scaled to fit. */
@Composable
fun Sketch(strokes: List<Stroke>, modifier: Modifier = Modifier, corner: Dp = 22.dp) =
    Canvas(modifier.aspectRatio(Drawing.WIDTH / Drawing.HEIGHT.toFloat()).clip(RoundedCornerShape(corner)).background(Paper)) {
        val k = size.width / Drawing.WIDTH
        strokes.forEach { s ->
            val color = Color(Drawing.COLORS.getOrElse(s.color) { Drawing.COLORS[0] })
            val width = (if (s.thick) Drawing.THICK else Drawing.THIN) * k
            val p = s.points
            if (p.size == 2) {
                drawCircle(color, width / 2, Offset(p[0] * k, p[1] * k))
            } else {
                val path = Path().apply {
                    moveTo(p[0] * k, p[1] * k)
                    for (i in 2 until p.size step 2) lineTo(p[i] * k, p[i + 1] * k)
                }
                drawPath(path, color, style = PenStroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
