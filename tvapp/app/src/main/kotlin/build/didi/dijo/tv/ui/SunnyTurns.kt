package build.didi.dijo.tv.ui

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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.tv.material3.Text
import build.didi.dijo.tv.core.game.block.HeadsUpPlay
import build.didi.dijo.tv.core.game.block.ImposterCluePlay
import build.didi.dijo.tv.core.game.block.ImposterStealPlay
import build.didi.dijo.tv.core.game.block.ImposterVotePlay
import build.didi.dijo.tv.core.game.block.WavelengthBlock
import build.didi.dijo.tv.core.game.block.WavelengthCluePlay
import build.didi.dijo.tv.core.game.block.WavelengthGuessPlay
import build.didi.dijo.tv.core.game.night.Member
import build.didi.dijo.tv.core.game.night.RoundState
import build.didi.dijo.tv.core.game.tv.TvGame
import build.didi.dijo.tv.core.game.tv.TvRound
import build.didi.dijo.tv.ui.sunny.Breakout
import build.didi.dijo.tv.ui.sunny.FaceRow
import build.didi.dijo.tv.ui.sunny.LabelSticker
import build.didi.dijo.tv.ui.sunny.SText
import build.didi.dijo.tv.ui.sunny.SlantBanner
import build.didi.dijo.tv.ui.sunny.Stamp
import build.didi.dijo.tv.ui.sunny.StripMark
import build.didi.dijo.tv.ui.sunny.Sunny
import build.didi.dijo.tv.ui.sunny.drop
import build.didi.dijo.tv.ui.sunny.reducedMotion
import build.didi.dijo.tv.ui.sunny.u
import build.didi.dijo.tv.ui.sunny.us
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Turn-taking rounds already on the Breakout screens (D35, C1c): Fake Out, Heads Up, Wavelength. */
fun isSunnyTurn(r: TvRound): Boolean = when (r.live) {
    is ImposterCluePlay, is ImposterVotePlay, is ImposterStealPlay, is HeadsUpPlay, is WavelengthCluePlay, is WavelengthGuessPlay -> true
    else -> false
}

/** The stage of a turn-taking round: its banner, play area and giant piece. */
@Composable
fun BoxScope.SunnyTurnBody(g: TvGame, r: TvRound, names: Map<String, Member>) {
    fun name(id: String?) = id?.let { names[it]?.name ?: it } ?: "Someone"
    val reveal = r.state == RoundState.REVEAL
    when (val p = r.live) {
        is ImposterCluePlay -> {
            SlantBanner(if (reveal) "Talk it over!" else "Everyone, write a clue!")
            Suspects(p.imposterCase.order, p.imposterCase.clues, if (r.state == RoundState.OPEN) p.done else null, names, voted = null)
            CategoryChip(p.content.case.category)
            Magnifier()
        }
        is ImposterVotePlay -> {
            SlantBanner("Who's the imposter?")
            Suspects(p.imposterCase.order, p.imposterCase.clues, null, names, voted = r.answered)
            CategoryChip(p.content.case.category)
            Magnifier()
        }
        is ImposterStealPlay -> if (reveal) ImposterTruth(p, names) else {
            SlantBanner(if (p.caught) "${name(p.imposter)} was caught!" else "Votes are in")
            if (p.caught) {
                LabelSticker(
                    "${p.catchers.size} of ${p.votes.size} voted for ${name(p.imposter)}\n" + if (p.guess == null) "Now they guess the word, to steal it…" else "Their guess is in.",
                    Modifier.absoluteOffset(90.u, 200.u).widthIn(max = 560.u), size = 30,
                )
                names[p.imposter]?.let { m -> Breakout(840, 230) { Avatar(m.character, 380.u, label = m.name) } }
                Stamp("CAUGHT!", Sunny.Red, Modifier.absoluteOffset(800.u, 180.u))
            } else LabelSticker("Did the imposter get away with it?", Modifier.absoluteOffset(90.u, 260.u), size = 40)
        }
        is HeadsUpPlay -> if (reveal) HeadsUpRound(p, names) else HotSeat(p, names)
        is WavelengthCluePlay -> {
            SlantBanner("${name(p.giver)} is thinking of a clue")
            Dial(p.content.left, p.content.right, target = null, pins = emptyList())
            names[p.giver]?.let { GiantAt(it, -110, 300, 330) }
            LabelSticker("Only ${name(p.giver)} can see\nthe secret spot", Modifier.absoluteOffset(60.u, 170.u), size = 22, fill = Sunny.Sun)
        }
        is WavelengthGuessPlay -> {
            SlantBanner("${name(p.giver)}'s clue: " + (p.clue?.let { "“$it”" } ?: "none this time"))
            if (reveal) {
                Dial(p.content.left, p.content.right, target = p.target, pins = p.guesses.mapNotNull { (id, d) -> names[id]?.let { it to d } }, points = p.points())
                p.giver?.let { gid -> p.points()[gid]?.let { LabelSticker("${name(gid)} scores the average: +$it", Modifier.absoluteOffset(60.u, 170.u), size = 22, fill = Sunny.Lime) } }
            } else {
                // Before the reveal only the dial shows: where anyone has turned theirs stays hidden.
                Dial(p.content.left, p.content.right, target = null, pins = emptyList())
                val guessers = g.players.count { it.id != p.giver }
                LabelSticker("${(r.answered - setOfNotNull(p.giver)).size} of $guessers dials set", Modifier.absoluteOffset(60.u, 170.u), size = 24, fill = Sunny.Sun)
            }
            names[p.giver]?.let { GiantAt(it, -110, 300, 330) }
        }
        else -> {}
    }
}

