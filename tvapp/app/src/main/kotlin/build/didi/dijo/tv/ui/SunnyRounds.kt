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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.tv.material3.Text
import build.didi.dijo.tv.core.game.block.ChoicePlay
import build.didi.dijo.tv.core.game.block.Entry
import build.didi.dijo.tv.core.game.block.FibVoteContent
import build.didi.dijo.tv.core.game.block.FillWriteContent
import build.didi.dijo.tv.core.game.block.HivemindContent
import build.didi.dijo.tv.core.game.block.PollContent
import build.didi.dijo.tv.core.game.block.SplitVoteContent
import build.didi.dijo.tv.core.game.block.GuessContent
import build.didi.dijo.tv.core.game.block.InputContent
import build.didi.dijo.tv.core.game.block.MostLikelyContent
import build.didi.dijo.tv.core.game.block.MostLikelyPlay
import build.didi.dijo.tv.core.game.block.QuipVoteContent
import build.didi.dijo.tv.core.game.block.QuipVotePlay
import build.didi.dijo.tv.core.game.block.QuipWriteContent
import build.didi.dijo.tv.core.game.night.Member
import build.didi.dijo.tv.core.game.night.RoundState
import build.didi.dijo.tv.core.game.tv.TvGame
import build.didi.dijo.tv.core.game.tv.TvRound
import build.didi.dijo.tv.ui.sunny.AnswerState
import build.didi.dijo.tv.ui.sunny.AnswerSticker
import build.didi.dijo.tv.ui.sunny.Breakout
import build.didi.dijo.tv.ui.sunny.FaceRow
import build.didi.dijo.tv.ui.sunny.GameStage
import build.didi.dijo.tv.ui.sunny.LabelSticker
import build.didi.dijo.tv.ui.sunny.PlayerStrip
import build.didi.dijo.tv.ui.sunny.SText
import build.didi.dijo.tv.ui.sunny.ShapeTile
import build.didi.dijo.tv.ui.sunny.SlantBanner
import build.didi.dijo.tv.ui.sunny.Stamp
import build.didi.dijo.tv.ui.sunny.StripMark
import build.didi.dijo.tv.ui.sunny.Sunny
import build.didi.dijo.tv.ui.sunny.TimerSticker
import build.didi.dijo.tv.ui.sunny.drop
import build.didi.dijo.tv.ui.sunny.styleOf
import build.didi.dijo.tv.ui.sunny.u
import build.didi.dijo.tv.ui.sunny.us

/**
 * A round on the Breakout game screens (D35). Each game's round is drawn in one look from start to
 * reveal: the turn games (SunnyTurns.kt), the drawing games (SunnyDrawing.kt), the other Doot
 * round types (SunnyTyping.kt), and Trivia, Most Likely To and Quip Clash here.
 */
