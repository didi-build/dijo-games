package build.didi.dijo.tv.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke as PenStroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import build.didi.dijo.tv.core.game.block.ChainItem
import build.didi.dijo.tv.core.game.block.Drawing
import build.didi.dijo.tv.core.game.block.PictionaryBlock
import build.didi.dijo.tv.core.game.block.PictionaryPlay
import build.didi.dijo.tv.core.game.block.Stroke
import build.didi.dijo.tv.core.game.block.TelestrationsPhase
import build.didi.dijo.tv.core.game.block.TelestrationsPlay
import build.didi.dijo.tv.core.game.night.Member
import build.didi.dijo.tv.core.game.night.RoundState
import build.didi.dijo.tv.core.game.tv.TvRound

// Drawing rounds on the TV (D31, design "Wave 4"): Pictionary's live drawing and guesses,
// Telestrations' progress and its chains. Nothing secret shows before its reveal: never the
// word being drawn, and no drawing or guess while the chains are still going round.

private val Paper = Color(0xFFF6F3EA)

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

private fun nameOf(names: Map<String, Member>, id: String?) = id?.let { names[it]?.name ?: it } ?: "Someone"

fun drawingHeadline(r: TvRound, names: Map<String, Member>): Pair<String, String>? = when (val p = r.live) {
    is PictionaryPlay -> "Pictionary" to when {
        r.state == RoundState.REVEAL -> "Everyone has drawn"
        p.drawing -> "${nameOf(names, p.drawer)} is drawing"
        else -> "${nameOf(names, p.drawer)} is picking a word"
    }
    is TelestrationsPlay -> when (p.phase) {
        TelestrationsPhase.WRITE -> "Telestrations" to "Everyone's writing something to draw"
        TelestrationsPhase.DRAW -> "Telestrations" to "Everyone's drawing someone else's ${if (p.step == 1 && p.steps % 2 == 0) "word" else "guess"}"
        TelestrationsPhase.GUESS -> "Telestrations" to "Everyone's guessing someone else's drawing"
        TelestrationsPhase.SHOW -> "${nameOf(names, p.order[p.chainShown])}'s chain" to "Step ${p.shown} of ${p.chains[p.chainShown].size}"
        TelestrationsPhase.VOTE -> "${nameOf(names, p.order[p.chainShown])}'s chain" to "Vote for the funniest moment"
        TelestrationsPhase.RESULT -> "${nameOf(names, p.order[p.chainShown])}'s chain" to "The room's favourite"
        TelestrationsPhase.DONE -> "Telestrations" to "Every chain, played"
    }
    else -> null
}

fun drawingStepLabel(r: TvRound, title: String): String? = when (val p = r.live) {
    is PictionaryPlay -> "$title · turn ${(p.drawer?.let { p.order.indexOf(it) } ?: (p.order.size - 1)) + 1} of ${p.order.size}"
    is TelestrationsPlay -> when (p.phase) {
        TelestrationsPhase.WRITE -> "$title · step 1 of ${p.steps + 1} · write"
        TelestrationsPhase.DRAW, TelestrationsPhase.GUESS -> "$title · step ${p.step + 1} of ${p.steps + 1} · ${p.phase.name.lowercase()}"
        else -> "$title · chain ${p.chainShown + 1} of ${p.order.size}"
    }
    else -> null
}

fun drawingFooter(r: TvRound, names: Map<String, Member>): String? = when (val p = r.live) {
    is PictionaryPlay -> when {
        r.state == RoundState.REVEAL -> "Guessers 3 · 2 · then 1 · the drawer gets 1 per right guess"
        p.drawing -> "Guess on your phone · ${p.got.size} of ${p.order.size - 1} got it"
        else -> "The word shows on ${nameOf(names, p.drawer)}'s phone only"
    }
    is TelestrationsPlay -> when (p.phase) {
        TelestrationsPhase.WRITE, TelestrationsPhase.DRAW, TelestrationsPhase.GUESS -> "Nothing shows here until the reveal · ${p.done.size} of ${p.order.size} done"
        TelestrationsPhase.SHOW -> "The driver shows the next step from their phone"
        TelestrationsPhase.VOTE -> "Vote on your phone · not your own · ${p.votes.size} voted"
        TelestrationsPhase.RESULT -> "1 point per vote to whoever made it"
        TelestrationsPhase.DONE -> "1 point per vote for your moments"
    }
    else -> null
}