/** How the strip shows each player during a turn-taking round, or null for the usual ticks. */
fun turnMark(r: TvRound, p: Member): StripMark? = when (val play = r.live) {
    is ImposterCluePlay -> if (p.id in play.done && r.state == RoundState.OPEN) StripMark.Role("sent") else StripMark.Plain
    is ImposterStealPlay -> if (r.state == RoundState.REVEAL) StripMark.Points(play.points()[p.id] ?: 0) else if (p.id == play.imposter && play.caught) StripMark.Role("guessing") else StripMark.Plain
    is HeadsUpPlay -> if (r.state == RoundState.REVEAL) StripMark.Points(play.points()[p.id] ?: 0) else if (p.id == play.hotSeat) StripMark.Role("hot seat") else StripMark.Plain
    is WavelengthCluePlay -> if (p.id == play.giver) StripMark.Role("clue giver") else StripMark.Plain
    is WavelengthGuessPlay -> when {
        r.state == RoundState.REVEAL -> StripMark.Points(play.points()[p.id] ?: 0)
        p.id == play.giver -> StripMark.Role("clue giver")
        p.id in r.answered -> StripMark.In
        else -> StripMark.Waiting
    }
    else -> null
}

/** The phone hint for a turn-taking round, or null. */
fun turnHint(r: TvRound, names: Map<String, Member>, driver: Member?): String? {
    fun name(id: String?) = id?.let { names[it]?.name ?: it } ?: "Someone"
    val drives = driver?.let { "${it.name} moves on from their phone" } ?: ""
    return when (val p = r.live) {
        is ImposterCluePlay -> if (r.state == RoundState.REVEAL) drives else "Round ${p.content.turn} of ${p.content.case.turns} · everyone writes at once · clues appear together"
        is ImposterVotePlay -> "Vote on your phone · not for yourself"
        is ImposterStealPlay -> when (r.state) { RoundState.REVEAL -> drives; RoundState.OPEN -> "One guess at the word steals the case"; else -> driver?.let { "${it.name} reveals it from their phone" } ?: "" }
        is HeadsUpPlay -> when { r.state == RoundState.REVEAL -> drives; p.running -> "Only ${name(p.hotSeat)} taps Got it or Pass"; else -> "${name(p.hotSeat)} starts from their phone" }
        is WavelengthCluePlay -> "${name(p.giver)} types a clue on their phone"
        is WavelengthGuessPlay -> if (r.state == RoundState.REVEAL) drives else "Turn your dial on your phone"
        else -> null
    }
}

// ---- Fake Out ----

/**
 * Everyone in a row with their clues in speech bubbles (they typed them). While everyone writes
 * ([writing] is who has sent so far), this round's clue is hidden: "…" until they send, then a tick.
 */
