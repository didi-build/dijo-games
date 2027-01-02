package build.didi.dijo.tv.ui.sunny

import androidx.compose.ui.draw.clipToBounds
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.tv.material3.Text
import build.didi.dijo.tv.core.game.LoadedGame
import build.didi.dijo.tv.core.game.night.Member
import build.didi.dijo.tv.ui.Avatar
import build.didi.dijo.tv.ui.Dijo
import build.didi.dijo.tv.ui.Icons
import build.didi.dijo.tv.ui.StrokeIcon
import build.didi.dijo.tv.ui.OptionShape
import build.didi.dijo.tv.ui.optionColor
import kotlin.math.ceil

// The Breakout game screens (D35): each game's colour with soft stripes, its logo sticker, the
// prompt on a black slanted banner, a timer sticker, the play area whole on screen, one giant piece
// breaking in from the edge, and the players' strip along the bottom. Design:
// docs/design/game-screens/playing.html. All sizes are design units on the 1280 x 720 page.

/** Where the players' strip starts: everything above it is the stage. */
const val STRIP_TOP = 608

/**
 * The page: the game's colour and stripes, its logo sticker top left, then [content]. With a
 * [drift] clock the stripes slide slowly sideways (the tutorial's stage); without, they stand still.
 */
@Composable
fun GameStage(game: LoadedGame, modifier: Modifier = Modifier, drift: State<Long>? = null, color: Color? = null, content: @Composable BoxScope.() -> Unit) {
    val style = styleOf(game)
    DesignPage(modifier.fillMaxSize().background(color ?: style.color).testTag("game-stage")) {
        val stripe = 40.u
        Box(Modifier.fillMaxSize().drawBehind {
            val w = stripe.toPx()
            // One stripe pair every STRIPE_DRIFT_MS: slow enough to feel like a gentle conveyor.
            val shift = drift?.value?.let { (it % STRIPE_DRIFT_MS) / STRIPE_DRIFT_MS.toFloat() * w * 2 } ?: 0f
            rotate(-35f, Offset(size.width / 2, size.height / 2)) {
                var x = -size.width + shift
                while (x < size.width * 2) { drawRect(Color.White.copy(alpha = 0.18f), Offset(x, -size.height), Size(w, size.height * 3)); x += w * 2 }
            }
        })
        val art = artOf(style)
        Box(Modifier.absoluteOffset(18.u, 10.u).rotate(-6f)) {
            if (art != null) Sticker(art.stacked, 150, 100, label = game.title)
            else SText(game.title, 30, display = true, weight = FontWeight.Black, maxLines = 2)
        }
        content()
    }
}

/** How long the drifting stripes take to move on by one stripe pair. */
private const val STRIPE_DRIFT_MS = 6_000L

/** The prompt on the black slanted banner at the top. Long prompts step down a size. */
@Composable
fun BoxScope.SlantBanner(text: String, modifier: Modifier = Modifier, left: Int = 220, maxWidth: Int = 860) {
    val size = when { text.length > 70 -> 32; text.length > 40 -> 38; else -> 44 }
    Box(
        modifier.absoluteOffset(left.u, 30.u).widthIn(max = maxWidth.u)
            .graphicsLayer { rotationZ = -2f }
            .drop(Sunny.Ink.copy(alpha = 0.25f), SkewShape, 8.u)
            .background(Sunny.Ink, SkewShape).padding(horizontal = 34.u, vertical = 14.u)
            .testTag("banner"),
    ) {
        Text(text, color = Color.White, fontFamily = Dijo.Display, fontWeight = FontWeight.Black, fontSize = size.us, lineHeight = (size * 1.08f).us, maxLines = 2)
    }
}

/** A slanted parallelogram, like the game page's READY banner. */
private val SkewShape = androidx.compose.foundation.shape.GenericShape { s, _ ->
    val k = s.height * 0.14f
    moveTo(k, 0f); lineTo(s.width, 0f); lineTo(s.width - k, s.height); lineTo(0f, s.height); close()
}

/** The timer sticker top right: a ring that empties in the game's colour around the seconds left. */
@Composable
fun BoxScope.TimerSticker(deadline: Long, seconds: Int, now: Long, color: Color, top: Int = 18) {
    val left = ((deadline - now).coerceAtLeast(0) / 1000.0)
    val fraction = (left / seconds).toFloat().coerceIn(0f, 1f)
    Box(Modifier.align(Alignment.TopEnd).padding(top = top.u, end = 28.u).size(118.u).rotate(8f).testTag("timer"), contentAlignment = Alignment.Center) {
        val ring = 5.u
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2
            drawCircle(Color.White)
            drawArc(color, -90f, 360f * fraction, useCenter = true, topLeft = Offset.Zero, size = size)
            drawCircle(Color.White, radius = r * 0.68f)
            drawCircle(Sunny.Ink, radius = r * 0.68f, style = Stroke(ring.toPx() * 0.8f))
            drawCircle(Sunny.Ink, radius = r - ring.toPx() / 2, style = Stroke(ring.toPx()))
        }
        SText("${ceil(left).toInt()}", 32, display = true, weight = FontWeight.Black)
    }
}

