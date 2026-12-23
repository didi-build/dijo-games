package build.didi.dijo.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.tv.material3.Text
import build.didi.dijo.tv.core.game.block.ChoicePlay
import build.didi.dijo.tv.core.game.block.FibVoteContent
import build.didi.dijo.tv.core.game.block.FibVotePlay
import build.didi.dijo.tv.core.game.block.FillWriteContent
import build.didi.dijo.tv.core.game.block.HivemindContent
import build.didi.dijo.tv.core.game.block.HivemindPlay
import build.didi.dijo.tv.core.game.block.PollContent
import build.didi.dijo.tv.core.game.block.SplitVoteContent
import build.didi.dijo.tv.core.game.block.SplitVotePlay
import build.didi.dijo.tv.core.game.night.Member
import build.didi.dijo.tv.core.game.night.RoundState
import build.didi.dijo.tv.core.game.tv.TvGame
import build.didi.dijo.tv.core.game.tv.TvRound
import build.didi.dijo.tv.ui.sunny.AnswerState
import build.didi.dijo.tv.ui.sunny.AnswerSticker
import build.didi.dijo.tv.ui.sunny.Breakout
import build.didi.dijo.tv.ui.sunny.FaceRow
import build.didi.dijo.tv.ui.sunny.LabelSticker
import build.didi.dijo.tv.ui.sunny.SText
import build.didi.dijo.tv.ui.sunny.SlantBanner
import build.didi.dijo.tv.ui.sunny.Stamp
import build.didi.dijo.tv.ui.sunny.Sunny
import build.didi.dijo.tv.ui.sunny.drop
import build.didi.dijo.tv.ui.sunny.u
import build.didi.dijo.tv.ui.sunny.us

// The other Doot round types on the Breakout screens (D35): polls, Hivemind, Fib Finder's vote,
// Mad Libs and Split the Room. The eight games on the wall don't use them, but a game written in
// Markdown can, so they get the same look as the rest.

fun isSunnyTyping(r: TvRound) = when (r.content) {
    is PollContent, is HivemindContent, is FibVoteContent, is FillWriteContent, is SplitVoteContent -> true
    else -> false
}

@Composable
fun BoxScope.SunnyTypingBody(g: TvGame, r: TvRound, names: Map<String, Member>) {
    val reveal = r.state == RoundState.REVEAL
    when (val c = r.content) {
        is PollContent -> PollRound(c, r, names)
        is HivemindContent -> (r.revealed as? HivemindPlay)?.takeIf { reveal }?.let { HiveResult(c, it, names) } ?: WritingRound(c.prompt, g.players, r)
        is FillWriteContent -> WritingRound(if (c.split) "Finish the dilemma so the room splits 50/50" else "Fill in the blanks: the story stays secret until the vote", g.players, r)
        is FibVoteContent -> (r.revealed as? FibVotePlay)?.takeIf { reveal }?.let { FibResult(it, names) } ?: NotesBoard(c.prompt, r.voteEntries, vs = false)
        is SplitVoteContent -> (r.revealed as? SplitVotePlay)?.takeIf { reveal }?.let { SplitResult(c, it, names) } ?: NotesBoard(c.votePrompt, r.voteEntries, vs = false)
        else -> {}
    }
}

// ---- Poll ----

private val POLL_SPOTS = listOf(Triple(80, 190, -3f), Triple(540, 180, 3f), Triple(100, 370, 2f), Triple(550, 360, -2f))