@Composable
fun SunnyRoundScreen(g: TvGame, r: TvRound, now: Long) {
    val style = styleOf(g.game)
    val names = (g.players + g.watchers + g.undecided).associateBy { it.id }
    val reveal = r.state == RoundState.REVEAL
    GameStage(g.game, color = escapeStageColor(r)) {
        if (g.escape != null) {
            EscapeRound(g, r, now, names)
            return@GameStage
        }
        if (isSunnyTurn(r)) {
            SunnyTurnBody(g, r, names)
            if (r.state == RoundState.OPEN) r.deadline?.let { d -> r.timerSeconds?.let { TimerSticker(d, it, now, style.color) } }
            PlayerStrip(g.players.map { p -> p to (turnMark(r, p) ?: StripMark.Plain) }, turnHint(r, names, g.driver).orEmpty())
            return@GameStage
        }
        if (isSunnyTyping(r)) {
            SunnyTypingBody(g, r, names)
        } else if (isSunnyDrawing(r)) {
            SunnyDrawingBody(g, r, names)
            if (r.state == RoundState.OPEN) r.deadline?.let { d -> r.timerSeconds?.let { TimerSticker(d, it, now, style.color) } }
            PlayerStrip(g.players.map { p -> p to (drawingMark(r, p) ?: StripMark.Plain) }, drawingHint(r, names, g.driver).orEmpty())
            return@GameStage
        }
        when (val c = r.content) {
            is GuessContent -> GuessRound(c, r, names)
            is InputContent -> WritingRound(writingHeadline(c), g.players, r)
            is MostLikelyContent -> MostLikelyRound(c, r, g.players, names)
            is QuipWriteContent -> WritingRound(c.prompt, g.players, r)
            is QuipVoteContent -> QuipVoteRound(c, r, names)
            else -> {}
        }
        if (r.state == RoundState.OPEN) r.deadline?.let { d -> r.timerSeconds?.let { TimerSticker(d, it, now, style.color) } }
        val points = r.revealed?.points().orEmpty()
        val noPoints = r.content is MostLikelyContent || r.content is PollContent
        PlayerStrip(
            g.players.map { p ->
                p to when {
                    reveal && noPoints -> StripMark.Plain
                    reveal -> StripMark.Points(points[p.id] ?: 0)
                    p.id in r.answered -> StripMark.In
                    else -> StripMark.Waiting
                }
            },
            hint = when (r.state) {
                RoundState.REVEAL -> if (noPoints) "No points: just the room's opinion" else if (r.content is SplitVoteContent) "Closer to 50/50 scores more: up to 3 points" else g.driver?.let { "${it.name} moves on from their phone" } ?: ""
                RoundState.LOCKED -> g.driver?.let { "${it.name} reveals it from their phone" } ?: ""
                RoundState.OPEN -> when (r.content) {
                    is InputContent, is QuipWriteContent, is HivemindContent, is FillWriteContent -> "Write on your phone"
                    is MostLikelyContent, is QuipVoteContent, is FibVoteContent, is SplitVoteContent -> "Vote on your phone"
                    is PollContent -> "Pick on your phone"
                    else -> "Answer on your phone"
                }
            },
        )
    }
}

// ---- Trivia ----

/** Up to four big answer stickers, two by two, tilted alternately. */
private val ANSWER_SPOTS = listOf(Triple(80, 190, -3f), Triple(540, 180, 3f), Triple(100, 370, 2f), Triple(550, 360, -2f))

@Composable
private fun BoxScope.GuessRound(c: GuessContent, r: TvRound, names: Map<String, Member>) {
    val reveal = r.state == RoundState.REVEAL && r.revealed is ChoicePlay
    SlantBanner(if (reveal) "It's ${c.options[c.correct]}!" else c.prompt)
    GuessAnswers(c, reveal, (r.revealed as? ChoicePlay)?.pickedBy(), names)
    Breakout(1030, 250, 18f) { Lightbulb(lit = reveal) }
}

/** A question's answers as big stickers; at the reveal, the faces of who picked each. */
@Composable
internal fun GuessAnswers(c: GuessContent, reveal: Boolean, picked: List<List<String>>?, names: Map<String, Member>) {
    c.options.forEachIndexed { i, label ->
        val (x, y, tilt) = if (c.options.size <= 4) ANSWER_SPOTS[i] else Triple(80 + (i % 2) * 460, 170 + (i / 2) * (400 / ((c.options.size + 1) / 2)), if (i % 2 == 0) -2f else 2f)
        val h = if (c.options.size <= 4) 120 else (400 / ((c.options.size + 1) / 2)) - 14
        AnswerSticker(
            i, label,
            state = when { !reveal -> AnswerState.OPEN; i == c.correct -> AnswerState.RIGHT; else -> AnswerState.WRONG },
            voters = picked?.getOrNull(i).orEmpty().mapNotNull(names::get),
            modifier = Modifier.absoluteOffset(x.u, y.u).size(430.u, h.u).testTag(if (reveal && i == c.correct) "answer-right" else "answer"),
            tilt = tilt,
        )
    }
}

/** Trivia's lightbulb, from its logo: lit up at the reveal. */
@Composable
private fun Lightbulb(lit: Boolean) {
    val stroke = 1.4f
    Canvas(Modifier.size(260.u, 368.u)) {
        scale(size.width / 24f, size.width / 24f, pivot = Offset.Zero) {
            if (lit) drawCircle(Color(0xFFFFF6B0).copy(alpha = 0.8f), radius = 12f, center = Offset(12f, 10f))
            val bulb = svgPath("M12 2a8 8 0 0 0-4.6 14.6c.8.6 1.3 1.6 1.3 2.6V21h6.6v-1.8c0-1 .5-2 1.3-2.6A8 8 0 0 0 12 2z")
            drawPath(bulb, if (lit) Color(0xFFFFE27A) else Sunny.Sun)
            drawPath(bulb, Sunny.Ink, style = Stroke(stroke))
            drawPath(svgPath("M8.8 25h6.4v7H8.8z"), Sunny.Ink)
            drawPath(svgPath("M12 9v6"), Sunny.Ink, style = Stroke(stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round))
        }
    }
}

