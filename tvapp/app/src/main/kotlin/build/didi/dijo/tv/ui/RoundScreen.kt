package build.didi.dijo.tv.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import build.didi.dijo.tv.core.game.block.ChoicePlay
import build.didi.dijo.tv.core.game.block.FibVoteContent
import build.didi.dijo.tv.core.game.block.FibVotePlay
import build.didi.dijo.tv.core.game.block.FillWriteContent
import build.didi.dijo.tv.core.game.block.GuessContent
import build.didi.dijo.tv.core.game.block.SplitVoteContent
import build.didi.dijo.tv.core.game.block.SplitVotePlay
import build.didi.dijo.tv.core.game.block.HivemindContent
import build.didi.dijo.tv.core.game.block.InputContent
import build.didi.dijo.tv.core.game.block.HeadsUpContent
import build.didi.dijo.tv.core.game.block.ImposterClueContent
import build.didi.dijo.tv.core.game.block.ImposterStealContent
import build.didi.dijo.tv.core.game.block.ImposterVotePlay
import build.didi.dijo.tv.core.game.block.WavelengthGuessContent
import build.didi.dijo.tv.core.game.block.WavelengthGuessPlay
import build.didi.dijo.tv.core.game.block.HivemindPlay
import build.didi.dijo.tv.core.game.block.QuipVoteContent
import build.didi.dijo.tv.core.game.block.QuipVotePlay
import build.didi.dijo.tv.core.game.block.QuipWriteContent
import build.didi.dijo.tv.core.game.block.MostLikelyContent
import build.didi.dijo.tv.core.game.block.MostLikelyPlay
import build.didi.dijo.tv.core.game.block.PollContent
import build.didi.dijo.tv.core.game.night.Member
import build.didi.dijo.tv.core.game.night.Reaction
import build.didi.dijo.tv.core.game.night.RoundState
import build.didi.dijo.tv.core.game.tv.TvGame
import build.didi.dijo.tv.core.game.tv.TvRound

/**
 * One round on the TV (design "TV · Guess, answering / reveal", "TV · Poll, results"): the
 * question and answers in the colours and shapes the phones use; who has answered (never what)
 * until the driver reveals; then the answer, who picked what, and the points.
 */