/** A poll: the options as answer stickers; at the reveal, who picked what and the room's favourite. */
@Composable
private fun BoxScope.PollRound(c: PollContent, r: TvRound, names: Map<String, Member>) {
    val picked = (r.revealed as? ChoicePlay)?.takeIf { r.state == RoundState.REVEAL }?.pickedBy()
    val most = picked?.maxOfOrNull { it.size } ?: 0
    val top = picked?.indices?.filter { picked[it].size == most && most > 0 }.orEmpty()
    SlantBanner(if (picked == null) c.prompt else if (top.isEmpty()) "Nobody picked" else "The room picked ${top.joinToString(" & ") { c.options[it] }}!")
    c.options.forEachIndexed { i, label ->
        val (x, y, tilt) = if (c.options.size <= 4) POLL_SPOTS[i] else Triple(80 + (i % 2) * 460, 170 + (i / 2) * (400 / ((c.options.size + 1) / 2)), if (i % 2 == 0) -2f else 2f)
        val h = if (c.options.size <= 4) 120 else (400 / ((c.options.size + 1) / 2)) - 14
        AnswerSticker(
            i, label,
            state = when { picked == null -> AnswerState.OPEN; i in top -> AnswerState.RIGHT; else -> AnswerState.WRONG },
            voters = picked?.getOrNull(i).orEmpty().mapNotNull(names::get),
            modifier = Modifier.absoluteOffset(x.u, y.u).size(430.u, h.u),
            tilt = tilt,
        )
    }
}

// ---- Hivemind ----

/** The hive's answer big, with everyone who said it; the other answers below. */
@Composable
private fun BoxScope.HiveResult(c: HivemindContent, play: HivemindPlay, names: Map<String, Member>) {
    val clusters = play.clusters()
    val top = clusters.firstOrNull()
    val matched = top != null && top.players.size > 1
    SlantBanner(if (matched) "The hive says “${top!!.label}”!" else "No matches this time")
    Column(Modifier.absoluteOffset(70.u, 165.u).width(820.u), verticalArrangement = Arrangement.spacedBy(12.u)) {
        clusters.take(5).forEachIndexed { k, cl ->
            val shape = RoundedCornerShape(18.u)
            val hit = k == 0 && matched
            Row(
                Modifier.fillMaxWidth().rotate(if (hit) -1f else 0f).drop(Sunny.Ink, shape, 5.u).background(if (hit) Sunny.Lime else Color.White, shape)
                    .border(4.u, Sunny.Ink, shape).padding(horizontal = 18.u, vertical = 8.u),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SText(cl.label, if (hit) 30 else 24, Modifier.weight(1f), display = true, weight = FontWeight.Black)
                FaceRow(cl.players.mapNotNull(names::get), 32, max = 6)
                Spacer(Modifier.width(10.u))
                SText(if (cl.players.size > 1) "+${cl.players.size - 1}" else "0", 28, display = true, weight = FontWeight.Black)
            }
        }
    }
    if (matched) names[top!!.players.first()]?.let { m -> Breakout(960, 300) { Avatar(m.character, 300.u, label = m.name) } }
}

// ---- Fib Finder ----

