package build.didi.dijo.tv.ui

import build.didi.dijo.tv.ui.sunny.artSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.zIndex
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import build.didi.dijo.tv.core.game.night.Member
import build.didi.dijo.tv.core.game.tv.TvGame
import build.didi.dijo.tv.ui.sunny.DesignPage
import build.didi.dijo.tv.ui.sunny.PeopleMark
import build.didi.dijo.tv.ui.sunny.QrSticker
import build.didi.dijo.tv.ui.sunny.SText
import build.didi.dijo.tv.ui.sunny.Sticker
import build.didi.dijo.tv.ui.sunny.Sunny
import build.didi.dijo.tv.ui.sunny.SunnyWordmark
import build.didi.dijo.tv.ui.sunny.artOf
import build.didi.dijo.tv.ui.sunny.drop
import build.didi.dijo.tv.ui.sunny.reducedMotion
import build.didi.dijo.tv.ui.sunny.styleOf
import build.didi.dijo.tv.ui.sunny.u
import build.didi.dijo.tv.ui.sunny.us
import kotlin.math.ceil

/**
 * A game's page (D34): the game on the left (its logo, #vibes, hook, players, and Back and How to
 * play on the stage's base line), the lobby on the right. The stage shows only who is in; people
 * watching peek in from its sides; "Not in yet?" and the join code peek from behind it. A slanted
 * banner counts who's ready and a ticker along the bottom says who starts the game, from their phone.
 * [onHowToPlay] is focused when the page opens, so OK plays the tutorial straight away.
 */
@Composable
fun LobbyScreen(g: TvGame, joinUrl: String?, joinAddress: String?, onHowToPlay: (() -> Unit)? = null, onBack: () -> Unit = {}) {
    val style = styleOf(g.game)
    val art = artOf(style)
    val still = reducedMotion()
    DesignPage(Modifier.fillMaxSize().background(Sunny.Cream)) {
        SunnyWordmark(30, Modifier.absoluteOffset(48.u, 30.u))
        if (joinUrl != null) JoinCard(joinUrl, still)
        Stage(g, art?.stage, style.color, still)
        GameSide(g, onHowToPlay, onBack)
        Ticker(g, style.color, still, Modifier.align(Alignment.BottomStart))
        if (g.players.isNotEmpty()) ReadyBanner(g.players.size, style.color, Modifier.align(Alignment.BottomEnd).padding(end = 26.u, bottom = 36.u))
    }
}

/** The stage's box on the page (design units), and the scene's own 704 x 664 drawing scaled into it. */
private const val STAGE_X = 548
private const val STAGE_Y = 28
private const val STAGE_W = 704
private const val STAGE_H = 628
private const val SCENE_K = 0.9f

/** Where the scene stands its first players (scene units, feet), per game; from the design's scenes. */
private val SCENE_SPOTS: Map<String, List<Pair<Int, Int>>> = mapOf(
    "imposter" to listOf(110 to 540, 230 to 540, 352 to 540, 474 to 540, 594 to 540),
    "heads-up" to listOf(110 to 560, 240 to 520, 360 to 560, 480 to 520, 600 to 560),
    "most-likely-to" to listOf(150 to 600, 230 to 420, 352 to 370, 474 to 420, 554 to 600),
    "pictionary" to listOf(110 to 600, 230 to 600, 352 to 600, 474 to 600, 594 to 600),
    "quip-clash" to listOf(110 to 540, 230 to 600, 474 to 600, 594 to 540, 352 to 630),
    "telestrations" to listOf(110 to 600, 250 to 560, 352 to 600, 474 to 560, 594 to 600),
    "trivia" to listOf(110 to 580, 230 to 580, 352 to 580, 474 to 580, 594 to 580),
    "wavelength" to listOf(79 to 501, 166 to 378, 352 to 310, 538 to 378, 624 to 501),
)

