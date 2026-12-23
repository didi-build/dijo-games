package build.didi.dijo.tv.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import build.didi.dijo.tv.core.game.night.CharacterMotion
import build.didi.dijo.tv.ui.sunny.Sunny
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.runtime.withFrameMillis
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.State
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import build.didi.dijo.tv.core.game.LoadedGame
import build.didi.dijo.tv.core.game.night.Character
import build.didi.dijo.tv.core.game.night.CharacterArt
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import kotlin.math.absoluteValue

private val pathCache = HashMap<String, Path>()
/** An SVG path string as a Compose path, parsed once. */
internal fun svgPath(d: String): Path = synchronized(pathCache) { pathCache.getOrPut(d) { PathParser().parsePathString(d).toPath() } }
private fun path(d: String) = svgPath(d)

enum class AvatarPart { ALL, SHAPE, FACE }

/**
 * The time characters are alive on (D35): one frame clock for the whole screen, read only while
 * drawing, so every character can move without recomposing anything. Null holds them still (the
 * TV's animations are off, or a screen that hasn't provided one).
 */
val LocalLiveClock = compositionLocalOf<State<Long>?> { null }

/** Provides [LocalLiveClock] to [content], ticking every frame unless animations are off. */
@Composable
fun LiveCharacters(content: @Composable () -> Unit) {
    val still = build.didi.dijo.tv.ui.sunny.reducedMotion()
    val clock = remember { mutableLongStateOf(0L) }
    if (!still) LaunchedEffect(Unit) { val start = withFrameMillis { it }; while (true) withFrameMillis { clock.longValue = it - start } }
    CompositionLocalProvider(LocalLiveClock provides if (still) null else clock, content = content)
}

/** A player's character (D23), drawn from [CharacterArt] like the phones draw it, alive when there's a [LocalLiveClock]. */
@Composable
fun Avatar(
    character: Character,
    size: Dp,
    modifier: Modifier = Modifier,
    part: AvatarPart = AvatarPart.ALL,
    ink: Color = Dijo.IrisInk,
    label: String? = null,
    /** An ink edge round the body, as in the designs, so a character never vanishes into a stage of its own colour. */
    outline: Boolean = true,
) {
    val semantics = if (label != null) Modifier.semantics { contentDescription = label } else Modifier
    val clock = LocalLiveClock.current
    val seed = remember(character, label) { (label ?: "").hashCode() * 31 + character.hashCode() }
    Canvas(modifier.size(size).then(semantics)) { drawCharacter(character, this.size.width, part = part, ink = ink, time = clock?.value, seed = seed, outline = outline) }
}

private val boundsCache = HashMap<String, androidx.compose.ui.geometry.Rect>()
private fun boundsOf(d: String) = synchronized(boundsCache) { boundsCache.getOrPut(d) { svgPath(d).getBounds() } }

private inline fun DrawScope.posed(pose: CharacterMotion.Pose, pivot: Offset, block: DrawScope.() -> Unit) {
    if (pose == CharacterMotion.Pose.REST) { block(); return }
    withTransform({
        translate(pose.dx, pose.dy)
        rotate(pose.rot, pivot)
        scale(pose.sx, pose.sy, pivot)
    }, block)
}

/**
 * Draws [character] at the origin, [size] px across ([face] overrides its face). With a [time]
 * (ms) it's alive (D35): the body sways and breathes about its base and each face part moves as
 * [CharacterMotion] says; without one it's drawn still, at rest.
 */