@Composable
fun RoundScreen(g: TvGame, r: TvRound, now: Long) {
    // Rounds already on the Breakout game screens (D35) draw there, from start to reveal.
    if (isSunnyRound(r)) { SunnyRoundScreen(g, r, now); return }
    val look = lookOf(g.game)
    val names = (g.players + g.watchers + g.undecided).associateBy { it.id }
    Column(
        Modifier.fillMaxSize().background(Dijo.Bg).drawBehind {
            val tint = if (r.state == RoundState.REVEAL && r.content is GuessContent) Dijo.Ok else look.color
            drawRect(Brush.radialGradient(listOf(tint.copy(alpha = 0.16f), Color.Transparent), center = Offset(size.width, 0f), radius = size.width * 0.5f))
        }.padding(horizontal = 42.dp, vertical = 30.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Wordmark()
            Spacer(Modifier.width(12.dp))
            val which = if (r.content is InputContent) "Before round 1" else "Round ${r.index + 1} of ${r.count}"
            Body(turnStepLabel(r, g.game.title) ?: "$which · ${g.game.title}${if (r.content.followsPrevious) " · vote" else ""}", 15.sp, maxLines = 1)
            Spacer(Modifier.weight(1f))
            when (r.state) {
                RoundState.OPEN -> r.deadline?.let { d -> r.timerSeconds?.let { TimerRing(d, it, now) } }
                RoundState.LOCKED -> Tag("Answers are in", Dijo.Surface2, Dijo.Ink)
                RoundState.REVEAL -> Tag(
                    when (r.content) {
                        is GuessContent -> "Answer revealed"; is MostLikelyContent -> "The room has spoken"
                        is HivemindContent -> "The hive has spoken"; is QuipVoteContent -> "Who wrote what"
                        is FibVoteContent -> "The truth"; is SplitVoteContent -> "How the room split"
                        is WavelengthGuessContent -> "The target"; is ImposterClueContent -> "Clues are in"
                        is ImposterStealContent -> "The imposter was…"; is HeadsUpContent -> "Round over"; else -> "Results"
                    },
                    if (r.content is GuessContent) Dijo.Ok else look.color, Dijo.IrisInk,
                )
            }
        }
        val turn = turnHeadline(r, names)
        if (turn != null) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Eyebrow(turn.first, look.color)
            Display(turn.second, if (r.state == RoundState.REVEAL) 32.sp else 44.sp, Modifier.widthIn(max = 1000.dp), maxLines = 2)
        } else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val ml = r.content as? MostLikelyContent
            (r.content as? GuessContent)?.subject?.takeIf { it.isNotBlank() }?.let { Eyebrow(it, Dijo.Iris) }
            if (ml != null) Eyebrow("Who's most likely to…", look.color)
            when (val c = r.content) {
                is InputContent -> Eyebrow(if (c.count > 1) "Everyone writes ${c.count} secret prompts" else "Everyone writes a secret prompt", look.color)
                is HivemindContent -> Eyebrow("Say what everyone else will say", look.color)
                is QuipWriteContent -> Eyebrow(if (c.truth != null) "Write a believable fake answer" else "Write your best answer", look.color)
                is QuipVoteContent -> Eyebrow(c.votePrompt, look.color)
                is FibVoteContent -> Eyebrow(c.votePrompt, look.color)
                is SplitVoteContent -> Eyebrow(c.votePrompt, look.color)
                is FillWriteContent -> Eyebrow(if (c.split) "Finish the dilemma so the room splits 50/50" else "Mad Libs · the story stays secret until the vote", look.color)
                else -> {}
            }
            // At a reveal with a list of answers, the prompt steps back to make room for them.
            val compact = r.state == RoundState.REVEAL && (r.content is QuipVoteContent || r.content is HivemindContent || r.content is FibVoteContent || r.content is SplitVoteContent)
            val text = ml?.rest ?: r.content.prompt
            Display(text, promptSize(text, compact), Modifier.widthIn(max = 790.dp), maxLines = if (compact) 2 else 3)
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            val reveal = r.revealed as? ChoicePlay
            if (!TurnBody(r, g.players, names, look.color)) when (val c = r.content) {
                is GuessContent -> Options(c.options, reveal?.pickedBy(), correct = if (reveal != null) c.correct else null, names)
                is PollContent -> if (reveal != null) PollBars(c.options, reveal.pickedBy(), names) else Options(c.options, null, null, names)
                is MostLikelyContent -> (r.revealed as? MostLikelyPlay)?.let { MostLikelyReveal(it, names, look.color) } ?: Nominees(g.players)
                is HivemindContent -> (r.revealed as? HivemindPlay)?.let { HiveReveal(it, names, look.color) } ?: TypingStatus(g.players, r.answered)
                is QuipWriteContent -> TypingStatus(g.players, r.answered)
                is InputContent -> TypingStatus(g.players, r.answered)
                is QuipVoteContent -> (r.revealed as? QuipVotePlay)?.let { QuipReveal(it, names, look.color) } ?: QuipVoteBoard(r.voteEntries, look.color)
                is FibVoteContent -> (r.revealed as? FibVotePlay)?.let { FibReveal(it, names, look.color) } ?: QuipVoteBoard(r.voteEntries, look.color)
                is FillWriteContent -> TypingStatus(g.players, r.answered)
                is SplitVoteContent -> (r.revealed as? SplitVotePlay)?.let { SplitReveal(it, names, look.color) } ?: TypingStatus(g.players, r.answered)
                else -> Body("This round can't be shown yet.", 18.sp)
            }
        }
        Footer(g, r)
    }
}

@Composable
private fun Tag(text: String, bg: Color, fg: Color) = Box(Modifier.clip(RoundedCornerShape(50)).background(bg).padding(horizontal = 15.dp, vertical = 7.dp)) {
    Text(text, color = fg, fontFamily = Dijo.Body, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1)
}

@Composable
private fun TimerRing(deadline: Long, seconds: Int, now: Long) {
    val left = ((deadline - now).coerceAtLeast(0) / 1000.0)
    val fraction = (left / seconds).toFloat().coerceIn(0f, 1f)
    Box(Modifier.size(57.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            drawCircle(Color.White.copy(alpha = 0.1f), style = Stroke(5.dp.toPx()))
            drawArc(Dijo.Iris, -90f, 360f * fraction, useCenter = false, style = Stroke(5.dp.toPx(), cap = StrokeCap.Round))
        }
        Text("${kotlin.math.ceil(left).toInt()}", color = Dijo.Ink, fontFamily = Dijo.Display, fontWeight = FontWeight.Black, fontSize = 22.sp)
    }
}