/** Where [n] players stand, as (x, feet y) in design units on the page. */
internal fun stageSpots(gameId: String, ids: List<String>): List<Pair<Float, Float>> {
    val spots = SCENE_SPOTS[gameId]
    if (spots != null && ids.size <= spots.size) return spots.take(ids.size).map { (x, y) ->
        (STAGE_X + 352 + (x - 352) * SCENE_K) to (STAGE_Y + y * SCENE_K)
    }
    // More than the scene has places for: a loose crowd over the stage's floor.
    val w = STAGE_W - 140f
    val h = STAGE_H - 170f
    return crowdPositions(ids, w, h).map { (x, y) -> (STAGE_X + 70 + x) to (STAGE_Y + 110 + y + 60) }
}

@Composable
private fun Stage(g: TvGame, stageArt: Int?, color: Color, still: Boolean) {
    Box(Modifier.absoluteOffset((STAGE_X - 2).u, (STAGE_Y - 2).u).zIndex(1f)) {
        if (stageArt != null) {
            val (w, h) = artSize(stageArt)
            Image(painterResource(stageArt), null, Modifier.size(w.u, h.u))
        } else {
            Box(
                Modifier.size(STAGE_W.u, STAGE_H.u).drop(Sunny.Ink, RoundedCornerShape(44.u), 8.u).clip(RoundedCornerShape(44.u))
                    .background(color).border(4.u, Sunny.Ink, RoundedCornerShape(44.u)),
            )
        }
    }
    // The players who are in (only them: anyone still deciding knows to check their phone).
    val people = g.players
    val spots = stageSpots(g.game.id, people.map { it.id })
    val size = when { people.size > 12 -> 54; people.size > 8 -> 62; else -> 76 }
    // The scene's moving parts, over the still and under the people.
    if (stageArt != null) {
        val heads = spots.map { (x, y) -> Offset(352 + (x - STAGE_X - 352) / SCENE_K, (y - size - 52 - STAGE_Y) / SCENE_K) }
        StageMotion(
            g.game.id, LocalLiveClock.current, heads,
            Modifier.zIndex(1.5f).absoluteOffset(STAGE_X.u, STAGE_Y.u).size(STAGE_W.u, STAGE_H.u).clip(RoundedCornerShape(44.u)),
        )
    }
    people.forEachIndexed { i, m ->
        key(m.id) {
            val (x, y) = spots[i]
            val t = rememberInfiniteTransition(label = "bob")
            val bob by t.animateFloat(0f, if (still) 0f else -6f, infiniteRepeatable(tween(1600), RepeatMode.Reverse, androidx.compose.animation.core.StartOffset((i * 400) % 1600)), label = "b")
            Column(
                Modifier.zIndex(2f).absoluteOffset((x - 60).u, (y - size - 52).u).width(120.u),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.u),
            ) {
                // A soft light behind each character, so none disappears into a stage of its own colour.
                Box(Modifier.graphicsLayer { translationY = bob * density }, contentAlignment = Alignment.Center) {
                    Box(Modifier.size((size * 1.12f).u).clip(CircleShape).background(Color.White.copy(alpha = 0.55f)))
                    Avatar(m.character, size.u, label = m.name)
                }
                Box(Modifier.clip(RoundedCornerShape(50)).background(Color.White).border(2.u, Sunny.Ink, RoundedCornerShape(50)).padding(horizontal = 10.u, vertical = 2.u)) {
                    SText(m.name, 14, display = true, weight = FontWeight.ExtraBold)
                }
                val driving = m.id == g.driver?.id
                Box(
                    Modifier.clip(RoundedCornerShape(50)).background(if (driving) Sunny.Ink else Sunny.Lime)
                        .then(if (driving) Modifier else Modifier.border(2.u, Sunny.Ink, RoundedCornerShape(50)))
                        .padding(horizontal = 8.u, vertical = 1.u),
                ) { SText(if (driving) "Driving" else "In ✓", 11, color = if (driving) Color.White else Sunny.Ink) }
            }
        }
    }
    // People watching peek in from the stage's sides, half hidden by its edge: right first, then left.
    val shown = g.watchers.take(4)
    Box(Modifier.zIndex(2f).absoluteOffset(STAGE_X.u, STAGE_Y.u).size(STAGE_W.u, STAGE_H.u).clip(RoundedCornerShape(44.u))) {
        shown.forEachIndexed { i, m ->
            val right = i % 2 == 0
            val top = listOf(150, 122, 300, 280)[i]
            val t = rememberInfiniteTransition(label = "peek$i")
            val lean by t.animateFloat(0f, if (still) 0f else 1f, infiniteRepeatable(tween(2000 + i * 300), RepeatMode.Reverse), label = "l")
            Avatar(
                m.character, 120.u,
                Modifier.absoluteOffset((if (right) STAGE_W - 60 else -60).u, top.u).alpha(0.6f)
                    .graphicsLayer { translationX = (if (right) -10f else 10f) * lean * density; rotationZ = if (right) -16f else 16f },
            )
            Box(
                Modifier.absoluteOffset((if (right) STAGE_W - 140 else 8).u, (top + 124).u)
                    .clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.85f))
                    .border(2.u, Sunny.Ink.copy(alpha = 0.5f), RoundedCornerShape(50)).padding(horizontal = 8.u, vertical = 2.u),
            ) { SText("${m.name} · watching", 12, display = true, weight = FontWeight.ExtraBold, color = Sunny.Ink.copy(alpha = 0.75f)) }
        }
    }
    if (g.watchers.size > shown.size) {
        Box(Modifier.zIndex(2f).absoluteOffset((STAGE_X + 20).u, (STAGE_Y + 20).u).clip(RoundedCornerShape(50)).background(Color.White).padding(horizontal = 10.u, vertical = 4.u)) {
            SText("+${g.watchers.size - shown.size} watching", 12)
        }
    }
}