// ---- Writing (secret prompts, Quip Clash answers) ----

/**
 * The banner while everyone writes, from the game's own instruction to the phones: its first
 * sentence, said of everyone ("Write two things for the others to draw. …" becomes "Everyone
 * writes two things for the others to draw"), without an example after ", like".
 */
internal fun writingHeadline(c: InputContent): String {
    val first = c.prompt.substringBefore(". ").substringBefore(", like ").trim().trimEnd('.', ' ')
    if (first.startsWith("Write ")) return "Everyone writes " + first.removePrefix("Write ")
    return if (c.count > 1) "Everyone writes ${c.count} secret prompts" else "Everyone writes a secret prompt"
}

/** Everyone's character as a card: lit with a tick once they've sent it, faded while writing. */
@Composable
internal fun BoxScope.WritingRound(prompt: String, players: List<Member>, r: TvRound) {
    SlantBanner(prompt)
    // Two even rows for five to eight (3 + 3, 4 + 4), one row for fewer.
    val cols = when { players.size > 8 -> 6; players.size > 4 -> (players.size + 1) / 2; else -> players.size.coerceAtLeast(1) }
    // Fewer people, bigger cards, centred in the stage: a small group doesn't huddle in a corner.
    val card = when { players.size > 8 -> 130; players.size > 4 -> 160; players.size == 4 -> 195; else -> 230 }
    Box(Modifier.absoluteOffset(40.u, 185.u).size(1200.u, 410.u), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.u)) {
            players.chunked(cols).forEachIndexed { row, line ->
                Row(horizontalArrangement = Arrangement.spacedBy(if (players.size <= 4) 34.u else 22.u)) {
                    line.forEachIndexed { k, p ->
                        val done = p.id in r.answered
                        PersonCard(p, card, tilt = if ((row + k) % 2 == 0) -3f else 3f, faded = !done, tag = if (done) "Written ✓" else "Writing…")
                    }
                }
            }
        }
    }
}

@Composable
internal fun PersonCard(p: Member, size: Int, tilt: Float, faded: Boolean = false, tag: String? = null, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(22.u)
    Column(
        modifier.rotate(tilt).alpha(if (faded) 0.55f else 1f).drop(Sunny.Ink, shape, 7.u).background(Color.White, shape).border(5.u, Sunny.Ink, shape)
            .padding(horizontal = 16.u, vertical = 12.u),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Avatar(p.character, (size * 0.62f).toInt().u, label = p.name)
        SText(p.name, if (size > 200) 30 else if (size > 150) 24 else 19, weight = FontWeight.Black)
        if (tag != null) SText(tag, if (size > 200) 19 else 15, color = if (faded) Sunny.InkMute else Sunny.Ink, weight = FontWeight.ExtraBold)
    }
}

// ---- Most Likely To ----

@Composable
private fun BoxScope.MostLikelyRound(c: MostLikelyContent, r: TvRound, players: List<Member>, names: Map<String, Member>) {
    val play = r.revealed as? MostLikelyPlay
    if (r.state == RoundState.REVEAL && play != null) { MostLikelyResult(play, names); return }
    SlantBanner("Who's most likely to ${c.rest.trimEnd('?', '.', ' ')}?")
    val cols = if (players.size > 6) (players.size + 1) / 2 else players.size
    // Fewer people, bigger cards: a small group fills the stage instead of huddling in a corner.
    val card = when { players.size > 6 -> 120; players.size > 4 -> 160; players.size == 4 -> 195; else -> 230 }
    // Centred in the stage beside the crown (between the banner and the players' strip).
    Box(Modifier.absoluteOffset(40.u, 165.u).size(940.u, 425.u), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.u)) {
            players.chunked(cols.coerceAtLeast(1)).forEachIndexed { row, line ->
                Row(horizontalArrangement = Arrangement.spacedBy(if (players.size <= 4) 34.u else 16.u)) {
                    line.forEachIndexed { k, p -> PersonCard(p, card, tilt = listOf(-5f, 4f, -3f, 5f, -4f, 3f)[(row * cols + k) % 6]) }
                }
            }
        }
    }
    Breakout(1000, 330, -18f) { Crown(360) }
}