/** The options in a 2-column grid; at a guess reveal, the right one lights up and each shows who picked it. */
@Composable
private fun Options(options: List<String>, pickedBy: List<List<String>>?, correct: Int?, names: Map<String, Member>) =
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(13.dp)) {
        options.chunked(2).forEachIndexed { row, pair ->
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(13.dp)) {
                pair.forEachIndexed { col, label ->
                    val i = row * 2 + col
                    val isRight = correct == i
                    val dim = correct != null && !isRight
                    Row(
                        Modifier.weight(1f).fillMaxHeight().alpha(if (dim) 0.55f else 1f)
                            .clip(RoundedCornerShape(18.dp))
                            .background(if (isRight) Dijo.Ok.copy(alpha = 0.12f) else Dijo.Surface)
                            .border(if (isRight) 2.dp else 1.dp, if (isRight) Dijo.Ok else Dijo.Line, RoundedCornerShape(18.dp))
                            .padding(horizontal = 20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(optionColor(i)), contentAlignment = Alignment.Center) { OptionShape(i, 21.dp) }
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Display(label, 28.sp, maxLines = 2, weight = FontWeight.ExtraBold)
                            pickedBy?.get(i)?.let { ids -> Body(if (ids.isEmpty()) "Nobody" else ids.joinToString { names[it]?.name ?: it }, 13.sp, maxLines = 1) }
                        }
                        if (isRight) StrokeIcon(Icons.CHECK_CIRCLE, 33.dp, Dijo.Ok, width = 2.5f)
                        pickedBy?.let { Spacer(Modifier.width(12.dp)); Display("${it[i].size}", 26.sp, color = Dijo.InkSoft, maxLines = 1) }
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }

@Composable
private fun PollBars(options: List<String>, pickedBy: List<List<String>>, names: Map<String, Member>) =
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        val total = pickedBy.sumOf { it.size }.coerceAtLeast(1)
        options.forEachIndexed { i, label ->
            val n = pickedBy[i].size
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Display(label, 24.sp, Modifier.weight(1f), maxLines = 1, weight = FontWeight.ExtraBold)
                    Body(pickedBy[i].joinToString { names[it]?.name ?: it }, 15.sp, maxLines = 1)
                }
                Box(Modifier.fillMaxWidth().height(34.dp).clip(RoundedCornerShape(10.dp)).background(Dijo.Surface)) {
                    val fraction = n / total.toFloat()
                    Box(
                        Modifier.fillMaxHeight().fillMaxWidth(fraction.coerceAtLeast(0.06f)).clip(RoundedCornerShape(10.dp)).background(optionColor(i)),
                        contentAlignment = Alignment.CenterEnd,
                    ) { Text("${(fraction * 100).toInt()}%", Modifier.padding(end = 10.dp), color = Dijo.IrisInk, fontFamily = Dijo.Display, fontWeight = FontWeight.Black, fontSize = 18.sp) }
                }
            }
        }
    }

