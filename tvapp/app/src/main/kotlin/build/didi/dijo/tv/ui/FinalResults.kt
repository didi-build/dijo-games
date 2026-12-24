package build.didi.dijo.tv.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import build.didi.dijo.tv.core.game.block.GuessContent
import build.didi.dijo.tv.core.game.block.MostLikelySummary
import build.didi.dijo.tv.core.game.night.Member
import build.didi.dijo.tv.core.game.tv.DropIn
import build.didi.dijo.tv.core.game.tv.TvGame
import build.didi.dijo.tv.ui.sunny.Confetti
import build.didi.dijo.tv.ui.sunny.GameStage
import build.didi.dijo.tv.ui.sunny.SText
import build.didi.dijo.tv.ui.sunny.SunnyButton
import build.didi.dijo.tv.ui.sunny.STRIP_TOP
import build.didi.dijo.tv.ui.sunny.Sunny
import build.didi.dijo.tv.ui.sunny.drop
import build.didi.dijo.tv.ui.sunny.reducedMotion
import build.didi.dijo.tv.ui.sunny.u
import build.didi.dijo.tv.ui.sunny.us
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.roundToInt

/**
 * The final results, "Drop in" (D35): everyone falls onto the stage, last place first, bouncing and
 * squashing as they land; the winner drops last and hardest and shakes the screen. "And the winner
 * is…" waits at the top until then, and the winner's name springs out to finish it. Size is place:
 * the top three big with gold, silver and bronze rosettes, everyone else smaller along the bottom.
 * Each name sits on a white tag with the score in its own badge. Games with no points (Most Likely
 * To) rank who was called out most, by votes.
 */
@Composable
fun FinalResultsScreen(g: TvGame, verdicts: MostLikelySummary?, onPlayAgain: () -> Unit, onBack: () -> Unit, playAgain: FocusRequester) {
    val byVotes = verdicts != null
    val scores = if (verdicts != null) {
        val votes = verdicts.calledOut.toMap()
        g.players.map { it to (votes[it.id] ?: 0) }
    } else g.standings
    // An escape game (D36) places by the corridor: who got out, then the living by how far, then
    // the ghosts. Its scores become ranks so the drop follows that order; each badge says how far.
    val escape = g.escape
    val ranked = if (escape == null) scores else {
        val key = { m: Member -> Triple(m.id in escape.escaped, m.id !in escape.ghosts, escape.positionOf(m.id)) }
        val groups = scores.map { it.first }.groupBy(key).keys.toList()
        scores.map { (m, _) -> m to (groups.size - groups.indexOf(key(m))) }
    }
    val finishes = DropIn.finishes(ranked)
    val winners = DropIn.winners(finishes)
    val rounds = g.rounds.count { it is GuessContent }
    fun badge(m: Member, n: Int) = when {
        escape != null -> when {
            m.id in escape.escaped -> "★ escaped!"
            m.id in escape.ghosts -> "still haunting"
            else -> (escape.exit - escape.positionOf(m.id)).let { "$it step${if (it == 1) "" else "s"} away" }
        }
        byVotes -> "★ $n vote${if (n == 1) "" else "s"}"
        rounds > 0 -> "★ $n of $rounds right"
        else -> "★ $n pt${if (n == 1) "" else "s"}"
    }
    val tease = when {
        winners.isEmpty() -> if (byVotes) "The verdicts are in" else "Final scores"
        byVotes -> "Most called out is…"
        escape != null && escape.escaped.isNotEmpty() -> "First out of the house is…"
        escape != null -> "Closest to the door is…"
        else -> "And the winner is…"
    }
    val banner = if (winners.isEmpty()) "That's a wrap!" else winners.joinToString(" & ") { it.who.name } + "!"

    val still = reducedMotion()
    val times = remember(finishes) { DropIn.dropTimes(finishes) }
    val falls = remember(finishes) { finishes.mapIndexed { i, f -> DropIn.Fall(-(slot(i, finishes.size).second + 260.0), heavy = f.place == 1) } }
    var clock by remember(finishes) { mutableDoubleStateOf(if (still) 99.0 else 0.0) }
    var won by remember(finishes) { mutableStateOf(still) }
    val shake = remember { Animatable(0f) }
    LaunchedEffect(finishes, still) {
        if (still) return@LaunchedEffect
        var last = withFrameMillis { it }
        val end = DropIn.settleTime(finishes) + 3.0
        while (clock < end) {
            withFrameMillis { ms ->
                val dt = (ms - last) / 1000.0; last = ms
                clock += dt
                falls.forEachIndexed { i, f ->
                    if (clock >= times[i]) {
                        val wasLanded = f.landed
                        f.step(dt)
                        if (!wasLanded && f.landed && finishes[i].place == 1) won = true
                    }
                }
            }
        }
    }
    LaunchedEffect(won) {
        if (won && !still) shake.animateTo(0f, keyframes { durationMillis = 420; 18f at 80; -10f at 180; 5f at 300; 0f at 420 })
    }

    GameStage(g.game, Modifier.graphicsLayer { translationY = shake.value * density }) {
        if (won) Confetti(still)
        finishes.forEachIndexed { i, f ->
            val (x, y) = slot(i, finishes.size)
            val size = sizeOf(i, f.place)
            val fall = falls[i]
            val started = still || clock >= times[i]
            val landed = still || fall.landed
            // Reading the clock here redraws each frame while the drop runs.
            @Suppress("UNUSED_EXPRESSION") clock
            Finisher(
                f.who, f.place, badge(f.who, f.score), x, y, size,
                dy = if (still) 0f else if (started) fall.y.toFloat() else -2000f,
                scale = if (still) 1f else fall.scale.toFloat(), stretch = if (still) 1f else fall.stretch.toFloat(),
                landed = landed, crowned = f.place == 1 && winners.isNotEmpty(),
            )
        }
        TeaseAndBanner(tease, banner, won)
        ResultsBar(onPlayAgain, onBack, playAgain, if (byVotes) "No points: just the room's opinion" else "Play again asks everyone in or watching again")
    }
}

