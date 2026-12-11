package build.didi.dijo.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import build.didi.dijo.tv.core.game.block.HeadsUpPlay
import build.didi.dijo.tv.core.game.block.ImposterCase
import build.didi.dijo.tv.core.game.block.ImposterCluePlay
import build.didi.dijo.tv.core.game.block.ImposterStealPlay
import build.didi.dijo.tv.core.game.block.ImposterVotePlay
import build.didi.dijo.tv.core.game.block.WavelengthBlock
import build.didi.dijo.tv.core.game.block.WavelengthCluePlay
import build.didi.dijo.tv.core.game.block.WavelengthGuessPlay
import build.didi.dijo.tv.core.game.night.Member
import build.didi.dijo.tv.core.game.night.RoundState
import build.didi.dijo.tv.core.game.tv.TvRound

// Turn-taking rounds on the TV (D31, design "Wave 3"): Wavelength, Imposter and Heads Up.
// The TV is in front of everyone, so these never show a word, a target or an imposter
// before the reveal.

private val Cool = Color(0xFF4DA3FF)
private val Warm = Color(0xFFFF7A8A)

/** The eyebrow and headline for a turn-taking round, or null for other rounds. */
fun turnHeadline(r: TvRound, names: Map<String, Member>): Pair<String, String>? {
    fun name(id: String?) = id?.let { names[it]?.name ?: it } ?: "Someone"
    return when (val p = r.live) {
        is WavelengthCluePlay -> "Wavelength" to "${p.content.left} ↔ ${p.content.right}"
        is WavelengthGuessPlay -> "${name(p.giver)}'s clue" to (p.clue?.let { "“$it”" } ?: "No clue this time")
        is ImposterCluePlay -> "Category: ${p.content.case.category}" to if (r.state == RoundState.REVEAL) "Talk it over" else "Who doesn't know the word?"
        is ImposterVotePlay -> "Category: ${p.content.case.category}" to "Who's the imposter?"
        is ImposterStealPlay -> "Category: ${p.content.case.category}" to when {
            r.state == RoundState.REVEAL -> "The imposter was ${name(p.imposter)}"
            p.caught -> "${name(p.imposter)} was caught!"
            else -> "Votes are in"
        }
        is HeadsUpPlay -> "Heads Up · ${p.content.category}" to when {
            r.state == RoundState.REVEAL -> "Words got this round"
            p.running -> "Help ${name(p.hotSeat)} guess the word"
            else -> "${name(p.hotSeat)} is up next"
        }
        else -> drawingHeadline(r, names)
    }
}

/** The header's step label for a turn-taking round ("Case 2 of 3 · turn 1 of 3"), or null. */
fun turnStepLabel(r: TvRound, title: String): String? = when (val p = r.live) {
    is ImposterCluePlay -> "Case ${r.index + 1} of ${r.count} · $title · turn ${p.content.turn} of ${p.content.case.turns}"
    is ImposterVotePlay -> "Case ${r.index + 1} of ${r.count} · $title · vote"
    is ImposterStealPlay -> "Case ${r.index + 1} of ${r.count} · $title"
    is WavelengthGuessPlay -> "Round ${r.index + 1} of ${r.count} · $title · guess"
    is HeadsUpPlay -> "Round ${r.index + 1} of ${r.count} · $title · ${p.content.category}"
    else -> drawingStepLabel(r, title)
}

/** The body of a turn-taking round, or false if [r] isn't one. */
@Composable
fun TurnBody(r: TvRound, players: List<Member>, names: Map<String, Member>, accent: Color): Boolean {
    when (val p = r.live) {
        is WavelengthCluePlay -> WavelengthWaiting(p, names, accent)
        is WavelengthGuessPlay -> WavelengthDials(p, r, players.count { it.id != p.giver }, names)
        is ImposterCluePlay -> ClueGrid(p.imposterCase, p.content.case.turns, if (r.state == RoundState.OPEN) p.speaker else null, names, accent)
        is ImposterVotePlay -> ClueGrid(p.imposterCase, p.content.case.turns, null, names, accent, voted = r.answered)
        is ImposterStealPlay -> if (r.state == RoundState.REVEAL) ImposterReveal(p, names, accent) else ImposterCaught(p, names, accent)
        is HeadsUpPlay -> if (r.state == RoundState.REVEAL) HeadsUpSummary(p, names, accent) else HeadsUpLive(p, names, accent)
        else -> return DrawingBody(r, players, names, accent)
    }
    return true
}