/** "Not in yet? Scan to join": a card tucked behind the stage's left edge that peeks out now and then. */
@Composable
private fun JoinCard(url: String, still: Boolean) {
    val t = rememberInfiniteTransition(label = "joinpeek")
    // Two quick peeks, then a long rest, on a 7 s loop.
    val p by t.animateFloat(
        0f, 0f,
        infiniteRepeatable(keyframes {
            durationMillis = 7000
            0f at 0; 0f at 1200; 1f at 1550; 0f at 1900; 0.8f at 2250; 0f at 2600; 0f at 7000
        }),
        label = "p",
    )
    val k = if (still) 0f else p
    Column(
        Modifier.zIndex(0f).absoluteOffset(432.u, 44.u).testTag("join-card")
            .graphicsLayer { rotationZ = -8f - 4f * k; translationX = -18f * k * density }
            .drop(Sunny.Ink, RoundedCornerShape(18.u), 5.u).clip(RoundedCornerShape(18.u)).background(Color.White)
            .border(3.u, Sunny.Ink, RoundedCornerShape(18.u)).padding(start = 12.u, top = 10.u, end = 12.u, bottom = 12.u),
    ) {
        QrSticker(url, 86, 0f)
        Spacer(Modifier.height(6.u))
        SText("Not in yet?", 15, display = true, weight = FontWeight.Black)
        SText("Scan to join", 12, color = Sunny.InkSoft)
    }
}

