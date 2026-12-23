package build.didi.dijo.tv.ui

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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.tv.material3.Text
import build.didi.dijo.tv.core.game.block.ChainItem
import build.didi.dijo.tv.core.game.block.Drawing
import build.didi.dijo.tv.core.game.block.PictionaryBlock
import build.didi.dijo.tv.core.game.block.PictionaryPlay
import build.didi.dijo.tv.core.game.block.TelestrationsPhase
import build.didi.dijo.tv.core.game.block.TelestrationsPlay
import build.didi.dijo.tv.core.game.night.Member
import build.didi.dijo.tv.core.game.night.RoundState
import build.didi.dijo.tv.core.game.tv.TvGame
import build.didi.dijo.tv.core.game.tv.TvRound
import build.didi.dijo.tv.ui.sunny.Breakout
import build.didi.dijo.tv.ui.sunny.LabelSticker
import build.didi.dijo.tv.ui.sunny.SText
import build.didi.dijo.tv.ui.sunny.SlantBanner
import build.didi.dijo.tv.ui.sunny.Stamp
import build.didi.dijo.tv.ui.sunny.StripMark
import build.didi.dijo.tv.ui.sunny.Sunny
import build.didi.dijo.tv.ui.sunny.drop
import build.didi.dijo.tv.ui.sunny.u
import build.didi.dijo.tv.ui.sunny.us

// The drawing games on the Breakout screens (D35, C1c): Doodle Dash and Mixed Signals. Nothing
// secret shows before its reveal: never the word being drawn, and nothing anyone made while the
// chains are still going round.

fun isSunnyDrawing(r: TvRound) = r.live is PictionaryPlay || r.live is TelestrationsPlay

@Composable
fun BoxScope.SunnyDrawingBody(g: TvGame, r: TvRound, names: Map<String, Member>) {
    when (val p = r.live) {
        is PictionaryPlay -> when {
            r.state == RoundState.REVEAL || p.drawer == null -> DoodleGallery(p, names)
            p.drawing -> DoodleLive(p, names)
            else -> DoodleBetween(p, names)
        }
        is TelestrationsPlay -> when (p.phase) {
            TelestrationsPhase.WRITE, TelestrationsPhase.DRAW, TelestrationsPhase.GUESS -> ChainsGoingRound(p, g.players)
            TelestrationsPhase.SHOW -> ChainStep(p, names)
            TelestrationsPhase.VOTE, TelestrationsPhase.RESULT -> ChainVote(p, names)
            TelestrationsPhase.DONE -> { SlantBanner("Every chain, played"); Pencil(560, 200, 300, -20f) }
        }
        else -> {}
    }
}

fun drawingMark(r: TvRound, m: Member): StripMark? = when (val p = r.live) {
    is PictionaryPlay -> when {
        r.state == RoundState.REVEAL -> StripMark.Points(p.points()[m.id] ?: 0)
        m.id == p.drawer -> StripMark.Role(if (p.drawing) "drawing" else "picking")
        m.id in p.got -> StripMark.In
        else -> StripMark.Plain
    }
    is TelestrationsPlay -> when (p.phase) {
        TelestrationsPhase.WRITE, TelestrationsPhase.DRAW, TelestrationsPhase.GUESS -> if (m.id in p.done) StripMark.In else StripMark.Waiting
        TelestrationsPhase.VOTE -> if (m.id in p.votes) StripMark.In else StripMark.Waiting
        TelestrationsPhase.RESULT, TelestrationsPhase.DONE -> StripMark.Points(p.points()[m.id] ?: 0)
        else -> StripMark.Plain
    }
    else -> null
}