/** The footer line for a turn-taking round, or null for other rounds. */
fun turnFooter(r: TvRound, names: Map<String, Member>, driver: Member?): String? {
    fun name(id: String?) = id?.let { names[it]?.name ?: it } ?: "Someone"
    return when (val p = r.live) {
        is WavelengthCluePlay -> "Only ${name(p.giver)} can see the target"
        is WavelengthGuessPlay -> if (r.state == RoundState.REVEAL) "Bullseye 3 · close 2 · nearby 1 · the clue-giver gets the average" else "Turn your dial on your phone · moves until time runs out"
        is ImposterCluePlay -> if (r.state == RoundState.REVEAL) {
            if (p.content.turn < p.content.case.turns) "Question, accuse, defend · then turn ${p.content.turn + 1} of ${p.content.case.turns}" else "Make your case · then everyone votes"
        } else "Clues go round one at a time · the word is never shown here"
        is ImposterVotePlay -> null
        is ImposterStealPlay -> when {
            r.state == RoundState.REVEAL -> when {
                !p.caught -> "${name(p.imposter)} got away with it: 1 point, plus 1 for each player fooled"
                p.stolen -> "Caught, but ${name(p.imposter)} guessed the word: +${p.points()[p.imposter] ?: 0} for the steal, nothing for the catchers"
                else -> "+1 to each player who spotted ${name(p.imposter)}"
            }
            r.state == RoundState.OPEN -> "One guess at the word steals the case"
            else -> driver?.let { "${it.name} reveals the imposter from their phone" } ?: ""
        }
        is HeadsUpPlay -> when {
            r.state == RoundState.REVEAL -> "1 point per word got"
            p.running -> "The word is never on the TV · only ${name(p.hotSeat)} taps Got it or Pass"
            else -> "The words show on everyone else's phone, never here"
        }
        else -> drawingFooter(r, names)
    }
}

// ---- Wavelength ----

/** The scale from [left] to [right], with the target (at the reveal) and everyone's dials. */
@Composable
private fun Scale(left: String, right: String, target: Int?, dials: List<Pair<Member, Int>>, points: Map<String, Int> = emptyMap()) =
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth().height(96.dp)) {
            val w = maxWidth
            Box(
                Modifier.fillMaxSize().clip(RoundedCornerShape(24.dp)).drawBehind {
                    drawRect(Brush.horizontalGradient(listOf(Cool, Dijo.Iris, Warm)))
                    if (target != null) {
                        val zone = WavelengthBlock.CLOSE / WavelengthBlock.DIAL_MAX.toFloat() * size.width
                        val x = target / WavelengthBlock.DIAL_MAX.toFloat() * size.width
                        drawRect(Color.White.copy(alpha = 0.3f), Offset(x - zone, 0f), Size(zone * 2, size.height))
                        drawRect(Color.White, Offset(x - 2.dp.toPx(), 0f), Size(4.dp.toPx(), size.height))
                    }
                },
            )
            dials.forEach { (m, d) ->
                val x = w * (d / WavelengthBlock.DIAL_MAX.toFloat())
                Column(Modifier.offset(x = x - 26.dp, y = 18.dp).width(52.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Avatar(m.character, 44.dp, label = m.name)
                    points[m.id]?.let { Text2("+$it") }
                }
            }
        }
        Row(Modifier.fillMaxWidth()) {
            Display(left, 26.sp, maxLines = 1, color = Cool)
            Spacer(Modifier.weight(1f))
            Display(right, 26.sp, maxLines = 1, color = Warm)
        }
    }

@Composable
private fun Text2(text: String) = Display(text, 16.sp, maxLines = 1)

@Composable
private fun WavelengthWaiting(p: WavelengthCluePlay, names: Map<String, Member>, accent: Color) =
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(26.dp, Alignment.CenterVertically)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(22.dp)) {
            p.giver?.let(names::get)?.let { Avatar(it.character, 96.dp, label = it.name) }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Display("${p.giver?.let { names[it]?.name } ?: "Someone"} is thinking of a clue", 36.sp, maxLines = 1)
                Body("They can see a secret spot on the scale. Everyone else: get ready to turn your dial.", 18.sp, maxLines = 2)
            }
        }
        Scale(p.content.left, p.content.right, target = null, dials = emptyList())
    }