/** The game: logo, #vibes, hook, players; then Back and How to play on the stage's base line. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun GameSide(g: TvGame, onHowToPlay: (() -> Unit)?, onBack: () -> Unit) {
    val style = styleOf(g.game)
    val art = artOf(style)
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        repeat(20) { androidx.compose.runtime.withFrameMillis { }; if (runCatching { first.requestFocus() }.isSuccess) return@LaunchedEffect }
    }
    Column(Modifier.absoluteOffset(48.u, 0.u).width(470.u).fillMaxHeight().padding(bottom = 64.u)) {
        Spacer(Modifier.weight(1f))
        if (art != null) Sticker(art.line, 492, 232, label = g.game.title)
        else SText(g.game.title, 64, display = true, weight = FontWeight.Black, maxLines = 2)
        Spacer(Modifier.height(30.u))
        Row(horizontalArrangement = Arrangement.spacedBy(16.u)) {
            style.vibes.forEach { v -> Hashtag("#${v.lowercase()}", style.color) }
        }
        Spacer(Modifier.height(12.u))
        SText(style.hook, 34, display = true, weight = FontWeight.Black, maxLines = 2)
        Spacer(Modifier.height(10.u))
        Row(verticalAlignment = Alignment.CenterVertically) {
            PeopleMark(Sunny.InkSoft, 20.u)
            Spacer(Modifier.width(8.u))
            val r = g.game.players
            SText("${if (r.first == r.last) "${r.first}" else "${r.first}–${r.last}"} players", 16, color = Sunny.InkSoft, display = true, weight = FontWeight.ExtraBold)
        }
        Spacer(Modifier.height(26.u))
        Row(horizontalArrangement = Arrangement.spacedBy(12.u)) {
            Surface(
                onClick = onBack,
                modifier = Modifier.height(66.u).testTag("lobby-back").then(if (onHowToPlay == null) Modifier.focusRequester(first) else Modifier),
                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(18.u)),
                colors = ClickableSurfaceDefaults.colors(containerColor = Color.White, contentColor = Sunny.Ink, focusedContainerColor = Sunny.Ink, focusedContentColor = Color.White),
                border = ClickableSurfaceDefaults.border(border = Border(BorderStroke(4.u, Sunny.Ink))),
            ) { Box(Modifier.fillMaxHeight().padding(horizontal = 18.u), contentAlignment = Alignment.Center) { SText("‹ Back", 16, display = true, weight = FontWeight.Black, color = androidx.tv.material3.LocalContentColor.current) } }
            if (onHowToPlay != null) Surface(
                onClick = onHowToPlay,
                modifier = Modifier.weight(1f).height(66.u).focusRequester(first).testTag("how-to-play"),
                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(18.u)),
                colors = ClickableSurfaceDefaults.colors(containerColor = style.color, contentColor = Sunny.Ink, focusedContainerColor = style.color, focusedContentColor = Sunny.Ink),
                border = ClickableSurfaceDefaults.border(
                    border = Border(BorderStroke(4.u, Sunny.Ink)),
                    focusedBorder = Border(BorderStroke(5.u, Sunny.Ink)),
                ),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
            ) {
                Row(Modifier.fillMaxHeight().padding(horizontal = 16.u), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(34.u).clip(CircleShape).background(Color.White).border(3.u, Sunny.Ink, CircleShape), contentAlignment = Alignment.Center) {
                        StrokeIcon(Icons.PLAY, 16.u, Sunny.Ink, width = 2.6f)
                    }
                    Spacer(Modifier.width(12.u))
                    Column {
                        SText("How to play", 19, display = true, weight = FontWeight.Black)
                        SText("30-second tour · the lobby stays live behind it", 12, color = Sunny.InkSoft)
                    }
                }
            }
        }
    }
}

/** A vibe word with a highlighter stroke in the game's colour behind its lower half. */
@Composable
private fun Hashtag(text: String, color: Color) = Box(
    Modifier.drawBehind {
        drawRect(color, Offset(0f, size.height * 0.56f), Size(size.width, size.height * 0.34f))
    }.padding(horizontal = 2.u),
) { SText(text, 22, display = true, weight = FontWeight.Black) }

/** "N READY TO PLAY" on a slanted ink banner with a game-coloured edge. */
@Composable
private fun ReadyBanner(n: Int, color: Color, modifier: Modifier) {
    val slant = remember {
        GenericShape { s, _ ->
            val d = s.height * 0.22f
            moveTo(d, 0f); lineTo(s.width, 0f); lineTo(s.width - d, s.height); lineTo(0f, s.height); close()
        }
    }
    Row(
        modifier.zIndex(3f).testTag("ready-banner").rotate(-5f).drop(color, slant, 6.u)
            .clip(slant).background(Sunny.Ink).padding(start = 26.u, end = 30.u, top = 6.u, bottom = 6.u),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SText("$n", 46, color = Sunny.Lime, display = true, weight = FontWeight.Black)
        Spacer(Modifier.width(12.u))
        SText("READY TO PLAY", 26, color = Color.White, display = true, weight = FontWeight.Black)
    }
}

