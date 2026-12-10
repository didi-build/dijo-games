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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import build.didi.dijo.tv.core.game.block.MostLikelyPlay
import build.didi.dijo.tv.core.game.block.MostLikelySummary
import build.didi.dijo.tv.core.game.night.Member
import build.didi.dijo.tv.core.game.tv.TvGame

// "Most likely to" on the TV (design "Wave 1"): the players as tiles while voting, the room's
// pick with who picked whom at the reveal, and the verdicts at the end.

/** While voting: everyone who can be picked, as characters. Votes stay hidden. */
@Composable
fun Nominees(players: List<Member>) {
    val cols = 4
    val avatar = if (players.size > 8) 36.dp else 48.dp
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)) {
        players.chunked(cols).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { p ->
                    Row(
                        Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(Dijo.Surface).border(1.dp, Dijo.Line, RoundedCornerShape(16.dp))
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Avatar(p.character, avatar, label = p.name)
                        Spacer(Modifier.width(12.dp))
                        Display(p.name, 21.sp, maxLines = 1, weight = FontWeight.ExtraBold)
                    }
                }
                repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** The reveal: the room's pick (everyone tied) on the left, every vote on the right. */
@Composable
fun MostLikelyReveal(play: MostLikelyPlay, names: Map<String, Member>, accent: Color) = Row(Modifier.fillMaxSize()) {
    val winners = play.winners().mapNotNull(names::get)
    val tally = play.tally()
    val voters = play.nominees.size
    Column(Modifier.width(300.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)) {
        if (winners.isEmpty()) {
            Display("Nobody voted", 40.sp)
        } else {
            StrokeIcon(Icons.CROWN, 46.dp, accent, width = 1.8f)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                winners.forEach { Avatar(it.character, if (winners.size > 1) 96.dp else 150.dp, label = it.name) }
            }
            Display(winners.joinToString(" & ") { it.name }, if (winners.size > 1) 36.sp else 54.sp, maxLines = 2)
            val n = tally.first().second.size
            Body(if (winners.size > 1) "It's a tie · $n of $voters votes each" else "$n of $voters votes", 17.sp)
        }
    }
    Spacer(Modifier.width(36.dp))
    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(9.dp, Alignment.CenterVertically)) {
        tally.take(5).forEach { (id, by) ->
            val who = names[id] ?: return@forEach
            val top = winners.any { it.id == id }
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp))
                    .background(if (top) accent.copy(alpha = 0.12f) else Dijo.Surface)
                    .border(if (top) 2.dp else 1.dp, if (top) accent else Dijo.Line, RoundedCornerShape(15.dp))
                    .padding(horizontal = 16.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Avatar(who.character, 36.dp, label = who.name)
                Spacer(Modifier.width(12.dp))
                Display(who.name, 21.sp, Modifier.width(100.dp), maxLines = 1, weight = FontWeight.ExtraBold)
                Body("picked by", 11.sp, color = Dijo.Mute, maxLines = 1)
                Spacer(Modifier.width(6.dp))
                by.take(6).forEach { v -> names[v]?.let { Box(Modifier.padding(end = 3.dp)) { Avatar(it.character, 22.dp, label = it.name) } } }
                Spacer(Modifier.width(4.dp))
                Body(by.joinToString { names[it]?.name ?: it }, 12.sp, Modifier.weight(1f), maxLines = 1)
                Display("${by.size}", 25.sp, maxLines = 1)
            }
        }
        val none = play.nominees.filter { n -> tally.none { it.first == n } }.mapNotNull { names[it]?.name }
        if (none.isNotEmpty()) Body("${none.joinToString()}: no votes", 13.sp, Modifier.padding(start = 16.dp), color = Dijo.Mute, maxLines = 1)
    }
}

/** A cheeky line for the footer when someone voted for themselves. */
fun selfVoteLine(play: MostLikelyPlay, names: Map<String, Member>): String? =
    play.nominees.firstOrNull { play.voteOf(it) == it }?.let { id -> names[id]?.name?.let { "$it picked $it. Respect." } }

/** The end of a game of only "most likely" rounds: who got called out most, and each verdict. */
@Composable
fun VerdictsScreen(g: TvGame, summary: MostLikelySummary, onPlayAgain: () -> Unit, onBack: () -> Unit, playAgain: FocusRequester) {
    val look = lookOf(g.game)
    val names = (g.players + g.watchers + g.undecided).associateBy { it.id }
    Column(
        Modifier.fillMaxSize().background(Dijo.Bg).drawBehind {
            drawRect(Brush.radialGradient(listOf(look.color.copy(alpha = 0.14f), Color.Transparent), center = Offset(size.width * 0.2f, size.height * 0.2f), radius = size.width * 0.5f))
        }.padding(horizontal = 42.dp, vertical = 30.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Wordmark(); Spacer(Modifier.width(12.dp)); Body("${g.game.title} · the verdicts", 15.sp, maxLines = 1)
        }
        val top = summary.calledOut.firstOrNull()
        val topVotes = top?.second ?: 0
        val mostCalled = summary.calledOut.filter { it.second == topVotes }.mapNotNull { names[it.first] }
        if (mostCalled.isNotEmpty()) Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(look.color.copy(alpha = 0.10f)).border(2.dp, look.color, RoundedCornerShape(20.dp))
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            mostCalled.take(3).forEach { Box(Modifier.padding(end = 6.dp)) { Avatar(it.character, 58.dp, label = it.name) } }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Eyebrow("Most called out tonight", look.color)
                Display(mostCalled.joinToString(" & ") { it.name }, 32.sp, maxLines = 1)
            }
            Display("$topVotes", 26.sp, maxLines = 1)
            Body(" votes across ${summary.verdicts.size} round${if (summary.verdicts.size == 1) "" else "s"}", 16.sp, maxLines = 1)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            summary.verdicts.take(12).chunked(3).forEach { row ->
                Row(Modifier.weight(1f, fill = false), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    row.forEach { (content, winnerIds) ->
                        val winners = winnerIds.mapNotNull(names::get)
                        Row(
                            Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(Dijo.Surface).border(1.dp, Dijo.Line, RoundedCornerShape(14.dp))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            winners.take(2).forEach { Avatar(it.character, 34.dp, label = it.name) }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Body(content.prompt, 11.sp, maxLines = 1)
                                val who = when (winners.size) { 0 -> "Nobody"; 1 -> winners[0].name; else -> winners.joinToString(" & ") { it.name } + " (tie)" }
                                Display(who, 17.sp, maxLines = 1, weight = FontWeight.ExtraBold)
                            }
                        }
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TvButton("Play again", onPlayAgain, Modifier.focusRequester(playAgain), accent = Dijo.Ink)
            TvButton("Back to games", onBack, primary = false)
            Spacer(Modifier.weight(1f))
            Body("No points: just the room's opinions", 14.sp, color = Dijo.Mute, maxLines = 1)
        }
    }
}