@Composable
private fun BoxScope.MostLikelyResult(play: MostLikelyPlay, names: Map<String, Member>) {
    val winners = play.winners().mapNotNull(names::get)
    val tally = play.tally()
    SlantBanner(if (winners.isEmpty()) "Nobody voted" else "The room has spoken: ${winners.joinToString(" & ") { it.name }}!", left = 230)
    val top = tally.firstOrNull()?.second?.size?.coerceAtLeast(1) ?: 1
    Column(Modifier.absoluteOffset(80.u, 170.u).width(700.u), verticalArrangement = Arrangement.spacedBy(16.u)) {
        tally.take(4).forEach { (id, by) ->
            val who = names[id] ?: return@forEach
            val win = winners.any { it.id == id }
            val shape = RoundedCornerShape(18.u)
            val fill = if (win) Sunny.Lime else Sunny.Lime.copy(alpha = 0.5f)
            val share = by.size / top.toFloat()
            Box(Modifier.fillMaxWidth().drop(Sunny.Ink, shape, 5.u).clip(shape).background(Color.White).border(4.u, Sunny.Ink, shape)) {
                // The bar fills behind the row, as wide as this person's share of the top vote.
                Box(Modifier.matchParentSize().drawBehind { drawRect(fill, size = size.copy(width = size.width * share)) })
                Row(Modifier.padding(horizontal = 16.u, vertical = 8.u), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(who.character, 56.u, label = who.name)
                    Spacer(Modifier.width(12.u))
                    SText(who.name, 26, weight = FontWeight.Black)
                    Spacer(Modifier.width(12.u))
                    FaceRow(by.mapNotNull(names::get), 30)
                    Spacer(Modifier.weight(1f))
                    SText("${by.size}", 36, display = true, weight = FontWeight.Black)
                }
            }
        }
    }
    selfVoteLine(play, names)?.let { LabelSticker(it, Modifier.absoluteOffset(90.u, 530.u), size = 20, fill = Sunny.Sun) }
    when (winners.size) {
        0 -> {}
        1 -> Breakout(830, 250) { Box { Avatar(winners[0].character, 400.u, label = winners[0].name); Box(Modifier.absoluteOffset(100.u, (-120).u).rotate(-14f)) { Crown(190) } } }
        else -> winners.take(2).forEachIndexed { k, w -> Breakout(780 + k * 230, 300 + k * 20) { Box { Avatar(w.character, 240.u, label = w.name); Box(Modifier.absoluteOffset(60.u, (-80).u).rotate(-12f)) { Crown(120) } } } }
    }
}

/** A sunny crown. */
@Composable
fun Crown(width: Int) = Canvas(Modifier.size(width.u)) {
    scale(size.width / 24f, size.width / 24f, pivot = Offset.Zero) {
        val d = svgPath("M3 8l4.5 4L12 5l4.5 7L21 8l-2 11H5z")
        drawPath(d, Sunny.Sun)
        drawPath(d, Sunny.Ink, style = Stroke(1.3f, join = androidx.compose.ui.graphics.StrokeJoin.Round))
    }
}

// ---- Quip Clash ----

/** Sticky-note spots for up to six answers; more fall into a tighter grid. */
private val NOTE_SPOTS = listOf(Triple(80, 190, -4f), Triple(420, 175, 3f), Triple(760, 205, -3f), Triple(220, 400, 3f), Triple(570, 410, -4f), Triple(880, 420, 2f))

@Composable
private fun BoxScope.QuipVoteRound(c: QuipVoteContent, r: TvRound, names: Map<String, Member>) {
    val play = r.revealed as? QuipVotePlay
    if (r.state == RoundState.REVEAL && play != null) { QuipResult(c, play, names); return }
    NotesBoard(c.prompt, r.voteEntries)
}