@Composable
private fun WavelengthDials(p: WavelengthGuessPlay, r: TvRound, guessers: Int, names: Map<String, Member>) {
    val revealed = r.state == RoundState.REVEAL
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically)) {
        if (revealed) {
            val dials = p.guesses.mapNotNull { (id, d) -> names[id]?.let { it to d } }
            Scale(p.content.left, p.content.right, p.target, dials, p.points())
            val giverPts = p.giver?.let { p.points()[it] }
            if (giverPts != null) Body("${names[p.giver]?.name ?: p.giver} scores the average: +$giverPts", 18.sp, color = Dijo.Ink, maxLines = 1)
        } else {
            // Before the reveal: the scale alone. Where people have turned their dials stays hidden.
            Scale(p.content.left, p.content.right, target = null, dials = emptyList())
            Body("${(r.answered - setOfNotNull(p.giver)).size} of $guessers dials set", 18.sp, maxLines = 1)
        }
    }
}

// ---- Imposter ----

/** Each player's clues, turn by turn; whoever's go it is lights up. Votes show as ticks. */
@Composable
private fun ClueGrid(case: ImposterCase, turns: Int, speaker: String?, names: Map<String, Member>, accent: Color, voted: Set<String>? = null) {
    val rows = case.order
    val big = rows.size <= 6
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(if (big) 10.dp else 5.dp, Alignment.CenterVertically)) {
        rows.forEach { id ->
            val m = names[id]
            val on = id == speaker
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                    .background(if (on) accent.copy(alpha = 0.14f) else Dijo.Surface)
                    .border(if (on) 2.dp else 1.dp, if (on) accent else Dijo.Line, RoundedCornerShape(16.dp))
                    .padding(horizontal = 16.dp, vertical = if (big) 8.dp else 3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(Modifier.width(220.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    m?.let { Avatar(it.character, if (big) 40.dp else 26.dp, label = it.name) }
                    Display(m?.name ?: id, if (big) 22.sp else 17.sp, maxLines = 1, weight = FontWeight.ExtraBold)
                }
                val said = case.clues[id].orEmpty()
                (0 until turns).forEach { t ->
                    val text = when {
                        t < said.size -> said[t] ?: "·"
                        on && t == said.size -> "typing…"
                        else -> ""
                    }
                    val color = when {
                        t < said.size && said[t] != null -> Dijo.Ink
                        on -> accent
                        else -> Dijo.Mute
                    }
                    Box(Modifier.weight(1f)) { Display(text, if (big) 26.sp else 18.sp, color = color, maxLines = 1) }
                }
                if (voted != null) Box(Modifier.width(90.dp), contentAlignment = Alignment.CenterEnd) {
                    Body(if (id in voted) "Voted" else "…", 15.sp, color = if (id in voted) Dijo.Ok else Dijo.Mute, maxLines = 1)
                }
            }
        }
    }
}

/** A caught imposter is guessing (or nobody was caught and the driver is about to reveal). */
@Composable
private fun ImposterCaught(p: ImposterStealPlay, names: Map<String, Member>, accent: Color) =
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
        if (p.caught) {
            names[p.imposter]?.let { Avatar(it.character, 140.dp, label = it.name) }
            Display("${p.catchers.size} of ${p.votes.size} voted for ${names[p.imposter]?.name ?: p.imposter}", 30.sp, maxLines = 1)
            Body(if (p.guess == null) "They're guessing the word on their phone…" else "Their guess is in.", 20.sp, maxLines = 1)
        } else {
            Display("Did the imposter get away with it?", 36.sp, maxLines = 1)
        }
    }

@Composable
private fun ImposterReveal(p: ImposterStealPlay, names: Map<String, Member>, accent: Color) = Row(Modifier.fillMaxSize()) {
    Column(Modifier.width(420.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)) {
        names[p.imposter]?.let { Avatar(it.character, 110.dp, label = it.name) }
        Body("The word was", 18.sp, maxLines = 1)
        Display(p.content.case.word, 48.sp, maxLines = 1)
        val outcome = when {
            !p.caught -> "Got away with it!"
            p.stolen -> "Caught, then stole it with “${p.guess}”"
            p.guess != null -> "Caught! Guessed “${p.guess}”"
            else -> "Caught!"
        }
        Box(Modifier.clip(RoundedCornerShape(14.dp)).background(accent.copy(alpha = 0.16f)).border(1.dp, accent, RoundedCornerShape(14.dp)).padding(horizontal = 16.dp, vertical = 10.dp)) {
            Body(outcome, 20.sp, color = Dijo.Ink, maxLines = 2)
        }
    }
    Spacer(Modifier.width(40.dp))
    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)) {
        p.tally().take(6).forEach { (id, by) ->
            val isImp = id == p.imposter
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (isImp) accent.copy(alpha = 0.12f) else Dijo.Surface)
                    .border(if (isImp) 2.dp else 1.dp, if (isImp) accent else Dijo.Line, RoundedCornerShape(16.dp)).padding(horizontal = 18.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                names[id]?.let { Avatar(it.character, 38.dp, label = it.name) }
                Display(names[id]?.name ?: id, 22.sp, Modifier.width(130.dp), maxLines = 1, weight = FontWeight.ExtraBold)
                Body("voted for by", 13.sp, color = Dijo.Mute, maxLines = 1)
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) { by.forEach { v -> names[v]?.let { Avatar(it.character, 26.dp, label = it.name) } } }
                Display("${by.size}", 24.sp, maxLines = 1)
            }
        }
        if (p.tally().isEmpty()) Body("Nobody voted.", 18.sp)
    }
}