fun drawingHint(r: TvRound, names: Map<String, Member>, driver: Member?): String? {
    fun name(id: String?) = id?.let { names[it]?.name ?: it } ?: "Someone"
    return when (val p = r.live) {
        is PictionaryPlay -> when {
            r.state == RoundState.REVEAL -> driver?.let { "${it.name} moves on from their phone" } ?: ""
            p.drawing -> "Guess on your phone · the quicker, the more points"
            else -> "The word shows on ${name(p.drawer)}'s phone only"
        }
        is TelestrationsPlay -> when (p.phase) {
            TelestrationsPhase.WRITE, TelestrationsPhase.DRAW, TelestrationsPhase.GUESS -> "Nothing shows here until the reveal"
            TelestrationsPhase.SHOW -> "${driver?.name ?: "The driver"} shows the next step from their phone"
            TelestrationsPhase.VOTE -> "Vote on your phone · not your own"
            TelestrationsPhase.RESULT -> "1 point per vote to whoever made it"
            TelestrationsPhase.DONE -> driver?.let { "${it.name} moves on from their phone" } ?: ""
        }
        else -> null
    }
}

// ---- pieces ----

/** A drawing on a paper sticker, [width] design units wide. */
@Composable
private fun Paper(width: Int, modifier: Modifier = Modifier, tilt: Float = 0f, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape((width / 24).coerceAtLeast(10).u)
    Box(
        modifier.rotate(tilt).width(width.u).drop(Sunny.Ink, shape, 7.u).background(Color.White, shape).border(5.u, Sunny.Ink, shape).padding(8.u),
    ) { content() }
}

@Composable
private fun Drawn(item: ChainItem?, strokes: List<build.didi.dijo.tv.core.game.block.Stroke>?, corner: Dp) =
    Sketch(strokes ?: item?.strokes.orEmpty(), Modifier.fillMaxWidth(), corner = corner)

/** A text step drawn like a sketch: the same paper shape, the words big in the middle. */
@Composable
private fun Written(text: String, size: Int) = Box(
    Modifier.fillMaxWidth().aspectRatio(Drawing.WIDTH / Drawing.HEIGHT.toFloat()).background(Sunny.Sun.copy(alpha = 0.35f), RoundedCornerShape(10.u)).padding(12.u),
    contentAlignment = Alignment.Center,
) { Text("“$text”", color = Sunny.Ink, fontFamily = Dijo.Display, fontWeight = FontWeight.Black, fontSize = size.us, lineHeight = (size * 1.1f).us, maxLines = 4, textAlign = TextAlign.Center) }

/** The drawing games' giant pencil, bobbing at the edge. */
@Composable
private fun Pencil(x: Int, y: Int, length: Int, tilt: Float) = Breakout(x, y, tilt) {
    val line = 6.u
    Canvas(Modifier.size((length * 0.26f).u, length.u)) {
        val w = size.width; val h = size.height; val s = line.toPx()
        val body = Path().apply { moveTo(0f, h * 0.22f); lineTo(w, h * 0.22f); lineTo(w, h * 0.78f); lineTo(w / 2, h); lineTo(0f, h * 0.78f); close() }
        drawRoundRect(Color(0xFFFF9EC4), Offset(0f, 0f), Size(w, h * 0.16f), androidx.compose.ui.geometry.CornerRadius(w * 0.3f))
        drawRect(Color(0xFFCFD3DC), Offset(0f, h * 0.14f), Size(w, h * 0.08f))
        drawPath(body, Sunny.Sun)
        val wood = Path().apply { moveTo(0f, h * 0.78f); lineTo(w, h * 0.78f); lineTo(w / 2, h); close() }
        drawPath(wood, Color(0xFFF3C98B))
        val tip = Path().apply { moveTo(w * 0.36f, h * 0.935f); lineTo(w * 0.64f, h * 0.935f); lineTo(w / 2, h); close() }
        drawPath(tip, Sunny.Ink)
        drawLine(Sunny.Ink.copy(alpha = 0.25f), Offset(w / 3, h * 0.22f), Offset(w / 3, h * 0.78f), s * 0.6f)
        drawLine(Sunny.Ink.copy(alpha = 0.25f), Offset(2 * w / 3, h * 0.22f), Offset(2 * w / 3, h * 0.78f), s * 0.6f)
        val outline = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, w, h * 0.2f, w * 0.3f, w * 0.3f)) }
        drawPath(outline, Sunny.Ink, style = Stroke(s))
        drawPath(body, Sunny.Ink, style = Stroke(s, join = androidx.compose.ui.graphics.StrokeJoin.Round))
        drawLine(Sunny.Ink, Offset(0f, h * 0.78f), Offset(w, h * 0.78f), s)
    }
}