/** The ticker along the screen's bottom: who starts the game, from their phone. */
@Composable
private fun Ticker(g: TvGame, color: Color, still: Boolean, modifier: Modifier) {
    val line = when {
        g.driver != null -> "${g.driver!!.name} starts it from their phone"
        g.players.isEmpty() -> "Check your phone: are you in, or watching?"
        else -> "The first to say they're in starts the game"
    }
    val t = rememberInfiniteTransition(label = "ticker")
    val shift by t.animateFloat(0f, if (still) 0f else 1f, infiniteRepeatable(tween(24_000, easing = LinearEasing)), label = "s")
    val rule = 3.u
    var itemW by remember { mutableFloatStateOf(0f) }
    Box(
        modifier.zIndex(2.5f).fillMaxWidth().height(40.u).background(Color.White)
            .drawBehind { drawRect(Sunny.Ink, Offset.Zero, Size(size.width, rule.toPx())) }.clip(RoundedCornerShape(0)),
    ) {
        Row(
            Modifier.wrapContentWidth(Alignment.Start, unbounded = true).padding(top = 3.u).fillMaxHeight()
                .graphicsLayer { translationX = -itemW * shift },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            repeat(6) { i ->
                Row(
                    (if (i == 0) Modifier.onGloballyPositioned { itemW = it.size.width.toFloat() } else Modifier).padding(horizontal = 26.u),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PhoneMark(Sunny.Ink, 20.u)
                    Spacer(Modifier.width(8.u))
                    SText(line, 17, display = true, weight = FontWeight.ExtraBold)
                    Spacer(Modifier.width(44.u))
                    Box(Modifier.size(10.u).clip(CircleShape).background(color).border(2.u, Sunny.Ink, CircleShape))
                }
            }
        }
    }
}

@Composable
private fun PhoneMark(color: Color, size: Dp) = Canvas(Modifier.size(size * 0.66f, size)) {
    val w = this.size.width; val h = this.size.height; val sw = w * 0.16f
    drawRoundRect(color, Offset(sw / 2, sw / 2), Size(w - sw, h - sw), androidx.compose.ui.geometry.CornerRadius(w * 0.22f), style = androidx.compose.ui.graphics.drawscope.Stroke(sw))
    drawCircle(color, w * 0.08f, Offset(w / 2, h * 0.8f))
}

/** Loose, stable positions for [n] characters in a [w] x [h] stage: a jittered grid, rows offset. */
internal fun crowdPositions(ids: List<String>, w: Float, h: Float): List<Pair<Float, Float>> {
    val n = ids.size
    if (n == 0) return emptyList()
    val cols = when { n <= 2 -> n; n <= 4 -> 2; n <= 9 -> 3; else -> 4 }
    val rows = ceil(n / cols.toFloat()).toInt()
    val cw = w / cols
    val rh = h / rows
    fun jitter(s: String, k: Int): Float { var x = k; for (c in s) x = (x * 31 + c.code) % 9973; return (x % 1000) / 1000f - 0.5f }
    return ids.mapIndexed { i, id ->
        val r = i / cols
        val inRow = if (r == rows - 1) n - r * cols else cols
        val c = i % cols
        val shift = (cols - inRow) * cw / 2 + if (r % 2 == 1) cw * 0.18f else -cw * 0.08f
        (shift + (c + 0.5f) * cw + jitter(id, 7) * cw * 0.34f) to ((r + 0.5f) * rh + jitter(id, 13) * rh * (if (rows >= 4) 0.12f else 0.3f))
    }
}