@Composable
private fun BoxScope.Suspects(order: List<String>, clues: Map<String, List<String?>>, writing: Set<String>?, names: Map<String, Member>, voted: Set<String>?) {
    val n = order.size.coerceAtLeast(1)
    val perRow = if (n > 6) (n + 1) / 2 else n
    val size = if (n > 6) 90 else if (n > 4) 120 else 150
    val step = 860 / perRow
    order.forEachIndexed { i, id ->
        val m = names[id] ?: return@forEachIndexed
        val row = i / perRow
        val x = 70 + (i % perRow) * step
        val y = (if (n > 6) 180 else 200) + row * 210
        val said = clues[id].orEmpty().filterNotNull()
        val sent = writing != null && id in writing
        val lines = when {
            writing == null -> said.ifEmpty { listOf("?") }
            else -> said + (if (sent) "✓" else "…")
        }
        Column(Modifier.absoluteOffset(x.u, y.u).width(step.u), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.u)) {
            Bubble(lines, fill = if (sent) Sunny.Lime else if (writing != null) Sunny.Sun else Color.White, empty = writing == null && said.isEmpty(), small = n > 6, maxWidth = step - 20)
            Avatar(m.character, size.u, label = m.name)
            SText(m.name, if (n > 6) 18 else 22, weight = FontWeight.Black)
            if (voted != null) SText(if (id in voted) "Voted ✓" else "…", 16, color = if (id in voted) Sunny.Ink else Sunny.InkMute, weight = FontWeight.ExtraBold)
        }
    }
}

/**
 * A player's clues so far, one per line (so every turn's clue shows, however long): the type steps
 * down as the clues get longer, and a long clue wraps rather than being cut off.
 */