// ---- Heads Up ----

@Composable
private fun HeadsUpLive(p: HeadsUpPlay, names: Map<String, Member>, accent: Color) = Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
    val seat = p.hotSeat?.let(names::get)
    Column(Modifier.width(380.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        seat?.let { Avatar(it.character, 140.dp, label = it.name) }
        Display(seat?.name ?: "", 44.sp, maxLines = 1)
        Body(if (p.running) "is in the hot seat" else "starts their turn from their phone", 20.sp, maxLines = 1)
    }
    Spacer(Modifier.width(40.dp))
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (p.running) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Count("${p.gotSoFar}", "got it", Dijo.Ok)
                Count("${p.passedSoFar}", "passed", Dijo.Mute)
            }
            Body("Describe it, act it out, hum it. Just don't say it.", 20.sp, maxLines = 2)
        } else {
            val last = p.turns.lastOrNull()
            if (last != null) {
                Eyebrow("${names[last.player]?.name ?: last.player} got ${last.got.size}", accent)
                WordChips(last.got, last.passed)
            } else {
                Body("Everyone takes one turn in the hot seat. The words show on everyone else's phone.", 20.sp, maxLines = 3)
            }
        }
    }
}

@Composable
private fun Count(n: String, label: String, color: Color) =
    Column(Modifier.clip(RoundedCornerShape(20.dp)).background(color.copy(alpha = 0.12f)).border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(20.dp)).padding(horizontal = 26.dp, vertical = 14.dp)) {
        Display(n, 48.sp, maxLines = 1)
        Body(label, 16.sp, maxLines = 1)
    }

@Composable
private fun WordChips(got: List<String>, passed: List<String>) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    (got.map { it to true } + passed.map { it to false }).take(10).chunked(2).forEach { pair ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            pair.forEach { (w, ok) ->
                Box(
                    Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(if (ok) Dijo.Ok.copy(alpha = 0.10f) else Dijo.Surface)
                        .border(1.dp, if (ok) Dijo.Ok.copy(alpha = 0.4f) else Dijo.Line, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 8.dp),
                ) { Display((if (ok) "✓ " else "✗ ") + w, 20.sp, color = if (ok) Dijo.Ink else Dijo.Mute, maxLines = 1, weight = FontWeight.ExtraBold) }
            }
            if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

/** The round's turns, most words first, as bars. */
@Composable
private fun HeadsUpSummary(p: HeadsUpPlay, names: Map<String, Member>, accent: Color) =
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)) {
        val turns = p.turns.sortedByDescending { it.got.size }
        val most = turns.maxOfOrNull { it.got.size }?.coerceAtLeast(1) ?: 1
        turns.take(8).forEach { t ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                names[t.player]?.let { Avatar(it.character, 36.dp, label = it.name) }
                Display(names[t.player]?.name ?: t.player, 20.sp, Modifier.width(130.dp), maxLines = 1, weight = FontWeight.ExtraBold)
                Box(Modifier.weight(1f).height(30.dp)) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(t.got.size / most.toFloat()).clip(RoundedCornerShape(10.dp)).background(accent).alpha(if (t.got.isEmpty()) 0f else 1f))
                }
                Display("${t.got.size}", 24.sp, Modifier.width(44.dp), maxLines = 1)
            }
        }
        if (turns.isEmpty()) Body("Nobody took a turn.", 18.sp)
    }

/** True for rounds that list who has answered in the footer; turn-taking steps say whose go it is instead. */
fun showsAnswered(r: TvRound) = !isDrawingRound(r) && r.live !is HeadsUpPlay && r.live !is ImposterCluePlay && r.live !is WavelengthCluePlay &&
    r.live !is WavelengthGuessPlay && r.live !is ImposterStealPlay