/** The body of a drawing round, or false if [r] isn't one. */
@Composable
fun DrawingBody(r: TvRound, players: List<Member>, names: Map<String, Member>, accent: Color): Boolean {
    when (val p = r.live) {
        is PictionaryPlay -> when {
            r.state == RoundState.REVEAL -> PictionarySummary(p, names)
            p.drawing -> PictionaryLive(p, names, accent)
            else -> PictionaryBetween(p, names, accent)
        }
        is TelestrationsPlay -> when (p.phase) {
            TelestrationsPhase.WRITE, TelestrationsPhase.DRAW, TelestrationsPhase.GUESS -> Working(players, p.done, p.step, p.steps, accent)
            TelestrationsPhase.SHOW -> ChainShow(p, names, accent)
            TelestrationsPhase.VOTE, TelestrationsPhase.RESULT -> ChainVote(p, names, accent)
            TelestrationsPhase.DONE -> Body("Scores are in.", 20.sp)
        }
        else -> return false
    }
    return true
}

// ---- Pictionary ----

@Composable
private fun PictionaryLive(p: PictionaryPlay, names: Map<String, Member>, accent: Color) = Row(Modifier.fillMaxSize()) {
    Sketch(p.sketch.strokes, Modifier.fillMaxHeight())
    Spacer(Modifier.width(32.dp))
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (p.got.isNotEmpty()) {
            Eyebrow("Got it", accent)
            p.got.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { id ->
                        val place = p.got.indexOf(id)
                        Row(
                            Modifier.clip(RoundedCornerShape(50)).background(accent.copy(alpha = 0.14f)).border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(50)).padding(start = 6.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            names[id]?.let { Avatar(it.character, 28.dp, label = it.name) }
                            Display(nameOf(names, id), 18.sp, maxLines = 1, weight = FontWeight.ExtraBold)
                            Body("+${PictionaryBlock.guessPoints(place)}", 14.sp, color = accent, maxLines = 1)
                        }
                    }
                }
            }
        }
        Eyebrow("Wrong guesses", Dijo.Bad)
        val wrong = p.wrong.takeLast(5).reversed()
        if (wrong.isEmpty()) Body("None yet.", 18.sp)
        wrong.forEachIndexed { i, g ->
            Row(
                Modifier.fillMaxWidth().alpha(1f - i * 0.15f).clip(RoundedCornerShape(14.dp)).background(Dijo.Surface).border(1.dp, Dijo.Line, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                names[g.player]?.let { Avatar(it.character, 28.dp, label = it.name) }
                Body(nameOf(names, g.player), 15.sp, Modifier.width(80.dp), maxLines = 1)
                Display(g.text, 22.sp, maxLines = 1, color = Dijo.InkSoft)
            }
        }
    }
}

/** Between turns: the last word, its drawing and who got it; or, before the first, how it works. */
@Composable
private fun PictionaryBetween(p: PictionaryPlay, names: Map<String, Member>, accent: Color) = Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
    val last = p.turns.lastOrNull()
    if (last == null) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            p.drawer?.let(names::get)?.let { Avatar(it.character, 120.dp, label = it.name) }
            Body("Everyone draws once. Guess on your phone: the quicker you get it, the more you score.", 22.sp, maxLines = 3)
        }
        return@Row
    }
    Sketch(last.strokes, Modifier.fillMaxHeight())
    Spacer(Modifier.width(32.dp))
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Eyebrow("${nameOf(names, last.drawer)} drew", accent)
        Display(last.word ?: "(skipped)", 48.sp, maxLines = 2)
        if (last.got.isEmpty()) Body("Nobody got it.", 20.sp)
        last.got.forEachIndexed { i, id ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                names[id]?.let { Avatar(it.character, 30.dp, label = it.name) }
                Display(nameOf(names, id), 20.sp, maxLines = 1, weight = FontWeight.ExtraBold)
                Body("+${PictionaryBlock.guessPoints(i)}", 16.sp, color = accent, maxLines = 1)
            }
        }
        if (last.got.isNotEmpty()) Body("${nameOf(names, last.drawer)} +${last.got.size} for the drawing", 16.sp, maxLines = 1)
    }
}

@Composable
private fun PictionarySummary(p: PictionaryPlay, names: Map<String, Member>) =
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        p.turns.take(6).forEach { t ->
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Sketch(t.strokes, Modifier.fillMaxWidth(), corner = 14.dp)
                Display(t.word ?: "(skipped)", 20.sp, maxLines = 1)
                Body("${nameOf(names, t.drawer)} · ${t.got.size} got it", 14.sp, maxLines = 1)
            }
        }
    }

