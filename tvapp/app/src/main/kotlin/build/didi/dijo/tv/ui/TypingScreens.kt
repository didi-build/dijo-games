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
import androidx.compose.foundation.layout.height
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.tv.material3.Text
import build.didi.dijo.tv.core.game.block.Entry
import build.didi.dijo.tv.core.game.block.FibVotePlay
import build.didi.dijo.tv.core.game.block.HivemindPlay
import build.didi.dijo.tv.core.game.block.SplitVotePlay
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

/** A Mad Libs story with its filled-in words in [accent]; a one-liner as it is. */
fun storyText(e: Entry, accent: Color): AnnotatedString = buildAnnotatedString {
    e.segments.forEach { seg -> if (seg.filled) withStyle(SpanStyle(color = accent, fontWeight = FontWeight.Black)) { append(seg.text) } else append(seg.text) }
}

@Composable
private fun EntryText(e: Entry, size: androidx.compose.ui.unit.TextUnit, accent: Color, modifier: Modifier = Modifier, maxLines: Int = 3) {
    val story = e.segments.any { it.filled }
    Text(
        storyText(e, accent), modifier,
        color = if (story) Dijo.InkSoft else Dijo.Ink, fontFamily = Dijo.Display, fontWeight = if (story) FontWeight.Bold else FontWeight.ExtraBold,
        fontSize = size, lineHeight = size * 1.2f, maxLines = maxLines, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
    )
}

/** A vote on what the room wrote (Quip Clash, Mad Libs, Fib Finder): no names, in the option colours and shapes the phones use. */
@Composable
fun QuipVoteBoard(entries: List<Entry>, accent: Color) {
    if (entries.isEmpty()) { Display("Nobody wrote anything", 36.sp); return }
    val stories = entries.any { e -> e.segments.any { it.filled } }
    val cols = if (entries.size > 6) 3 else 2
    val font = when { entries.size > 6 -> 16.sp; stories -> 18.sp; else -> 22.sp }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        entries.chunked(cols).forEachIndexed { r, row ->
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEachIndexed { c, e ->
                    val i = r * cols + c
                    Row(
                        Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(16.dp)).background(Dijo.Surface).border(1.dp, Dijo.Line, RoundedCornerShape(16.dp))
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(optionColor(i)), contentAlignment = Alignment.Center) { OptionShape(i, 17.dp) }
                        Spacer(Modifier.width(12.dp))
                        EntryText(e, font, accent, maxLines = if (stories) 4 else 3)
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
                EntryText(e, if (e.segments.any { it.filled }) 15.sp else 20.sp, accent, Modifier.weight(1f), maxLines = if (e.segments.any { it.filled }) 2 else 1)
                names[e.author ?: ""]?.let { a ->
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

/** Fib Finder reveal: the real answer and who found it on the left; each fake, its author and who it fooled on the right. */
@Composable
fun FibReveal(play: FibVotePlay, names: Map<String, Member>, accent: Color) = Row(Modifier.fillMaxSize()) {
    val voters = play.votersOf()
    Column(Modifier.width(330.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)) {
        Eyebrow("The real answer", Dijo.Ok)
        Display(play.content.truth, 50.sp, maxLines = 2)
        val found = play.finders().mapNotNull(names::get)
        if (found.isEmpty()) Body("Nobody found it", 16.sp) else {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { found.take(6).forEach { Avatar(it.character, 40.dp, label = it.name) } }
            Body("${found.joinToString { it.name }} found it · +${FibVotePlay.TRUTH_POINTS} each", 15.sp, color = Dijo.Ink, maxLines = 2)
        }
    }
    Spacer(Modifier.width(30.dp))
    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)) {
        val fakes = play.entries.indices.filter { play.entries[it].author != null }.sortedByDescending { voters[it].size }
        fakes.take(5).forEach { i ->
            val e = play.entries[i]
            val fooled = voters[i]
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp)).background(Dijo.Surface).border(1.dp, Dijo.Line, RoundedCornerShape(15.dp))
                    .padding(horizontal = 16.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Display(e.text, 20.sp, Modifier.weight(1f), maxLines = 1, weight = FontWeight.ExtraBold)
                Body("fake by", 11.sp, color = Dijo.Mute, maxLines = 1)
                names[e.author ?: ""]?.let { a -> Box(Modifier.padding(horizontal = 6.dp)) { Avatar(a.character, 24.dp, label = a.name) }; Body(a.name, 13.sp, Modifier.width(64.dp), maxLines = 1) }
                Row(Modifier.width(110.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (fooled.isEmpty()) Body("fooled nobody", 11.sp, color = Dijo.Mute, maxLines = 1)
                    else fooled.take(4).forEach { v -> names[v]?.let { Box(Modifier.padding(end = 3.dp)) { Avatar(it.character, 22.dp, label = it.name) } } }
                }
                Display(if (fooled.isEmpty()) "0" else "+${fooled.size}", 21.sp, Modifier.width(40.dp), color = if (fooled.isEmpty()) Dijo.Mute else accent, maxLines = 1)
            }
        }
        if (fakes.size > 5) Body("and ${fakes.size - 5} more", 13.sp, Modifier.padding(start = 16.dp), color = Dijo.Mute)
    }
}

/** Split the Room reveal: each dilemma's yes/no split, who wrote it and their points, best split first. */
@Composable
fun SplitReveal(play: SplitVotePlay, names: Map<String, Member>, accent: Color) {
    val rows = play.entries.indices.sortedByDescending { play.pointsFor(it) }
    val best = rows.firstOrNull()?.let(play::pointsFor) ?: 0
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(9.dp, Alignment.CenterVertically)) {
        rows.take(5).forEach { i ->
            val e = play.entries[i]
            val yes = play.yesOf(i).size
            val no = play.noOf(i).size
            val pts = play.pointsFor(i)
            val top = pts == best && pts > 0
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp))
                    .background(if (top) accent.copy(alpha = 0.10f) else Dijo.Surface)
                    .border(if (top) 2.dp else 1.dp, if (top) accent else Dijo.Line, RoundedCornerShape(15.dp))
                    .padding(horizontal = 16.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    EntryText(e, 17.sp, accent, maxLines = 1)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f).height(10.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.10f))) {
                            if (yes + no > 0 && yes > 0) Box(Modifier.fillMaxHeight().fillMaxWidth(yes / (yes + no).toFloat()).clip(RoundedCornerShape(50)).background(accent))
                        }
                        Body("Yes $yes · No $no", 12.sp, Modifier.width(96.dp).padding(start = 10.dp), maxLines = 1)
                    }
                }
                Spacer(Modifier.width(14.dp))
                names[e.author ?: ""]?.let { a -> Avatar(a.character, 28.dp, label = a.name); Body(a.name, 13.sp, Modifier.width(70.dp).padding(start = 8.dp), maxLines = 1) }
                Display(if (pts == 0) "0" else "+$pts", 22.sp, Modifier.width(40.dp), color = if (top) accent else Dijo.Ink, maxLines = 1)
            }
        }
        if (rows.size > 5) Body("and ${rows.size - 5} more", 13.sp, Modifier.padding(start = 16.dp), color = Dijo.Mute)
    }
}
