package build.didi.dijo.tv.ui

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import build.didi.dijo.tv.core.game.block.HivemindPlay
import build.didi.dijo.tv.core.game.block.QuipVotePlay
import build.didi.dijo.tv.core.game.night.Member

// Typing rounds on the TV (design "Wave 2a"): who has answered while everyone types, the
// hive's answer at a Hivemind reveal, and Quip Clash's anonymous vote and its reveal.

/** While typing: each player's character, lit once they've sent an answer (never what). */
@Composable
fun TypingStatus(players: List<Member>, answered: Set<String>) {
    val size = if (players.size > 8) 48.dp else 72.dp
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically)) {
        players.chunked(8).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                row.forEach { p ->
                    val done = p.id in answered
                    Column(Modifier.alpha(if (done) 1f else 0.4f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Avatar(p.character, size, label = p.name)
                        Display(p.name, 17.sp, maxLines = 1, weight = FontWeight.ExtraBold)
                        Body(if (done) "Answered" else "Thinking…", 12.sp, color = if (done) Dijo.Ok else Dijo.Mute, maxLines = 1)
                    }
                }
            }
        }
    }
}

/** Hivemind reveal: the biggest match on the left ("the hive says"), the other answers on the right. */
@Composable
fun HiveReveal(play: HivemindPlay, names: Map<String, Member>, accent: Color) = Row(Modifier.fillMaxSize()) {
    val clusters = play.clusters()
    val top = clusters.firstOrNull()
    Column(Modifier.width(330.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)) {
        if (top == null) {
            Display("Nobody answered", 40.sp)
        } else {
            Eyebrow(if (top.players.size > 1) "The hive says" else "No matches this time", accent)
            Display(top.label, 56.sp, maxLines = 2)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { top.players.take(6).forEach { id -> names[id]?.let { Avatar(it.character, 52.dp, label = it.name) } } }
            if (top.players.size > 1) Body("${top.players.joinToString { names[it]?.name ?: it }} · +${top.players.size - 1} each", 16.sp, color = Dijo.Ink, maxLines = 2)
        }
    }
    Spacer(Modifier.width(36.dp))
    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(9.dp, Alignment.CenterVertically)) {
        clusters.drop(1).take(6).forEach { c ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp)).background(Dijo.Surface).border(1.dp, Dijo.Line, RoundedCornerShape(15.dp))
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Display(c.label, 22.sp, Modifier.weight(1f), maxLines = 1, weight = FontWeight.ExtraBold)
                c.players.take(6).forEach { id -> names[id]?.let { Box(Modifier.padding(start = 4.dp)) { Avatar(it.character, 30.dp, label = it.name) } } }
                val pts = c.players.size - 1
                Body(if (pts > 0) "+$pts each" else "no match", 14.sp, Modifier.width(84.dp).padding(start = 12.dp), color = if (pts > 0) accent else Dijo.Mute, maxLines = 1, bold = true)
            }
        }
        val more = clusters.size - 7
        if (more > 0) Body("and $more more", 13.sp, Modifier.padding(start = 16.dp), color = Dijo.Mute)
    }
}

/** Quip Clash vote: the answers, without names, in the option colours and shapes the phones use. */
@Composable
fun QuipVoteBoard(answers: List<String>) {
    if (answers.isEmpty()) { Display("Nobody wrote anything", 36.sp); return }
    val cols = if (answers.size > 6) 3 else 2
    val font = if (answers.size > 6) 17.sp else 22.sp
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        answers.chunked(cols).forEachIndexed { r, row ->
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEachIndexed { c, text ->
                    val i = r * cols + c
                    Row(
                        Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(16.dp)).background(Dijo.Surface).border(1.dp, Dijo.Line, RoundedCornerShape(16.dp))
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(optionColor(i)), contentAlignment = Alignment.Center) { OptionShape(i, 17.dp) }
                        Spacer(Modifier.width(12.dp))
                        Display(text, font, maxLines = 3, weight = FontWeight.ExtraBold)
                    }
                }
                repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** Answers listed at a Quip Clash reveal; the rest (fewest votes) are summed up below. */
private const val SHOWN = 5

/** Quip Clash reveal: every answer with who wrote it, who voted for it and its points, best first. */
@Composable
fun QuipReveal(play: QuipVotePlay, names: Map<String, Member>, accent: Color) {
    val voters = play.votersOf()
    val winners = play.winners().toSet()
    val rows = play.entries.indices.sortedByDescending { voters[it].size }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)) {
        rows.take(SHOWN).forEach { i ->
            val e = play.entries[i]
            val top = e.author in winners
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp))
                    .background(if (top) accent.copy(alpha = 0.12f) else Dijo.Surface)
                    .border(if (top) 2.dp else 1.dp, if (top) accent else Dijo.Line, RoundedCornerShape(15.dp))
                    .padding(horizontal = 16.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(30.dp).clip(RoundedCornerShape(9.dp)).background(optionColor(i)), contentAlignment = Alignment.Center) { OptionShape(i, 15.dp) }
                Spacer(Modifier.width(12.dp))
                Display(e.text, 20.sp, Modifier.weight(1f), maxLines = 1, weight = FontWeight.ExtraBold)
                names[e.author]?.let { a ->
                    Avatar(a.character, 28.dp, label = a.name)
                    Body(a.name, 13.sp, Modifier.width(78.dp).padding(start = 8.dp), maxLines = 1)
                }
                Row(Modifier.width(120.dp)) { voters[i].take(5).forEach { v -> names[v]?.let { Box(Modifier.padding(end = 3.dp)) { Avatar(it.character, 20.dp, label = it.name) } } } }
                Display(if (voters[i].isEmpty()) "0" else "+${voters[i].size}", 22.sp, Modifier.width(44.dp), color = if (top) accent else Dijo.Ink, maxLines = 1)
            }
        }
        if (rows.size > SHOWN) Body("and ${rows.size - SHOWN} more", 13.sp, Modifier.padding(start = 16.dp), color = Dijo.Mute)
    }
}
