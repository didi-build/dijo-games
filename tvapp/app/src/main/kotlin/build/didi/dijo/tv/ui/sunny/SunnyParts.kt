package build.didi.dijo.tv.ui.sunny

import androidx.compose.runtime.remember
import android.graphics.BitmapFactory
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.StartOffset
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.tv.material3.Text
import build.didi.dijo.tv.ui.Dijo
import build.didi.dijo.tv.ui.QrCode
import kotlin.math.min

/** Reduced motion: the TV's animator scale set to off. */
@Composable
fun reducedMotion(): Boolean {
    val resolver = LocalContext.current.contentResolver
    return android.provider.Settings.Global.getFloat(resolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
}

/** "dijo" in ink with its pink pop shadow. */
@Composable
fun SunnyWordmark(size: Number = 38, modifier: Modifier = Modifier) {
    val pop = with(LocalDensity.current) { (size.toFloat() * 0.08f).u.toPx() }
    Text(
        "dijo", modifier,
        style = TextStyle(
            color = Sunny.Ink, fontFamily = Dijo.Display, fontWeight = FontWeight.Black, fontSize = size.us,
            shadow = Shadow(Sunny.Pink, Offset(pop, pop), 0f),
        ),
        maxLines = 1,
    )
}

/** Plain sunny text. */
@Composable
fun SText(
    text: String, size: Number, modifier: Modifier = Modifier, color: Color = Sunny.Ink,
    weight: FontWeight = FontWeight.SemiBold, display: Boolean = false, maxLines: Int = 1,
) = Text(
    text, modifier, color = color, fontSize = size.us, maxLines = maxLines,
    fontFamily = if (display) Dijo.Display else Dijo.Body, fontWeight = weight,
)

/**
 * The design size of a drawn image (sticker, preview, stage art): its file's pixels at 1.5 px per
 * design unit. Read from the file itself, not from the painter: some TVs (a Fire TV Stick) decode
 * these images scaled, and sizing by the decoded bitmap drew every picture too big.
 */
@Composable
fun artSize(res: Int): Size {
    val resources = LocalContext.current.resources
    return remember(res) {
        synchronized(artSizes) {
            artSizes.getOrPut(res) {
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true; inScaled = false }
                resources.openRawResource(res).use { BitmapFactory.decodeStream(it, null, o) }
                Size(o.outWidth / 1.5f, o.outHeight / 1.5f)
            }
        }
    }
}
private val artSizes = HashMap<Int, Size>()

/**
 * A rendered sticker image at its drawn size, scaled down (never up) to fit [maxW] x [maxH]
 * design units.
 */
@Composable
fun Sticker(res: Int, maxW: Number, maxH: Number, modifier: Modifier = Modifier, label: String? = null, filter: ColorFilter? = null) {
    val size = stickerSize(res, maxW, maxH)
    val sem = if (label != null) Modifier.semantics { contentDescription = label } else Modifier
    Image(painterResource(res), null, modifier.then(sem).size(size.width.u, size.height.u), colorFilter = filter)
}

/** The design's drawn size of a sticker image, fitted like [Sticker]. */
@Composable
fun stickerSize(res: Int, maxW: Number, maxH: Number): Size {
    val (w, h) = artSize(res)
    val k = min(1f, min(maxW.toFloat() / w, maxH.toFloat() / h))
    return Size(w * k, h * k)
}

/** A flat drop shadow: [shape] in [color], [dy] below. */
fun Modifier.drop(color: Color, shape: Shape, dy: Dp): Modifier = drawBehind {
    val o = shape.createOutline(size, layoutDirection, this)
    translate(top = dy.toPx()) { drawOutline(o, color) }
}

/** A lopsided blob, the shape behind the stickers. */
fun blobShape(i: Int): Shape = when (i % 4) {
    0 -> RoundedCornerShape(58, 42, 55, 45)
    1 -> RoundedCornerShape(45, 55, 40, 60)
    2 -> RoundedCornerShape(50, 50, 62, 38)
    else -> RoundedCornerShape(62, 38, 50, 50)
}