// ---- Telestrations ----

/** While chains go round: who's done with this step (never what they made). */
@Composable
private fun Working(players: List<Member>, done: Set<String>, step: Int, steps: Int, accent: Color) =
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterVertically)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally)) {
            players.forEach { m ->
                val ok = m.id in done
                Column(Modifier.alpha(if (ok) 1f else 0.45f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Avatar(m.character, if (players.size > 7) 56.dp else 72.dp, label = m.name)
                    Display(m.name, 18.sp, maxLines = 1, weight = FontWeight.ExtraBold)
                    Body(if (ok) "Done" else "Working…", 13.sp, color = if (ok) Dijo.Ok else Dijo.Mute, maxLines = 1)
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (0..steps).forEach { s ->
                Box(Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(4.dp)).background(when {
                    s < step -> accent
                    s == step -> accent.copy(alpha = 0.45f)
                    else -> Dijo.Surface2
                }))
            }
        }
    }

private fun kindOf(item: ChainItem, i: Int) = when { item.isDrawing -> "drew"; i == 0 -> "wrote"; else -> "guessed" }

/** One chain, step by step: the newest step big, the chain so far beside it. */
@Composable
private fun ChainShow(p: TelestrationsPlay, names: Map<String, Member>, accent: Color) = Row(Modifier.fillMaxSize()) {
    val chain = p.chains[p.chainShown]
    val current = chain.getOrNull(p.shown - 1) ?: return@Row
    Column(Modifier.width(560.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)) {
        if (current.isDrawing) Sketch(current.strokes!!, Modifier.weight(1f, fill = false)) else Display("“${current.text}”", 52.sp, maxLines = 4)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            names[current.author]?.let { Avatar(it.character, 34.dp, label = it.name) }
            Body("${nameOf(names, current.author)} ${kindOf(current, p.shown - 1)}", 18.sp, color = Dijo.Ink, maxLines = 1)
        }
    }
    Spacer(Modifier.width(32.dp))
    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)) {
        chain.forEachIndexed { i, item ->
            val seen = i < p.shown
            val now = i == p.shown - 1
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (now) accent.copy(alpha = 0.12f) else Dijo.Surface)
                    .border(if (now) 2.dp else 1.dp, if (now) accent else Dijo.Line, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 8.dp).alpha(if (seen) 1f else 0.35f),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                names[item.author]?.let { Avatar(it.character, 28.dp, label = it.name) }
                Body(kindOf(item, i), 13.sp, Modifier.width(60.dp), color = Dijo.Mute, maxLines = 1)
                Display(if (!seen) "?" else if (item.isDrawing) "(drawing)" else item.text ?: "", 20.sp, maxLines = 1)
            }
        }
    }
}

/** The vote on a chain: every step side by side; at the result, the favourite lights up. */
@Composable
private fun ChainVote(p: TelestrationsPlay, names: Map<String, Member>, accent: Color) {
    val chain = p.chains[p.chainShown]
    val winners = if (p.phase == TelestrationsPhase.RESULT) p.winners(p.chainShown).toSet() else emptySet()
    val counts = if (p.phase == TelestrationsPhase.RESULT) p.chainVotes.lastOrNull().orEmpty().values.groupingBy { it }.eachCount() else emptyMap()
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        chain.forEachIndexed { i, item ->
            val win = i in winners
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(if (win) accent.copy(alpha = 0.14f) else Dijo.Surface)
                    .border(if (win) 2.dp else 1.dp, if (win) accent else Dijo.Line, RoundedCornerShape(16.dp)).padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (item.isDrawing) Sketch(item.strokes!!, Modifier.fillMaxWidth(), corner = 10.dp)
                else Box(Modifier.fillMaxWidth().aspectRatio(4f / 3f), contentAlignment = Alignment.Center) { Display("“${item.text}”", 20.sp, maxLines = 4) }
                Body("${nameOf(names, item.author)} ${kindOf(item, i)}", 13.sp, maxLines = 1)
                if (counts.isNotEmpty()) Display("${counts[i] ?: 0}", 20.sp, maxLines = 1, color = if (win) accent else Dijo.Mute)
            }
        }
    }
}

/** Drawing rounds say whose turn or how many are done themselves, instead of "N of M answered". */
fun isDrawingRound(r: TvRound) = r.live is PictionaryPlay || r.live is TelestrationsPlay