/** The TV's join address, for the "scan to watch" code on the game screens (null: none shown). */
val LocalJoinUrl = androidx.compose.runtime.compositionLocalOf<String?> { null }

/**
 * A small join code with "Scan to watch": once a game has started, someone arriving can still
 * scan in and follow along as a watcher (and is asked to play the next game). [label] says what.
 */
@Composable
fun WatchQr(label: String = "Scan to\nwatch", modifier: Modifier = Modifier) {
    val url = LocalJoinUrl.current ?: return
    Row(modifier.testTag("watch-qr"), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Sunny.InkSoft, fontFamily = Dijo.Body, fontWeight = FontWeight.ExtraBold, fontSize = 15.us, lineHeight = 17.us, textAlign = TextAlign.End, maxLines = 2)
        Spacer(Modifier.width(8.u))
        QrSticker(url, 62, 0f)
    }
}

/** How a player shows in the strip. */
sealed interface StripMark {
    /** Has answered (a tick). */
    data object In : StripMark
    /** Still thinking (dots, faded). */
    data object Waiting : StripMark
    /** A role, like "hot seat" or "drawing". */
    data class Role(val label: String) : StripMark
    /** Points from a reveal, as a "+N" chip. */
    data class Points(val n: Int) : StripMark
    /** Just their name. */
    data object Plain : StripMark
}

/**
 * The players' strip along the bottom, a phone hint, and the watch code at its right. The watch
 * code's space is kept first, so however many play it's never pushed off the screen; players get
 * smaller as there are more of them: names up to 9, faces only (ticks and points as badges) past that.
 */
@Composable
fun BoxScope.PlayerStrip(players: List<Pair<Member, StripMark>>, hint: String) {
    val edge = 5.u
    val n = players.size
    val facesOnly = n > 9
    val small = n > 6
    Row(
        Modifier.align(Alignment.BottomStart).fillMaxWidth().height((720 - STRIP_TOP).u).background(Sunny.Cream)
            .drawBehind { drawRect(Sunny.Ink, size = Size(size.width, edge.toPx())) }
            .padding(start = 44.u, end = 44.u, top = 5.u).testTag("player-strip"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f).clipToBounds(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (facesOnly) 10.u else if (small) 12.u else 22.u),
        ) {
            players.forEach { (p, mark) ->
                val faded = mark is StripMark.Waiting
                Row(Modifier.alpha(if (faded) 0.5f else 1f), verticalAlignment = Alignment.CenterVertically) {
                    Box {
                        Avatar(p.character, (if (facesOnly) 38 else if (small) 40 else 54).u, label = p.name)
                        val badge: Pair<String, Color>? = when {
                            mark is StripMark.In -> "✓" to Sunny.Lime
                            facesOnly && mark is StripMark.Points -> "+${mark.n}" to (if (mark.n > 0) Sunny.Lime else Color.White)
                            facesOnly && mark is StripMark.Role -> "★" to Sunny.Sun
                            else -> null
                        }
                        if (badge != null) Box(
                            Modifier.align(Alignment.TopEnd).absoluteOffset(8.u, (-8).u).height(26.u).widthIn(min = 26.u).clip(CircleShape).background(badge.second)
                                .border(3.u, Sunny.Ink, CircleShape).padding(horizontal = 3.u),
                            contentAlignment = Alignment.Center,
                        ) { SText(badge.first, 14, weight = FontWeight.Black) }
                    }
                    if (!facesOnly) {
                        Spacer(Modifier.width(8.u))
                        SText(p.name, if (small) 16 else 20, Modifier.widthIn(max = if (small) 96.u else 200.u), weight = FontWeight.Black)
                        when (mark) {
                            StripMark.Waiting -> SText(" •••", 16, color = Sunny.InkMute, weight = FontWeight.Black)
                            is StripMark.Role -> { Spacer(Modifier.width(6.u)); Chip(mark.label, Sunny.Sun, 13) }
                            is StripMark.Points -> { Spacer(Modifier.width(6.u)); Chip("+${mark.n}", if (mark.n > 0) Sunny.Lime else Color.White, 18, display = true) }
                            else -> {}
                        }
                    }
                }
            }
            // The hint takes what's left (wrapping to two lines if it must).
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.End) {
                if (hint.isNotEmpty()) {
                    StrokeIcon(Icons.PHONE, 22.u, Sunny.InkSoft)
                    Spacer(Modifier.width(8.u))
                    SText(hint, if (n > 6) 15 else 18, color = Sunny.InkSoft, weight = FontWeight.ExtraBold, maxLines = 2)
                }
            }
        }
        if (LocalJoinUrl.current != null) { Spacer(Modifier.width(20.u)); WatchQr() }
    }
}