@Composable
private fun Footer(g: TvGame, r: TvRound) = Row(verticalAlignment = Alignment.CenterVertically) {
    when (r.state) {
        RoundState.REVEAL -> {
            val points = r.revealed?.points().orEmpty().filterValues { it > 0 }
            val turnLine = turnFooter(r, (g.players + g.watchers).associateBy { it.id }, g.driver)
            val ml = r.revealed as? MostLikelyPlay
            val quip = r.revealed as? QuipVotePlay
            if (turnLine != null) {
                Body(turnLine, 16.sp, color = Dijo.Ink, maxLines = 1)
            } else if (ml != null) {
                selfVoteLine(ml, (g.players + g.watchers).associateBy { it.id })?.let { Body(it, 16.sp, maxLines = 1) }
            } else if (quip != null) {
                val won = quip.winners().mapNotNull { id -> g.players.firstOrNull { it.id == id }?.name }
                Body(if (won.isEmpty()) "No votes this round" else "${won.joinToString(" & ")} take${if (won.size == 1) "s" else ""} the round · 1 point per vote", 16.sp, color = Dijo.Ink, maxLines = 1)
            } else if (r.content is FibVoteContent) {
                Body("${FibVotePlay.TRUTH_POINTS} for finding the truth · 1 for each player your fake fooled", 16.sp, maxLines = 1)
            } else if (r.content is SplitVoteContent) {
                Body("Closer to 50/50 scores more: up to ${SplitVotePlay.MAX_POINTS} points", 16.sp, maxLines = 1)
            } else if (r.content is HivemindContent) {
                Body("1 point for each other player who said the same thing", 16.sp, maxLines = 1)
            } else if (points.isNotEmpty()) {
                Text("+1 ", color = Dijo.Ok, fontFamily = Dijo.Display, fontWeight = FontWeight.Black, fontSize = 18.sp)
                Body(g.players.filter { it.id in points }.joinToString { it.name }, 16.sp, color = Dijo.Ink, maxLines = 1)
            } else if (r.content is GuessContent) {
                Body("Nobody got this one", 16.sp, maxLines = 1)
            }
            Spacer(Modifier.weight(1f))
            Body(g.driver?.let { "${it.name} moves on from their phone" } ?: "", 14.sp, color = Dijo.Mute, maxLines = 1)
        }
        else -> if (!showsAnswered(r)) {
            Body(turnFooter(r, (g.players + g.watchers).associateBy { it.id }, g.driver) ?: "", 16.sp, color = Dijo.InkSoft, maxLines = 1)
        } else {
            g.players.forEach { p ->
                val done = p.id in r.answered
                Box(Modifier.padding(end = 7.dp).alpha(if (done) 1f else 0.35f)) { Avatar(p.character, 33.dp, label = p.name) }
            }
            Spacer(Modifier.width(6.dp))
            Text("${r.answered.size} of ${g.players.size}", color = Dijo.Ink, fontFamily = Dijo.Body, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            Body(when { r.content is InputContent -> " written"; r.content is MostLikelyContent || r.content.followsPrevious -> " voted"; else -> " answered" }, 16.sp, maxLines = 1)
            Spacer(Modifier.weight(1f))
            val hint = when {
                r.state == RoundState.LOCKED -> g.driver?.let { "${it.name} reveals it from their phone" } ?: ""
                r.content is InputContent -> "Write on your phone · nobody will know whose is whose"
                r.live is ImposterVotePlay -> "Vote on your phone · not for yourself"
                r.live is WavelengthGuessPlay -> "Turn your dial on your phone"
                r.content is MostLikelyContent -> "Vote on your phone · votes stay secret until the reveal"
                r.content is HivemindContent -> "Type on your phone · answers stay hidden until the reveal"
                r.content is QuipWriteContent -> "Write on your phone · everyone votes next"
                r.content is QuipVoteContent -> "Vote on your phone · not for your own"
                r.content is FibVoteContent -> "Pick on your phone · one is real, the rest are fakes"
                r.content is SplitVoteContent -> "Yes or no on your phone · not on your own"
                r.content is FillWriteContent -> "Fill in on your phone"
                else -> "Answer on your phone"
            }
            Body(hint, 14.sp, color = Dijo.Mute, maxLines = 1)
        }
    }
}

/** The end of a game: the winner (if anyone scored), everyone's score, and what next. */
@Composable
fun ResultsScreen(g: TvGame, onPlayAgain: () -> Unit, onBack: () -> Unit, playAgain: FocusRequester) {
    val best = g.standings.firstOrNull()?.second ?: 0
    val winners = g.standings.filter { it.second == best && best > 0 }
    val winner = winners.singleOrNull()
    val rounds = g.rounds.count { it is GuessContent }
    Column(
        Modifier.fillMaxSize().background(Dijo.Bg).drawBehind {
            drawRect(Brush.radialGradient(listOf(Color(0xFFFFB86B).copy(alpha = 0.16f), Color.Transparent), center = Offset(size.width * 0.25f, size.height * 0.4f), radius = size.width * 0.5f))
        }.padding(horizontal = 42.dp, vertical = 30.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Wordmark(); Spacer(Modifier.width(12.dp)); Body("${g.game.title} · final results", 15.sp, maxLines = 1)
        }
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.width(345.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (winner != null) {
                    StrokeIcon(Icons.TROPHY, 63.dp, Color(0xFFFFB86B), width = 1.6f)
                    Eyebrow("Winner", Color(0xFFFFB86B))
                    Display(winner.first.name, 66.sp, maxLines = 1)
                    Body(if (rounds > 0) "${winner.second} of $rounds right" else "${winner.second} point${if (winner.second == 1) "" else "s"}", 18.sp)
                } else if (winners.size > 1) {
                    StrokeIcon(Icons.TROPHY, 63.dp, Color(0xFFFFB86B), width = 1.6f)
                    Eyebrow("It's a tie", Color(0xFFFFB86B))
                    Display(winners.joinToString(" & ") { it.first.name }, 48.sp, maxLines = 2)
                    Body(if (rounds > 0) "$best of $rounds right each" else "$best point${if (best == 1) "" else "s"} each", 18.sp)
                } else {
                    Display("That's a wrap", 56.sp)
                    Body("Thanks for playing.", 18.sp)
                }
            }
            Spacer(Modifier.width(36.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                g.standings.take(6).forEachIndexed { i, (m, pts) ->
                    val top = winners.any { it.first.id == m.id }
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp))
                            .background(if (top) Color(0xFFFFB86B).copy(alpha = 0.14f) else Dijo.Surface)
                            .border(if (top) 2.dp else 1.dp, if (top) Color(0xFFFFB86B) else Dijo.Line, RoundedCornerShape(15.dp))
                            .padding(horizontal = 18.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("${i + 1}", Modifier.width(26.dp), color = Dijo.Mute, fontFamily = Dijo.Display, fontWeight = FontWeight.Black, fontSize = 20.sp)
                        Avatar(m.character, 36.dp, label = m.name)
                        Spacer(Modifier.width(14.dp))
                        Display(m.name, 24.sp, Modifier.weight(1f), maxLines = 1, weight = FontWeight.ExtraBold)
                        Display("$pts", 25.sp, maxLines = 1)
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TvButton("Play again", onPlayAgain, Modifier.focusRequester(playAgain), accent = Dijo.Ink)
            TvButton("Back to games", onBack, primary = false)
            Spacer(Modifier.weight(1f))
            Body("Play again asks everyone in or watch again", 14.sp, color = Dijo.Mute, maxLines = 1)
        }
    }
}

/** Watchers' reactions floating up the right edge (D22), each with its character and name. */
/**
 * Watchers' reactions (D22, D35): each emoji floats up from the bottom right like a video call's
 * reactions, big first, with a small tag underneath saying who sent it, swaying gently as it rises
 * and fading out over 5 seconds.
 */
@Composable
fun ReactionsLayer(reactions: List<Reaction>, names: Map<String, Member>, now: Long) = Box(Modifier.fillMaxSize()) {
    reactions.forEach { re ->
        val m = names[re.member] ?: return@forEach
        val t = ((now - re.at) / 5000f).coerceIn(0f, 1f)
        val eased = 1 - (1 - t) * (1 - t)
        val alpha = when { t < 0.12f -> t / 0.12f; t > 0.85f -> (1 - t) / 0.15f; else -> 1f }
        val lane = (re.seq % 3).toInt() * 34
        val sway = (kotlin.math.sin(t * 2 * Math.PI * 1.5) * 10).toFloat()
        Column(
            Modifier.align(Alignment.BottomEnd).padding(end = (36 + lane).dp, bottom = 80.dp)
                .offset(x = sway.dp, y = (-330 * eased).dp).alpha(alpha),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(re.emoji, fontSize = 52.sp, lineHeight = 56.sp)
            Row(
                Modifier.clip(RoundedCornerShape(50)).background(Color.White).border(2.dp, Color(0xFF1B1530), RoundedCornerShape(50))
                    .padding(start = 3.dp, top = 2.dp, end = 10.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Avatar(m.character, 18.dp)
                Spacer(Modifier.width(5.dp))
                Text(m.name, color = Color(0xFF1B1530), fontFamily = Dijo.Body, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp, maxLines = 1)
            }
        }
    }
}

/**
 * The prompt's size: long prompts (an instruction, a long question, something a player wrote)
 * step down so they fit in their lines rather than being cut off.
 */
private fun promptSize(text: String, compact: Boolean) = when {
    compact -> if (text.length > 80) 26.sp else 30.sp
    text.length > 110 -> 32.sp
    text.length > 75 -> 38.sp
    else -> 44.sp
}