/** The truth stamped, who found it, and each fake with who it fooled. */
@Composable
private fun BoxScope.FibResult(play: FibVotePlay, names: Map<String, Member>) {
    val voters = play.votersOf()
    val found = play.finders().mapNotNull(names::get)
    SlantBanner("The truth: ${play.content.truth}")
    Column(Modifier.absoluteOffset(70.u, 165.u).width(780.u), verticalArrangement = Arrangement.spacedBy(12.u)) {
        val shape = RoundedCornerShape(18.u)
        Row(
            Modifier.fillMaxWidth().rotate(-1f).drop(Sunny.Ink, shape, 6.u).background(Sunny.Lime, shape).border(5.u, Sunny.Ink, shape).padding(horizontal = 18.u, vertical = 10.u),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SText("✓ ${play.content.truth}", 30, Modifier.weight(1f), display = true, weight = FontWeight.Black)
            if (found.isEmpty()) SText("Nobody found it", 20, weight = FontWeight.ExtraBold) else {
                FaceRow(found, 32, max = 6); Spacer(Modifier.width(10.u)); SText("+${FibVotePlay.TRUTH_POINTS}", 28, display = true, weight = FontWeight.Black)
            }
        }
        play.entries.indices.filter { play.entries[it].author != null }.sortedByDescending { voters[it].size }.take(4).forEach { i ->
            val e = play.entries[i]
            Row(
                Modifier.fillMaxWidth().drop(Sunny.Ink, shape, 4.u).background(Color.White, shape).border(4.u, Sunny.Ink, shape).padding(horizontal = 18.u, vertical = 6.u),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(storyText(e, Sunny.Ink), Modifier.weight(1f), color = Sunny.Ink, fontFamily = Dijo.Display, fontWeight = FontWeight.Black, fontSize = 22.us, maxLines = 1)
                names[e.author ?: ""]?.let { a ->
                    Row(
                        Modifier.padding(horizontal = 10.u).clip(RoundedCornerShape(50)).background(Sunny.Sun).border(2.5.u, Sunny.Ink, RoundedCornerShape(50)).padding(end = 10.u),
                        verticalAlignment = Alignment.CenterVertically,
                    ) { Avatar(a.character, 28.u, label = a.name); Spacer(Modifier.width(4.u)); SText(a.name, 16, weight = FontWeight.Black) }
                }
                if (voters[i].isEmpty()) SText("fooled nobody", 16, color = Sunny.InkMute, weight = FontWeight.Bold) else FaceRow(voters[i].mapNotNull(names::get), 26, max = 5)
            }
        }
    }
    if (found.isNotEmpty()) Stamp("FOUND IT!", Sunny.Ink, Modifier.absoluteOffset(880.u, 300.u).rotate(8f))
}

// ---- Split the Room ----

/** Each dilemma with how the room split, closest to 50/50 first. */
@Composable
private fun BoxScope.SplitResult(c: SplitVoteContent, play: SplitVotePlay, names: Map<String, Member>) {
    val rows = play.entries.indices.sortedByDescending { play.pointsFor(it) }
    SlantBanner("How the room split")
    Column(Modifier.absoluteOffset(70.u, 160.u).width(1000.u), verticalArrangement = Arrangement.spacedBy(12.u)) {
        rows.take(4).forEach { i ->
            val e = play.entries[i]
            val yes = play.yesOf(i).size
            val no = play.noOf(i).size
            val share = if (yes + no == 0) 0.5f else yes / (yes + no).toFloat()
            val shape = RoundedCornerShape(18.u)
            Column(
                Modifier.fillMaxWidth().drop(Sunny.Ink, shape, 4.u).background(Color.White, shape).border(4.u, Sunny.Ink, shape).padding(horizontal = 16.u, vertical = 8.u),
                verticalArrangement = Arrangement.spacedBy(6.u),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(storyText(e, Sunny.Ink), Modifier.weight(1f), color = Sunny.Ink, fontFamily = Dijo.Display, fontWeight = FontWeight.Black, fontSize = 20.us, maxLines = 2)
                    names[e.author ?: ""]?.let { Avatar(it.character, 28.u, label = it.name) }
                    Spacer(Modifier.width(10.u))
                    SText("+${play.pointsFor(i)}", 26, display = true, weight = FontWeight.Black)
                }
                Box(Modifier.fillMaxWidth().size(height = 26.u, width = 1.u).clip(RoundedCornerShape(50)).background(Sunny.Red.copy(alpha = 0.35f)).border(2.5.u, Sunny.Ink, RoundedCornerShape(50))) {
                    Box(Modifier.matchParentSize().drawBehind { drawRect(Sunny.Lime, size = size.copy(width = size.width * share)) })
                    Row(Modifier.matchParentSize().padding(horizontal = 12.u), verticalAlignment = Alignment.CenterVertically) {
                        SText("Yes $yes", 15, weight = FontWeight.Black); Spacer(Modifier.weight(1f)); SText("No $no", 15, weight = FontWeight.Black)
                    }
                }
            }
        }
    }
    if (rows.isEmpty()) LabelSticker("Nobody wrote a dilemma", Modifier.absoluteOffset(200.u, 300.u))
}