@Composable
private fun Bubble(lines: List<String>, fill: Color, empty: Boolean = false, small: Boolean = false, maxWidth: Int = 240) {
    val shape = RoundedCornerShape(20.u)
    val longest = lines.maxOf { it.length }
    val size = when {
        lines.size == 1 && longest <= 10 -> 30
        longest <= 12 -> 26
        longest <= 18 -> 22
        else -> 19
    }.let { if (small) it * 3 / 4 else it }
    Box(
        Modifier.widthIn(max = maxWidth.u).drop(if (empty) Color.Transparent else Sunny.Ink, shape, 5.u).background(fill, shape)
            .border(4.u, if (empty) Sunny.InkMute else Sunny.Ink, shape).padding(horizontal = 16.u, vertical = 6.u),
    ) {
        Text(
            lines.joinToString("\n"), color = if (empty) Sunny.InkMute else Sunny.Ink, fontFamily = Dijo.Display, fontWeight = FontWeight.Black,
            fontSize = size.us, lineHeight = (size * 1.12f).us, maxLines = lines.size * 2, textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun BoxScope.CategoryChip(category: String) =
    LabelSticker("Category: $category", Modifier.absoluteOffset(60.u, 535.u), size = 20, fill = Sunny.Sun, tilt = -3f)

/** Fake Out's giant magnifier, sweeping in from the right. */
@Composable
private fun Magnifier() {
    val still = reducedMotion()
    val t = rememberInfiniteTransition(label = "magnifier")
    val f by t.animateFloat(0f, 1f, infiniteRepeatable(tween(2_400), RepeatMode.Reverse), label = "sweep")
    // Its sweep stays right of the players (the fourth stands up to x 930), breaking in from the edge.
    val x = 1000 + if (still) 0f else (-40f + 90f * f)
    Box(Modifier.absoluteOffset(x.u, 250.u).rotate(-20f + (if (still) 0f else 14f * f))) {
        val ring = 9.u
        Canvas(Modifier.size(330.u)) {
            val r = size.width * 0.31f
            val c = Offset(size.width * 0.42f, size.height * 0.42f)
            drawLine(Sunny.Ink, c + Offset(r * 0.7f, r * 0.7f), Offset(size.width * 0.9f, size.height * 0.9f), strokeWidth = ring.toPx() * 2.4f, cap = StrokeCap.Round)
            drawCircle(Color.White.copy(alpha = 0.35f), r, c)
            drawCircle(Color.White, r, c, style = Stroke(ring.toPx()))
            drawCircle(Sunny.Ink, r + ring.toPx() * 0.6f, c, style = Stroke(ring.toPx() * 0.35f))
        }
    }
}

/** The reveal: the word, the votes, and the imposter, caught or not. */
@Composable
private fun BoxScope.ImposterTruth(p: ImposterStealPlay, names: Map<String, Member>) {
    val imp = names[p.imposter]
    SlantBanner("The imposter was ${imp?.name ?: p.imposter}!")
    Column(Modifier.absoluteOffset(80.u, 160.u).width(600.u), verticalArrangement = Arrangement.spacedBy(14.u)) {
        Column(
            Modifier.rotate(-4f).drop(Sunny.Ink, RoundedCornerShape(20.u), 7.u).background(Sunny.Sun, RoundedCornerShape(20.u))
                .border(5.u, Sunny.Ink, RoundedCornerShape(20.u)).padding(horizontal = 30.u, vertical = 10.u),
        ) {
            SText("The word was", 20, weight = FontWeight.ExtraBold)
            SText(p.content.case.word, 64, display = true, weight = FontWeight.Black)
        }
        Spacer(Modifier.size(4.u))
        p.tally().take(4).forEach { (id, by) ->
            val who = names[id] ?: return@forEach
            val hit = id == p.imposter
            val shape = RoundedCornerShape(18.u)
            Row(
                Modifier.fillMaxWidth().drop(Sunny.Ink, shape, 5.u).background(if (hit) Sunny.Lime else Color.White, shape).border(4.u, Sunny.Ink, shape)
                    .padding(horizontal = 16.u, vertical = 8.u),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Avatar(who.character, 46.u, label = who.name)
                Spacer(Modifier.width(12.u))
                SText(who.name, 26, weight = FontWeight.Black)
                Spacer(Modifier.width(12.u))
                FaceRow(by.mapNotNull(names::get), 32)
                Spacer(Modifier.weight(1f))
                SText("${by.size}", 34, display = true, weight = FontWeight.Black)
            }
        }
        if (p.tally().isEmpty()) LabelSticker("Nobody voted.")
    }
    imp?.let { m -> Breakout(860, 250) { Avatar(m.character, 380.u, label = m.name) } }
    Stamp(if (p.caught) (if (p.stolen) "STOLEN!" else "CAUGHT!") else "GOT AWAY!", if (p.caught && !p.stolen) Sunny.Red else Sunny.Ink, Modifier.absoluteOffset(820.u, 190.u))
    if (p.guess != null) LabelSticker("Guessed “${p.guess}”", Modifier.absoluteOffset(860.u, 520.u), size = 22)
}

// ---- Heads Up ----

@Composable
private fun BoxScope.HotSeat(p: HeadsUpPlay, names: Map<String, Member>) {
    val seat = p.hotSeat?.let(names::get)
    SlantBanner(if (p.running) "Help ${seat?.name ?: "them"} guess the word" else "${seat?.name ?: "Someone"} is up next")
    if (p.running) {
        BigCount("${p.gotSoFar}", "got it", Sunny.Lime, 90, 170, -6f, 230)
        BigCount("${p.passedSoFar}", "passed", Color.White, 360, 250, 5f, 140)
        LabelSticker("Describe it, act it out, hum it.\nJust don't say it.", Modifier.absoluteOffset(80.u, 440.u), size = 28)
    } else {
        val last = p.turns.lastOrNull()
        if (last != null) {
            LabelSticker("${names[last.player]?.name ?: last.player} got ${last.got.size}", Modifier.absoluteOffset(80.u, 170.u), size = 30, fill = Sunny.Lime)
            WordList(last.got, last.passed, 80, 250)
        } else LabelSticker("Everyone takes one turn in the hot seat.\nThe words show on everyone else's phone.", Modifier.absoluteOffset(80.u, 200.u), size = 26)
    }
    seat?.let { m ->
        Breakout(660, 190) {
            Box {
                Avatar(m.character, 560.u, label = m.name)
                Box(Modifier.absoluteOffset(160.u, (-90).u).rotate(-8f).size(230.u, 150.u).drop(Sunny.Ink, RoundedCornerShape(18.u), 7.u)
                    .background(Color.White, RoundedCornerShape(18.u)).border(6.u, Sunny.Ink, RoundedCornerShape(18.u)), contentAlignment = Alignment.Center) {
                    SText("?", 110, display = true, weight = FontWeight.Black)
                }
            }
        }
    }
}

@Composable
private fun BigCount(n: String, label: String, fill: Color, x: Int, y: Int, tilt: Float, size: Int) = Column(
    Modifier.absoluteOffset(x.u, y.u).size(size.u, (size * 1.05f).u).rotate(tilt).drop(Sunny.Ink, RoundedCornerShape((size / 7).u), 8.u)
        .background(fill, RoundedCornerShape((size / 7).u)).border(6.u, Sunny.Ink, RoundedCornerShape((size / 7).u)),
    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
) {
    SText(n, size * 0.55f, display = true, weight = FontWeight.Black)
    SText(label, (size * 0.11f).coerceAtLeast(16f), weight = FontWeight.Black)
}

@Composable
private fun WordList(got: List<String>, passed: List<String>, x: Int, y: Int) = Column(Modifier.absoluteOffset(x.u, y.u), verticalArrangement = Arrangement.spacedBy(10.u)) {
    (got.map { it to true } + passed.map { it to false }).take(6).forEach { (w, ok) ->
        val shape = RoundedCornerShape(16.u)
        Box(Modifier.width(380.u).drop(Sunny.Ink, shape, 5.u).background(if (ok) Sunny.Lime else Color.White, shape).border(4.u, Sunny.Ink, shape).padding(horizontal = 20.u, vertical = 6.u)) {
            SText((if (ok) "✓ " else "✗ ") + w, 28, color = if (ok) Sunny.Ink else Sunny.InkMute, weight = FontWeight.Black)
        }
    }
}

/**
 * The Heads Up round's headline from each turn's (name, words got), best first: the best turn
 * ("Leo got 5!"), or everyone who tied for it ("Ama, Kwesi & Leo tie on 13!").
 */
internal fun headsUpHeadline(turns: List<Pair<String, Int>>): String {
    val best = turns.maxOfOrNull { it.second } ?: return "Nobody took a turn"
    if (best == 0) return "No words got this round"
    val tops = turns.filter { it.second == best }.map { it.first }
    if (tops.size == 1) return "${tops[0]} got $best!"
    return tops.dropLast(1).joinToString(", ") + " & ${tops.last()} tie on $best!"
}

/** The round's end: each turn's words got, best first, and the best turn's player big. */
@Composable
private fun BoxScope.HeadsUpRound(p: HeadsUpPlay, names: Map<String, Member>) {
    val turns = p.turns.sortedByDescending { it.got.size }
    val best = turns.firstOrNull()
    SlantBanner(headsUpHeadline(turns.map { (names[it.player]?.name ?: it.player) to it.got.size }))
    val most = best?.got?.size?.coerceAtLeast(1) ?: 1
    Column(Modifier.absoluteOffset(80.u, 170.u).width(640.u), verticalArrangement = Arrangement.spacedBy(14.u)) {
        turns.take(5).forEachIndexed { k, t ->
            val who = names[t.player] ?: return@forEachIndexed
            val shape = RoundedCornerShape(18.u)
            val share = t.got.size / most.toFloat()
            Box(Modifier.fillMaxWidth().drop(Sunny.Ink, shape, 5.u).clip(shape).background(Color.White).border(4.u, Sunny.Ink, shape)) {
                Box(Modifier.matchParentSize().drawBehind { drawRect(if (t.got.size == best?.got?.size) Sunny.Lime else Sunny.Lime.copy(alpha = 0.5f), size = size.copy(width = size.width * share)) })
                Row(Modifier.padding(horizontal = 16.u, vertical = 8.u), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(who.character, 50.u, label = who.name)
                    Spacer(Modifier.width(12.u))
                    SText(who.name, 26, weight = FontWeight.Black)
                    Spacer(Modifier.weight(1f))
                    SText("${t.got.size}", 34, display = true, weight = FontWeight.Black)
                }
            }
        }
    }
    best?.let { b -> names[b.player]?.let { GiantAt(it, 820, 230, 420) } }
}

// ---- Wavelength ----

private val DIAL_COLOURS = listOf(Color(0xFF4DA3FF), Color(0xFF7C9BFF), Color(0xFFA592FF), Color(0xFFC98BEA), Color(0xFFF082B8), Color(0xFFFF6B7F))

/**
 * The big half-moon dial (whole on screen): six bands from [left] to [right]; at the reveal the
 * scoring zones around the [target] and a needle for each player's dial, their face at its tip.
 */
@Composable
private fun BoxScope.Dial(left: String, right: String, target: Int?, pins: List<Pair<Member, Int>>, points: Map<String, Int> = emptyMap()) {
    val cx = 740f; val cy = 600f; val r = 430f
    val edge = 6.u
    val unit = 1.u
    Box(Modifier.fillMaxSize().testTag("dial").drawBehind {
        val k = unit.toPx()
        val c = Offset(cx * k, cy * k); val rr = r * k
        val tl = Offset(c.x - rr, c.y - rr); val sz = Size(rr * 2, rr * 2)
        drawArc(Color.White, 180f, 180f, true, tl, sz)
        DIAL_COLOURS.forEachIndexed { i, col -> drawArc(col, 180f + i * 30f, 30f, true, tl, sz) }
        if (target != null) {
            for ((w, col) in listOf(WavelengthBlock.NEARBY to Color(0xFFFFD23F), WavelengthBlock.CLOSE to Color(0xFFFF8A3D), WavelengthBlock.BULLSEYE to Color(0xFFFF5D73))) {
                val a0 = 180f + (target - w).coerceAtLeast(0) * 1.8f
                val a1 = 180f + (target + w).coerceAtMost(WavelengthBlock.DIAL_MAX) * 1.8f
                drawArc(col, a0, a1 - a0, true, Offset(c.x - rr * 0.98f, c.y - rr * 0.98f), Size(rr * 1.96f, rr * 1.96f))
                drawArc(Sunny.Ink, a0, a1 - a0, true, Offset(c.x - rr * 0.98f, c.y - rr * 0.98f), Size(rr * 1.96f, rr * 1.96f), style = Stroke(3f * k))
            }
        }
        drawArc(Sunny.Ink, 180f, 180f, true, tl, sz, style = Stroke(edge.toPx()))
        pins.forEach { (_, d) ->
            val a = (PI - d / WavelengthBlock.DIAL_MAX.toDouble() * PI)
            drawLine(Sunny.Ink, c, Offset(c.x + (rr * 0.84f * cos(a)).toFloat(), c.y - (rr * 0.84f * sin(a)).toFloat()), strokeWidth = 10f * k, cap = StrokeCap.Round)
        }
        drawCircle(Sunny.Ink, 22f * k, c)
    })
    pins.forEach { (m, d) ->
        val a = PI - d / WavelengthBlock.DIAL_MAX.toDouble() * PI
        val x = cx + r * 0.84f * cos(a).toFloat(); val y = cy - r * 0.84f * sin(a).toFloat()
        Column(Modifier.absoluteOffset((x - 30).u, (y - 62).u), horizontalAlignment = Alignment.CenterHorizontally) {
            Avatar(m.character, 60.u, label = m.name)
            points[m.id]?.let { Box(Modifier.clip(RoundedCornerShape(50)).background(if (it > 0) Sunny.Lime else Color.White).border(2.5.u, Sunny.Ink, RoundedCornerShape(50)).padding(horizontal = 8.u)) { SText("+$it", 18, display = true, weight = FontWeight.Black) } }
        }
    }
    LabelSticker(left, Modifier.absoluteOffset(250.u, 530.u), size = 28, fill = Color(0xFFBFE0FF), tilt = -8f)
    LabelSticker(right, Modifier.absoluteOffset(1060.u, 530.u), size = 28, fill = Color(0xFFFFB3A8), tilt = 8f)
}

/** A player giant, breaking in from the edge. */
@Composable
private fun GiantAt(m: Member, x: Int, y: Int, size: Int) = Breakout(x, y) { Avatar(m.character, size.u, label = m.name) }