/** A drawer giant with their pencil. */
@Composable
private fun Drawer(m: Member?, x: Int = 1010, y: Int = 300, size: Int = 300) {
    m ?: return
    Breakout(x, y) { Avatar(m.character, size.u, label = m.name) }
    Pencil(x - 40, y - 60, 230, -28f)
}

@Composable
private fun Chip(m: Member?, text: String, trailing: String?, fill: Color, faded: Boolean = false) {
    val shape = RoundedCornerShape(50)
    Row(
        Modifier.alpha(if (faded) 0.75f else 1f).drop(Sunny.Ink, shape, 4.u).background(fill, shape).border(3.5.u, Sunny.Ink, shape).padding(start = 6.u, end = 16.u, top = 5.u, bottom = 5.u),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.u),
    ) {
        m?.let { Avatar(it.character, 32.u, label = it.name) }
        SText(text, 22, weight = FontWeight.Black)
        trailing?.let { SText(it, 20, display = true, weight = FontWeight.Black) }
    }
}

// ---- Doodle Dash ----

@Composable
private fun BoxScope.DoodleLive(p: PictionaryPlay, names: Map<String, Member>) {
    val drawer = p.drawer?.let(names::get)
    SlantBanner("${drawer?.name ?: "Someone"} is drawing")
    Paper(560, Modifier.absoluteOffset(70.u, 160.u), tilt = -1.5f) { Drawn(null, p.sketch.strokes, 14.u) }
    Column(Modifier.absoluteOffset(670.u, 170.u).width(330.u), verticalArrangement = Arrangement.spacedBy(10.u)) {
        if (p.got.isEmpty()) LabelSticker("Nobody's got it yet", size = 22, fill = Sunny.Sun)
        p.got.forEachIndexed { i, id -> Chip(names[id], "${names[id]?.name ?: id} got it!", "+${PictionaryBlock.guessPoints(i)}", Sunny.Lime) }
        Spacer(Modifier.size(6.u))
        p.wrong.takeLast(4).reversed().forEach { g -> Chip(names[g.player], "✗ ${g.text}", null, Color.White, faded = true) }
    }
    Drawer(drawer)
}

/** Between turns: the last word and its drawing, now safe to show; before the first, how it works. */
@Composable
private fun BoxScope.DoodleBetween(p: PictionaryPlay, names: Map<String, Member>) {
    val drawer = p.drawer?.let(names::get)
    SlantBanner("${drawer?.name ?: "Someone"} is picking a word")
    val last = p.turns.lastOrNull()
    if (last == null) {
        LabelSticker("Everyone draws once.\nGuess on your phone: the quicker\nyou get it, the more you score.", Modifier.absoluteOffset(80.u, 200.u), size = 30)
    } else {
        Paper(500, Modifier.absoluteOffset(70.u, 170.u), tilt = -2f) { Drawn(null, last.strokes, 12.u) }
        Column(Modifier.absoluteOffset(620.u, 180.u).width(380.u), verticalArrangement = Arrangement.spacedBy(10.u)) {
            SText("${names[last.drawer]?.name ?: last.drawer} drew", 22, weight = FontWeight.ExtraBold)
            Box(Modifier.rotate(-3f).drop(Sunny.Ink, RoundedCornerShape(18.u), 6.u).background(Sunny.Sun, RoundedCornerShape(18.u)).border(5.u, Sunny.Ink, RoundedCornerShape(18.u)).padding(horizontal = 22.u, vertical = 6.u)) {
                SText(last.word ?: "(skipped)", 46, display = true, weight = FontWeight.Black, maxLines = 2)
            }
            Spacer(Modifier.size(4.u))
            if (last.got.isEmpty()) SText("Nobody got it.", 22, weight = FontWeight.Bold)
            last.got.forEachIndexed { i, id -> Chip(names[id], names[id]?.name ?: id, "+${PictionaryBlock.guessPoints(i)}", Sunny.Lime) }
        }
    }
    Drawer(drawer)
}