/** Where each finisher stands (their centre, in design units): the top three up front, the rest along the bottom. */
private fun slot(i: Int, n: Int): Pair<Int, Int> = when (i) {
    0 -> 640 to 330
    1 -> 320 to 350
    2 -> 960 to 355
    else -> {
        val rest = n - 3
        val rows = if (rest > 3) 2 else 1
        val perRow = (rest + rows - 1) / rows
        val k = i - 3
        val row = k / perRow
        val col = k % perRow
        // Each sits beside their tag (rosette, name, badge: about 300 wide), so the row is
        // centred on the faces and tags together.
        val step = minOf(340, 1180 / perRow)
        val left = 640 - (step * (perRow - 1) + 330) / 2 + 26
        (left + col * step) to (if (rows == 1) 548 else 505 + row * 62)
    }
}

/** Size is place: the top three big, everyone else small. */
private fun sizeOf(i: Int, place: Int) = if (i >= 3) 52 else when (place) { 1 -> 180; 2 -> 136; else -> 128 }

@Composable
private fun BoxScope.Finisher(
    m: Member, place: Int, badge: String, x: Int, y: Int, size: Int,
    dy: Float, scale: Float, stretch: Float, landed: Boolean, crowned: Boolean,
) {
    val big = size >= 100
    val left = x - size / 2
    val top = y - size / 2
    Box(
        Modifier.absoluteOffset(left.u, top.u).size(size.u).graphicsLayer {
            translationY = dy * density
            transformOrigin = TransformOrigin(0.5f, 1f)
            scaleX = scale / stretch
            scaleY = scale * stretch
        },
    ) {
        Avatar(m.character, size.u, label = m.name)
        if (crowned && landed) Box(Modifier.align(Alignment.TopCenter).absoluteOffset(y = (-size * 0.36f).u).graphicsLayer { rotationZ = -10f }) { Crown((size * 0.45f).roundToInt()) }
    }
    if (!landed) return
    if (big) {
        val rw = size * 116 / 180
        val k = size / 180f
        Rosette(place, rw, Modifier.absoluteOffset((x + size / 2 + (52 * k).roundToInt() - rw).u, (y + size / 2 + (64 * k).roundToInt() - rw * 6 / 5).u))
        Column(
            Modifier.absoluteOffset((x - 150).u, (y + size / 2 + 10).u).width(300.u),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.u),
        ) { NameTag(m.name, 22); PointsBadge(badge, 22) }
    } else {
        Row(
            Modifier.absoluteOffset((x + size / 2 + 6).u, (y - 30).u),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.u),
        ) { Rosette(place, 50, Modifier); NameTag(m.name, 18); PointsBadge(badge, 17) }
    }
}