/** Everyone's anonymous answers as sticky notes, each with its shape, for the vote. */
@Composable
internal fun BoxScope.NotesBoard(prompt: String, entries: List<Entry>, vs: Boolean = true) {
    SlantBanner(prompt)
    if (entries.isEmpty()) { LabelSticker("Nobody wrote anything", Modifier.absoluteOffset(200.u, 300.u)); return }
    entries.forEachIndexed { i, e ->
        val (x, y, tilt) = if (entries.size <= 6) NOTE_SPOTS[i] else Triple(70 + (i % 4) * 230, 150 + (i / 4) * 150, if (i % 2 == 0) -3f else 3f)
        val w = if (entries.size <= 6) 300 else 215
        val shape = RoundedCornerShape(8.u)
        Column(
            Modifier.absoluteOffset(x.u, y.u).width(w.u).rotate(tilt).drop(Sunny.Ink.copy(alpha = 0.3f), shape, 8.u)
                .background(if (i % 2 == 0) Color.White else Color(0xFFFFF6B0), shape).border(4.u, Sunny.Ink, shape).padding(18.u),
            verticalArrangement = Arrangement.spacedBy(8.u),
        ) {
            ShapeTile(i, 34)
            Text(storyText(e, Sunny.Ink), color = Sunny.Ink, fontFamily = Dijo.Display, fontWeight = FontWeight.Black, fontSize = (if (entries.size > 6 || e.text.length > 50) 20 else 27).us, lineHeight = (if (entries.size > 6) 23 else 31).us, maxLines = 5)
        }
    }
    if (vs && entries.size <= 6) Breakout(1030, 300, -10f) { VsBadge() }
}

@Composable
private fun BoxScope.QuipResult(c: QuipVoteContent, play: QuipVotePlay, names: Map<String, Member>) {
    val voters = play.votersOf()
    val winners = play.winners().toSet()
    val won = winners.mapNotNull(names::get)
    SlantBanner(if (won.isEmpty()) "No votes this round" else "${won.joinToString(" & ") { it.name }} take${if (won.size == 1) "s" else ""} the round!", left = 230)
    val rows = play.entries.indices.sortedByDescending { voters[it].size }.take(4)
    Column(Modifier.absoluteOffset(70.u, 160.u).width(820.u), verticalArrangement = Arrangement.spacedBy(14.u)) {
        rows.forEach { i ->
            val e: Entry = play.entries[i]
            val top = e.author in winners
            val shape = RoundedCornerShape(18.u)
            Row(
                Modifier.fillMaxWidth().rotate(if (top) -1f else 0f).drop(Sunny.Ink, shape, 5.u).clip(shape).background(if (top) Sunny.Lime else Color.White)
                    .border(4.u, Sunny.Ink, shape).padding(horizontal = 18.u, vertical = 10.u),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(storyText(e, Sunny.Ink), Modifier.weight(1f), color = Sunny.Ink, fontFamily = Dijo.Display, fontWeight = FontWeight.Black, fontSize = 24.us, maxLines = 2)
                names[e.author ?: ""]?.let { a ->
                    Row(
                        Modifier.padding(horizontal = 10.u).clip(RoundedCornerShape(50)).background(Sunny.Sun).border(2.5.u, Sunny.Ink, RoundedCornerShape(50)).padding(end = 10.u),
                        verticalAlignment = Alignment.CenterVertically,
                    ) { Avatar(a.character, 30.u, label = a.name); Spacer(Modifier.width(4.u)); SText(a.name, 17, weight = FontWeight.Black) }
                }
                FaceRow(voters[i].mapNotNull(names::get), 28, max = 5)
                Spacer(Modifier.width(10.u))
                SText("+${voters[i].size}", 30, display = true, weight = FontWeight.Black)
            }
        }
    }
    if (won.isNotEmpty()) {
        Breakout(930, 310) { Avatar(won[0].character, 330.u, label = won[0].name) }
        Stamp("WINNER", Sunny.Ink, Modifier.absoluteOffset(900.u, 230.u))
    }
}

/** Quip Clash's pulsing VS. */
@Composable
private fun VsBadge() = Box(Modifier.size(260.u).clip(androidx.compose.foundation.shape.CircleShape).background(Sunny.Ink), contentAlignment = Alignment.Center) {
    Text("VS", color = Sunny.Sun, fontFamily = Dijo.Display, fontWeight = FontWeight.Black, fontSize = 120.us)
}