/** The round's end: every drawing, pinned up with its word. */
@Composable
private fun BoxScope.DoodleGallery(p: PictionaryPlay, names: Map<String, Member>) {
    SlantBanner("Everyone has drawn")
    val turns = p.turns.take(8)
    val big = turns.size <= 3
    val width = if (big) 340 else 250
    val cols = if (big) 3 else 4
    turns.forEachIndexed { i, t ->
        val x = 70 + (i % cols) * (width + 40)
        val y = if (big || turns.size <= cols) 200 else 150 + (i / cols) * 225
        Paper(width, Modifier.absoluteOffset(x.u, y.u), tilt = if (i % 2 == 0) -2.5f else 2f) {
            Column(verticalArrangement = Arrangement.spacedBy(2.u)) {
                Drawn(null, t.strokes, 8.u)
                SText(t.word ?: "(skipped)", if (big) 28 else 20, display = true, weight = FontWeight.Black)
                SText("${names[t.drawer]?.name ?: t.drawer} · ${t.got.size} got it", if (big) 17 else 14, weight = FontWeight.Bold)
            }
        }
    }
}

// ---- Mixed Signals ----

private fun kindOf(item: ChainItem, i: Int) = when { item.isDrawing -> "drew"; i == 0 -> "wrote"; else -> "guessed" }

/** While chains go round: who's done with this step (never what they made), and how far along. */
@Composable
private fun BoxScope.ChainsGoingRound(p: TelestrationsPlay, players: List<Member>) {
    SlantBanner(
        when (p.phase) {
            TelestrationsPhase.WRITE -> "Everyone's writing something to draw"
            TelestrationsPhase.DRAW -> "Everyone's drawing someone else's ${if (p.step == 1 && p.steps % 2 == 0) "word" else "guess"}"
            else -> "Everyone's guessing someone else's drawing"
        },
    )
    val cols = if (players.size > 8) 5 else minOf(players.size, 4).coerceAtLeast(1)
    val card = if (players.size > 4) 120 else 160
    Column(Modifier.absoluteOffset(70.u, 220.u).width(860.u), verticalArrangement = Arrangement.spacedBy(16.u)) {
        players.chunked(cols).forEachIndexed { row, line ->
            Row(horizontalArrangement = Arrangement.spacedBy(22.u)) {
                line.forEachIndexed { k, m ->
                    val done = m.id in p.done
                    PersonCard(m, card, tilt = if ((row + k) % 2 == 0) -3f else 3f, faded = !done, tag = if (done) "Done ✓" else "Working…")
                }
            }
        }
    }
    Row(Modifier.absoluteOffset(70.u, 540.u), horizontalArrangement = Arrangement.spacedBy(10.u), verticalAlignment = Alignment.CenterVertically) {
        SText("Step ${p.step + 1} of ${p.steps + 1}", 22, weight = FontWeight.Black)
        (0..p.steps).forEach { s ->
            Box(Modifier.size(if (s == p.step) 30.u else 22.u).background(if (s < p.step) Sunny.Ink else if (s == p.step) Sunny.Sun else Color.White, RoundedCornerShape(50)).border(3.5.u, Sunny.Ink, RoundedCornerShape(50)))
        }
    }
    Pencil(1020, 170, 360, 22f)
}