@Composable
private fun NameTag(name: String, size: Int) = Box(
    Modifier.background(Color.White, RoundedCornerShape(50)).border(3.u, Sunny.Ink, RoundedCornerShape(50)).padding(horizontal = 12.u, vertical = 1.u),
) { SText(name, size, weight = FontWeight.Black) }

@Composable
private fun PointsBadge(text: String, size: Int) = Box(
    Modifier.drop(Sunny.Ink, RoundedCornerShape(8.u), 3.u).background(Sunny.Sun, RoundedCornerShape(8.u)).border(2.5.u, Sunny.Ink, RoundedCornerShape(8.u)).padding(horizontal = 10.u, vertical = 1.u),
) { SText(text, size, display = true, weight = FontWeight.Black) }

private val ROSETTES = listOf(
    Color(0xFFF0A500) to Sunny.Sun, // gold
    Color(0xFFA9B1C2) to Color(0xFFE3E7EE), // silver
    Color(0xFFC9773A) to Color(0xFFF0A56B), // bronze
)

private fun ordinal(n: Int) = "$n" + when { n % 100 in 11..13 -> "th"; n % 10 == 1 -> "st"; n % 10 == 2 -> "nd"; n % 10 == 3 -> "rd"; else -> "th" }

/** A place rosette that pops on as its character lands: gold, silver, bronze, then plain. */
@Composable
private fun Rosette(place: Int, width: Int, modifier: Modifier) {
    val pop = remember { Animatable(0f) }
    LaunchedEffect(Unit) { pop.animateTo(1f, spring(dampingRatio = 0.35f, stiffness = Spring.StiffnessMediumLow)) }
    val (outer, inner) = ROSETTES.getOrElse(place - 1) { Color.White to Color.White }
    val line = 4f
    Box(modifier.size(width.u, (width * 1.2f).u).graphicsLayer { scaleX = pop.value; scaleY = pop.value; rotationZ = 8f }, contentAlignment = Alignment.TopCenter) {
        Canvas(Modifier.fillMaxSize()) {
            val k = size.width / 100f
            fun path(vararg p: Float) = Path().apply { moveTo(p[0] * k, p[1] * k); for (i in 2 until p.size step 2) lineTo(p[i] * k, p[i + 1] * k); close() }
            val stroke = Stroke(line * k, join = StrokeJoin.Round)
            path(32f, 78f, 22f, 112f, 36f, 104f, 44f, 116f, 50f, 84f).let { drawPath(it, Sunny.Red); drawPath(it, Sunny.Ink, style = stroke) }
            path(68f, 78f, 78f, 112f, 64f, 104f, 56f, 116f, 50f, 84f).let { drawPath(it, Color(0xFF4DA3FF)); drawPath(it, Sunny.Ink, style = stroke) }
            val star = Path().apply {
                for (j in 0 until 24) {
                    val r = if (j % 2 == 0) 46f else 39f
                    val a = j * PI / 12
                    val px = (50 + r * cos(a)).toFloat() * k; val py = (50 + r * sin(a)).toFloat() * k
                    if (j == 0) moveTo(px, py) else lineTo(px, py)
                }
                close()
            }
            drawPath(star, outer); drawPath(star, Sunny.Ink, style = stroke)
            drawCircle(inner, 31 * k, Offset(50 * k, 50 * k)); drawCircle(Sunny.Ink, 31 * k, Offset(50 * k, 50 * k), style = Stroke(line * k))
        }
        Box(Modifier.size(width.u), contentAlignment = Alignment.Center) {
            Text(ordinal(place), color = Sunny.Ink, fontFamily = Dijo.Display, fontWeight = FontWeight.Black, fontSize = (width * 0.26f).us, maxLines = 1)
        }
    }
}