@Composable
private fun Chip(text: String, fill: Color, size: Int, display: Boolean = false) = Box(
    Modifier.clip(RoundedCornerShape(50)).background(fill).border(2.5.u, Sunny.Ink, RoundedCornerShape(50)).padding(horizontal = 9.u, vertical = 1.u),
) { SText(text, size, display = display, weight = FontWeight.Black) }

/** One of the phone's coloured shapes in a little ink-rimmed tile. */
@Composable
fun ShapeTile(i: Int, size: Int) = Box(
    Modifier.size(size.u).clip(RoundedCornerShape((size / 4).u)).background(optionColor(i)).border(3.u, Sunny.Ink, RoundedCornerShape((size / 4).u)),
    contentAlignment = Alignment.Center,
) { OptionShape(i, (size / 2).u, color = Sunny.Ink) }

/** How an answer sticker shows at a reveal. */
enum class AnswerState { OPEN, RIGHT, WRONG }

/**
 * A big chunky answer sticker (Trivia): the phone's shape and colour, the answer, and at a reveal
 * the faces of who picked it, the right one lit with a tick and the rest faded.
 */
@Composable
fun AnswerSticker(i: Int, label: String, state: AnswerState, voters: List<Member>, modifier: Modifier = Modifier, tilt: Float = 0f) {
    val shape = RoundedCornerShape(26.u)
    Box(modifier.rotate(tilt).alpha(if (state == AnswerState.WRONG) 0.5f else 1f).scale(if (state == AnswerState.RIGHT) 1.05f else 1f)) {
        Row(
            Modifier.fillMaxSize().drop(Sunny.Ink, shape, 8.u).clip(shape).background(optionColor(i)).border(5.u, Sunny.Ink, shape).padding(horizontal = 26.u),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OptionShape(i, 38.u, color = Sunny.Ink)
            Spacer(Modifier.width(18.u))
            Text(label, Modifier.weight(1f), color = Sunny.Ink, fontFamily = Dijo.Display, fontWeight = FontWeight.Black, fontSize = (if (label.length > 18) 30 else 42).us, maxLines = 2)
            FaceRow(voters, 34)
        }
        if (state == AnswerState.RIGHT) Box(
            Modifier.align(Alignment.TopEnd).absoluteOffset(20.u, (-22).u).size(60.u).clip(CircleShape).background(Sunny.Lime).border(5.u, Sunny.Ink, CircleShape),
            contentAlignment = Alignment.Center,
        ) { SText("✓", 30, weight = FontWeight.Black) }
    }
}

/** Little overlapping faces: who voted for something. */
@Composable
fun FaceRow(people: List<Member>, size: Int, max: Int = 6) {
    val shown = people.take(max)
    if (shown.isEmpty()) return
    Box(Modifier.size((size + (shown.size - 1) * size * 3 / 4).u, size.u)) {
        shown.forEachIndexed { k, p -> Box(Modifier.absoluteOffset((k * size * 3 / 4).u, 0.u)) { Avatar(p.character, size.u, label = p.name) } }
    }
}

/** A rubber stamp ("CAUGHT!", "WINNER"), punched on at an angle. */
@Composable
fun Stamp(text: String, color: Color, modifier: Modifier = Modifier) = Box(
    modifier.rotate(-12f).background(Color.White.copy(alpha = 0.85f), RoundedCornerShape(16.u)).border(8.u, color, RoundedCornerShape(16.u))
        .padding(start = 18.u, end = 18.u, top = 8.u),
) { Text(text, color = color, fontFamily = Dijo.Display, fontWeight = FontWeight.Black, fontSize = 64.us, lineHeight = 64.us) }

/** A giant piece breaking in from the edge, gently bobbing. */
@Composable
fun Breakout(x: Int, y: Int, tilt: Float = 0f, content: @Composable () -> Unit) {
    val still = reducedMotion()
    val t = rememberInfiniteTransition(label = "breakout")
    val bob by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1_200), RepeatMode.Reverse), label = "bob")
    Box(Modifier.absoluteOffset(x.u, (y - if (still) 0f else 8f * bob).u).rotate(tilt)) { content() }
}

/** A white sticker label. */
@Composable
fun LabelSticker(text: String, modifier: Modifier = Modifier, size: Int = 26, fill: Color = Color.White, tilt: Float = -2f) = Box(
    modifier.rotate(tilt).drop(Sunny.Ink, RoundedCornerShape(16.u), 5.u).background(fill, RoundedCornerShape(16.u)).border(4.u, Sunny.Ink, RoundedCornerShape(16.u))
        .padding(horizontal = 18.u, vertical = 8.u),
) { Text(text, color = Sunny.Ink, fontFamily = Dijo.Display, fontWeight = FontWeight.Black, fontSize = size.us, lineHeight = (size * 1.15f).us, maxLines = 3, textAlign = TextAlign.Start) }