internal fun DrawScope.drawCharacter(
    character: Character,
    size: Float,
    part: AvatarPart = AvatarPart.ALL,
    ink: Color = Dijo.IrisInk,
    face: String = character.face,
    alpha: Float = 1f,
    time: Long? = null,
    seed: Int = 0,
    outline: Boolean = false,
) {
    val f = CharacterArt.face(face)
    scale(size / 100f, pivot = Offset.Zero) {
        val base = Offset(50f, 100f)
        val body = if (time != null && part == AvatarPart.ALL) CharacterMotion.body(f.body, time, seed) else CharacterMotion.Pose.REST
        posed(body, base) {
            if (part != AvatarPart.FACE) {
                val shape = path(CharacterArt.body(character.shape))
                drawPath(shape, Color(CharacterArt.color(character.color)), alpha)
                if (outline) drawPath(shape, Sunny.Ink, alpha, style = Stroke(width = 4f, join = StrokeJoin.Round))
            }
            if (part == AvatarPart.SHAPE) return@posed
            for (p in f.parts) {
                val b = boundsOf(p.d)
                val pivot = if (p.move == CharacterArt.Move.TONGUE) Offset(b.center.x, b.top) else b.center
                val pose = if (time != null) CharacterMotion.part(p.move, time, seed) else CharacterMotion.Pose.REST
                posed(pose, pivot) {
                    val d = path(p.d)
                    when (p.paint) {
                        CharacterArt.Paint.INK -> drawPath(d, ink, alpha)
                        CharacterArt.Paint.LINE -> drawPath(d, ink, alpha, style = Stroke(width = 5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                        CharacterArt.Paint.TONGUE -> drawPath(d, Color(0xFFFF5D8F), alpha)
                        CharacterArt.Paint.SHINE -> drawPath(d, Color.White, alpha)
                        CharacterArt.Paint.WHITE -> { drawPath(d, Color.White, alpha); drawPath(d, ink, alpha, style = Stroke(width = 3f)) }
                    }
                }
            }
            if (time != null) f.extra?.let { drawExtra(it, CharacterMotion.extra(it, time, seed), ink, alpha) }
        }
    }
}

/** The glint across the sunglasses, a floating z, or the kiss's heart. */
private fun DrawScope.drawExtra(extra: CharacterArt.Extra, pose: CharacterMotion.Pose, ink: Color, alpha: Float) {
    when (extra) {
        CharacterArt.Extra.GLINT -> clipPath(path(CharacterArt.SHADES)) {
            translate(pose.dx, 0f) {
                drawPath(path("M14 36H26L18 70H6Z"), Color.White, alpha)
                drawPath(path("M29 36H34L26 70H21Z"), Color.White.copy(alpha = 0.85f), alpha)
            }
        }
        CharacterArt.Extra.ZZ -> posed(pose, Offset(71f, 23f)) {
            drawPath(path(CharacterArt.ZZ), ink, alpha * pose.alpha, style = Stroke(width = 3f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        CharacterArt.Extra.HEART -> posed(pose.copy(alpha = 1f), Offset(80f, 36f)) {
            drawPath(path(CharacterArt.HEART), Color(0xFFFF5D73), alpha * pose.alpha)
            drawPath(path(CharacterArt.HEART), ink, alpha * pose.alpha, style = Stroke(width = 1.5f))
        }
    }
}

/** An answer option's colour and shape (matches the phones), so nobody relies on colour alone. */
fun optionColor(i: Int) = Color(CharacterArt.OPTION_COLORS[i % CharacterArt.OPTION_COLORS.size])

@Composable
fun OptionShape(i: Int, size: Dp, modifier: Modifier = Modifier, color: Color = Dijo.IrisInk) {
    val d = CharacterArt.OPTION_SHAPES[i % CharacterArt.OPTION_SHAPES.size]
    Canvas(modifier.size(size)) { scale(this.size.width / 24f, pivot = Offset.Zero) { drawPath(path(d), color) } }
}

/** A 24x24 stroke icon. */
@Composable
fun StrokeIcon(d: String, size: Dp, color: Color, modifier: Modifier = Modifier, width: Float = 2f) {
    Canvas(modifier.size(size)) {
        scale(this.size.width / 24f, pivot = Offset.Zero) {
            drawPath(path(d), color, style = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/** A QR code for [text], dark modules on a light tile (drawn by the caller's background). */
@Composable
fun QrCode(text: String, size: Dp, modifier: Modifier = Modifier, color: Color = Dijo.Bg) {
    val matrix = remember(text) {
        QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.MARGIN to 0))
    }
    Canvas(modifier.size(size).semantics { contentDescription = "QR code to join" }) {
        val cell = this.size.width / matrix.width
        for (y in 0 until matrix.height) for (x in 0 until matrix.width) {
            if (matrix[x, y]) drawRect(color, Offset(x * cell, y * cell), Size(cell + 0.5f, cell + 0.5f))
        }
    }
}

/** Icons (24x24 stroke paths). */
object Icons {
    const val QUESTION = "M9.5 9a2.5 2.5 0 1 1 3.5 2.3c-.6.3-1 .9-1 1.6V14M12 17.5v.01M12 2a10 10 0 1 0 0 20a10 10 0 1 0 0-20"
    const val BARS = "M4 20V10M10 20V4M16 20v-7M22 20H2"
    const val SPARK = "M12 3v4M12 17v4M3 12h4M17 12h4M5.6 5.6l2.8 2.8M15.6 15.6l2.8 2.8M18.4 5.6l-2.8 2.8M8.4 15.6l-2.8 2.8"
    const val SPEAKER_ON = "M11 5L6 9H3v6h3l5 4zM15.5 8.5a5 5 0 0 1 0 7M18.5 5.5a9 9 0 0 1 0 13"
    const val SPEAKER_OFF = "M11 5L6 9H3v6h3l5 4zM22 9l-6 6M16 9l6 6"
    const val CHEVRON_LEFT = "M15 6l-6 6 6 6"
    const val CHEVRON_RIGHT = "M9 6l6 6-6 6"
    const val PHONE = "M9 2h6a3 3 0 0 1 3 3v14a3 3 0 0 1-3 3H9a3 3 0 0 1-3-3V5a3 3 0 0 1 3-3zM11 18h2"
    const val CHECK_CIRCLE = "M12 2a10 10 0 1 0 0 20a10 10 0 1 0 0-20M7.5 12.5l3 3 6-6.5"
    const val CROWN = "M3 8l4.5 4L12 5l4.5 7L21 8l-2 11H5z"
    const val PLAY = "M8 5.5v13l10.5-6.5z"
    const val TROPHY = "M8 21h8M12 17v4M7 4h10v5a5 5 0 0 1-10 0zM7 6H4a3 3 0 0 0 3 4M17 6h3a3 3 0 0 1-3 4"
}

/** How a game looks in the launcher: its colour (header `color:`, else picked by id) and icon. */
data class GameLook(val color: Color, val icon: String, val kindLabel: String)

fun lookOf(game: LoadedGame): GameLook {
    val ids = CharacterArt.COLORS.keys.toList()
    val colorId = game.spec.header["color"]?.lowercase()?.takeIf { it in ids } ?: ids[game.id.hashCode().absoluteValue % ids.size]
    val kinds = game.rounds.map { it.kind }.toSet()
    val (icon, label) = when {
        kinds == setOf("poll") -> Icons.BARS to "Opinions"
        "guess" in kinds -> Icons.QUESTION to "Quiz"
        else -> Icons.SPARK to "Party"
    }
    return GameLook(Color(CharacterArt.color(colorId)), icon, label)
}