/** "And the winner is…" waits at the top; when the winner lands it steps aside and their name springs out. */
@Composable
private fun BoxScope.TeaseAndBanner(tease: String, banner: String, won: Boolean) {
    val shadowX = 14.u; val shadowY = 16.u; val asideX = 330.u; val asideY = 4.u
    val aside = remember { Animatable(if (won) 1f else 0f) }
    val pop = remember { Animatable(if (won) 1f else 0f) }
    LaunchedEffect(won) {
        if (!won) return@LaunchedEffect
        aside.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMediumLow))
    }
    LaunchedEffect(won) {
        if (!won) return@LaunchedEffect
        pop.animateTo(1f, spring(dampingRatio = 0.4f, stiffness = Spring.StiffnessLow))
    }
    if (won) Box(Modifier.align(Alignment.TopCenter).padding(top = 40.u).graphicsLayer {
        scaleX = pop.value; scaleY = pop.value; rotationZ = -3f
    }) {
        val shape = RoundedCornerShape(10.u)
        Box(
            Modifier.drawBehind { drawRect(Sunny.Ink.copy(alpha = 0.35f), topLeft = Offset(shadowX.toPx(), shadowY.toPx()), size = size) }
                .background(Sunny.Ink).border(6.u, Sunny.Ink).padding(6.u).border(8.u, Color.White, shape).background(Sunny.Ink, shape)
                .padding(start = 46.u, end = 46.u, top = 8.u, bottom = 4.u).testTag("winner-banner"),
        ) {
            Text(banner, color = Color.White, fontFamily = Dijo.Display, fontWeight = FontWeight.Black, fontSize = 76.us, lineHeight = 84.us, maxLines = 1)
        }
    }
    Box(Modifier.align(Alignment.TopCenter).padding(top = 22.u).graphicsLayer {
        translationX = -asideX.toPx() * aside.value
        translationY = -asideY.toPx() * aside.value
        val s = 1f - 0.15f * aside.value
        scaleX = s; scaleY = s; rotationZ = -2f
    }) {
        Box(Modifier.background(Sunny.Ink).padding(horizontal = 24.u, vertical = 8.u)) {
            Text(tease, color = Color.White, fontFamily = Dijo.Display, fontWeight = FontWeight.Black, fontSize = 30.us, maxLines = 1)
        }
    }
}

/** The cream bar along the bottom: Play again and Back to games, and a hint. */
@Composable
private fun BoxScope.ResultsBar(onPlayAgain: () -> Unit, onBack: () -> Unit, playAgain: FocusRequester, hint: String) {
    val edge = 5.u
    Row(
        Modifier.align(Alignment.BottomStart).fillMaxWidth().height((720 - STRIP_TOP).u).background(Sunny.Cream)
            .drawBehind { drawRect(Sunny.Ink, size = Size(size.width, edge.toPx())) }.padding(horizontal = 50.u),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.u),
    ) {
        SunnyButton("Play again", onPlayAgain, Modifier.focusRequester(playAgain))
        SunnyButton("Back to games", onBack)
        Spacer(Modifier.weight(1f))
        SText(hint, 18, color = Sunny.InkSoft, weight = FontWeight.ExtraBold)
        build.didi.dijo.tv.ui.sunny.WatchQr("Scan to join\nthe next game")
    }
}