/** A vibe chip; the first one is filled with the game's colour. */
@Composable
fun VibeChip(text: String, fill: Color) = Box(
    Modifier.clip(RoundedCornerShape(50)).background(fill).border(2.u, Sunny.Ink, RoundedCornerShape(50))
        .padding(horizontal = 12.u, vertical = 6.u),
) { SText(text, 13) }

/** "3–12 players" with a little people mark, dark. */
@Composable
fun PlayersChip(range: String) = Row(
    Modifier.clip(RoundedCornerShape(50)).background(Sunny.Ink).padding(horizontal = 12.u, vertical = 6.u),
    verticalAlignment = Alignment.CenterVertically,
) {
    PeopleMark(Sunny.Sun, 18.u)
    Spacer(Modifier.width(6.u))
    SText("$range players", 13, color = Color.White)
}

/** Two heads and shoulders. */
@Composable
fun PeopleMark(color: Color, size: Dp, modifier: Modifier = Modifier) = Canvas(modifier.size(size, size * 0.66f)) {
    val w = this.size.width
    drawCircle(color, w * 0.17f, Offset(w * 0.33f, w * 0.2f))
    drawCircle(color.copy(alpha = 0.6f), w * 0.13f, Offset(w * 0.7f, w * 0.25f))
    drawArc(color, 180f, 180f, true, Offset(w * 0.04f, w * 0.4f), Size(w * 0.58f, w * 0.5f))
    drawArc(color.copy(alpha = 0.6f), 180f, 180f, true, Offset(w * 0.5f, w * 0.44f), Size(w * 0.46f, w * 0.42f))
}

/** A QR code on white with an ink frame, tilted like a sticker. */
@Composable
fun QrSticker(url: String, size: Number, tilt: Float, modifier: Modifier = Modifier) = Box(
    modifier.rotate(tilt).clip(RoundedCornerShape(10.u)).background(Color.White)
        .border(3.u, Sunny.Ink, RoundedCornerShape(10.u)).padding(5.u),
) { QrCode(url, size.u, color = Sunny.Ink) }

/** The launcher's confetti: [SPOTS] of dots, dashes, rings and squares drifting gently. */
@Composable
fun BoxScope.Confetti(still: Boolean) {
    SPOTS.forEachIndexed { i, (x, y) ->
        val t = rememberInfiniteTransition(label = "confetti$i")
        val dur = (4000 + (i % 4) * 1300)
        val f by t.animateFloat(
            0f, if (still) 0f else 1f,
            infiniteRepeatable(tween(dur, easing = LinearEasing), RepeatMode.Reverse, StartOffset((i * 900) % dur)),
            label = "f",
        )
        val c = Sunny.Confetti[i % Sunny.Confetti.size]
        val sz = 10 + (i * 7) % 10
        val dx = (i % 3 - 1) * 10 * f
        val dy = (-10 - (i % 4) * 4) * f
        val rot = (i * 37) % 180 + (if (i % 2 == 1) 40 else -40) * f
        val m = Modifier.absoluteOffset((x + dx).u, (y + dy).u).rotate(rot.toFloat())
        when (i % 4) {
            0 -> Box(m.size(sz.u).clip(CircleShape).background(c))
            1 -> Box(m.size((sz - 2).u, (sz * 2.4f).u).clip(RoundedCornerShape(50)).background(c))
            2 -> { val ring = 4.u; Canvas(m.size((sz + 6).u)) { drawCircle(c, size.minDimension / 2 - ring.toPx() / 2, style = Stroke(ring.toPx())) } }
            else -> Box(m.size((sz + 2).u).clip(RoundedCornerShape(5.u)).background(c))
        }
    }
}

private val SPOTS = listOf(
    40 to 250, 640 to 110, 680 to 300, 30 to 470, 660 to 470, 700 to 640, 350 to 40,
    690 to 200, 60 to 640, 30 to 110, 1250 to 660, 1000 to 120, 1250 to 330, 620 to 690,
)