/** One chain, step by step: the newest step big, the chain so far beside it. */
@Composable
private fun BoxScope.ChainStep(p: TelestrationsPlay, names: Map<String, Member>) {
    val chain = p.chains[p.chainShown]
    SlantBanner("${names[p.order[p.chainShown]]?.name ?: p.order[p.chainShown]}'s chain")
    val current = chain.getOrNull(p.shown - 1) ?: return
    Paper(560, Modifier.absoluteOffset(70.u, 160.u), tilt = -1.5f) {
        if (current.isDrawing) Drawn(current, null, 14.u) else Written(current.text.orEmpty(), 46)
    }
    LabelSticker("${names[current.author]?.name ?: current.author} ${kindOf(current, p.shown - 1)}", Modifier.absoluteOffset(440.u, 135.u), size = 22, fill = Sunny.Sun, tilt = 4f)
    Column(Modifier.absoluteOffset(690.u, 165.u).width(520.u), verticalArrangement = Arrangement.spacedBy(10.u)) {
        SText("Step ${p.shown} of ${chain.size}", 22, weight = FontWeight.Black)
        chain.forEachIndexed { i, item ->
            val seen = i < p.shown
            val now = i == p.shown - 1
            val shape = RoundedCornerShape(16.u)
            Row(
                Modifier.fillMaxWidth().alpha(if (seen) 1f else 0.5f).drop(Sunny.Ink, shape, if (now) 5.u else 3.u)
                    .background(if (now) Sunny.Lime else Color.White, shape).border(if (now) 4.u else 3.u, Sunny.Ink, shape).padding(horizontal = 12.u, vertical = 6.u),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.u),
            ) {
                names[item.author]?.let { Avatar(it.character, 34.u, label = it.name) }
                SText(kindOf(item, i), 16, Modifier.width(70.u), color = Sunny.InkSoft, weight = FontWeight.ExtraBold)
                SText(if (!seen) "?" else if (item.isDrawing) "(a drawing)" else item.text.orEmpty(), 22, weight = FontWeight.Black)
            }
        }
    }
}

/** The vote on a chain: every step side by side; at the result, the favourite stamped. */
@Composable
private fun BoxScope.ChainVote(p: TelestrationsPlay, names: Map<String, Member>) {
    val chain = p.chains[p.chainShown]
    val result = p.phase == TelestrationsPhase.RESULT
    SlantBanner(if (result) "The room's favourite" else "Vote for the funniest moment")
    val winners = if (result) p.winners(p.chainShown).toSet() else emptySet()
    val counts = if (result) p.chainVotes.lastOrNull().orEmpty().values.groupingBy { it }.eachCount() else emptyMap()
    val n = chain.size.coerceAtLeast(1)
    val gap = 24
    val width = ((1140 - gap * (n - 1)) / n).coerceAtMost(320)
    chain.forEachIndexed { i, item ->
        val win = i in winners
        val x = 70 + i * (width + gap)
        Paper(width, Modifier.absoluteOffset(x.u, (if (win) 190 else 210).u), tilt = if (i % 2 == 0) -2f else 2f) {
            Column(verticalArrangement = Arrangement.spacedBy(4.u)) {
                if (item.isDrawing) Drawn(item, null, 8.u) else Written(item.text.orEmpty(), if (width > 260) 26 else 20)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.u)) {
                    names[item.author]?.let { Avatar(it.character, 28.u, label = it.name) }
                    SText("${names[item.author]?.name ?: item.author} ${kindOf(item, i)}", 16, Modifier.weight(1f), weight = FontWeight.ExtraBold)
                    if (result) SText("${counts[i] ?: 0}", 26, display = true, weight = FontWeight.Black, color = if (win) Sunny.Ink else Sunny.InkMute)
                }
            }
        }
        if (win) Stamp("FAVOURITE!", Sunny.Red, Modifier.absoluteOffset((x - 20).u, (230 + width * 3 / 4 + 70).u).rotate(-6f))
    }
}
