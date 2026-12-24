package build.didi.dijo.tv.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import build.didi.dijo.tv.core.game.escape.CodeContent
import build.didi.dijo.tv.core.game.escape.EscapeTrack
import build.didi.dijo.tv.core.game.escape.LockPlay
import build.didi.dijo.tv.core.game.escape.LockStep
import build.didi.dijo.tv.core.game.escape.LockType
import build.didi.dijo.tv.core.game.escape.RoomQuestion
import build.didi.dijo.tv.core.game.escape.RoomQuestionPlay
import build.didi.dijo.tv.core.game.escape.RunContent
import build.didi.dijo.tv.core.game.escape.RunPlay
import build.didi.dijo.tv.core.game.escape.ScrambleContent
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
import build.didi.dijo.tv.ui.sunny.Sunny
import build.didi.dijo.tv.ui.sunny.TimerSticker
import build.didi.dijo.tv.ui.sunny.drop
import build.didi.dijo.tv.ui.sunny.reducedMotion
import build.didi.dijo.tv.ui.sunny.styleOf
import build.didi.dijo.tv.ui.sunny.u

// Trivia Escape (D36): a race out of a haunted house. The players' strip becomes the corridor to the
// exit, on screen all game; a Lock turns the stage red. Design: docs/design/game-screens/escape.html.

/** The stage colour for a step: red while someone faces a Lock. */
internal fun escapeStageColor(r: TvRound?): Color? = if (r?.content is LockStep) Sunny.Red else null

@Composable
internal fun BoxScope.EscapeRound(g: TvGame, r: TvRound, now: Long, names: Map<String, Member>) {
    val track = g.escape ?: return
    when (val c = r.content) {
        is RoomQuestion -> RoomQuestionStep(g, c, r, now, track, names)
        is LockStep -> LockStepScreen(g, c, r, now, track, names)
        is RunContent -> RunStepScreen(g, c, r, now, track, names)
        else -> {}
    }
}

// ---- A room's question ----

@Composable
private fun BoxScope.RoomQuestionStep(g: TvGame, c: RoomQuestion, r: TvRound, now: Long, track: EscapeTrack, names: Map<String, Member>) {
    val done = (r.revealed as? RoomQuestionPlay).takeIf { r.state == RoundState.REVEAL }
    val right = done?.right().orEmpty().toSet()
    val locked = if (done == null) emptyList() else g.players.filter { it.id !in right && it.id !in track.ghosts }
    Haunting()
    SlantBanner(
        if (done == null) c.prompt else "${c.guess.options[c.guess.correct]}! " + when {
            locked.isEmpty() -> "Everyone got through"
            else -> "${namesOf(locked)} ${if (locked.size == 1) "is" else "are"} locked in"
        },
        maxWidth = 690,
    )
    RoomSticker(c.room.name, c.room.index, c.room.of)
    GuessAnswers(c.guess, done != null, done?.pickedBy(), names)
    if (done != null && locked.isNotEmpty()) Breakout(1000, 220, -12f) { Padlock(250, Sunny.Red) }
    else Breakout(1050, 290, 8f) { Door(200, open = false, rattle = done == null) }
    if (r.state == RoundState.OPEN) r.deadline?.let { d -> r.timerSeconds?.let { TimerSticker(d, it, now, styleOf(g.game).color, top = 150) } }
    Corridor(
        g, track, c.room.index,
        marks = g.players.associate { p ->
            p.id to when {
                done != null && p.id in track.revived -> Mark.Back
                done != null && p in locked -> Mark.Locked
                done != null -> track.moves[p.id]?.let { Mark.Move(it) } ?: Mark.None
                p.id in r.answered -> Mark.In
                else -> Mark.Waiting
            }
        },
        hint = when (r.state) {
            RoundState.OPEN -> "Answer on your phone"
            RoundState.LOCKED -> g.driver?.let { "${it.name} reveals it from their phone" }.orEmpty()
            RoundState.REVEAL -> when {
                track.revived.isNotEmpty() -> "${namesOf(track.revived.mapNotNull(names::get))} caught up: back to life!"
                locked.isNotEmpty() -> "${namesOf(locked)}: a Lock is next"
                else -> g.driver?.let { "${it.name} moves on from their phone" }.orEmpty()
            }
        },
    )
}

/** The room's sign, top right: which room this is, of how many. */
@Composable
private fun RoomSticker(name: String, index: Int, of: Int) = Box(
    Modifier.absoluteOffset(940.u, 36.u).rotate(4f).drop(Sunny.Ink, RoundedCornerShape(14.u), 6.u)
        .background(Color.White, RoundedCornerShape(14.u)).border(5.u, Sunny.Ink, RoundedCornerShape(14.u))
        .padding(horizontal = 22.u, vertical = 8.u).testTag("room"),
) {
    Column {
        SText("ROOM ${index + 1} OF $of", 15, color = Sunny.InkSoft, weight = FontWeight.Black)
        SText(name, 34, display = true, weight = FontWeight.Black)
    }
}

// ---- A Lock ----

@Composable
private fun BoxScope.LockStepScreen(g: TvGame, c: LockStep, r: TvRound, now: Long, track: EscapeTrack, names: Map<String, Member>) {
    val lock = r.live as? LockPlay ?: return
    val done = (r.revealed as? LockPlay).takeIf { r.state == RoundState.REVEAL }
    val locked = lock.locked.mapNotNull(names::get)
    val who = namesOf(locked)
    val failed = done?.failed().orEmpty().mapNotNull(names::get)
    val passed = locked.filter { done != null && done.passed(it.id) }
    val action = when (lock.type) { LockType.DOOR -> "pick a door"; LockType.CODE -> "crack the code"; LockType.SCRAMBLE -> "unscramble it" }
    SlantBanner(
        if (done == null) "$who${if (locked.size == 1) "’s" else "’"} Lock: $action"
        else {
            val opener = when (lock.type) {
                LockType.DOOR -> if (failed.isEmpty()) "Safe door!" else "Trapped door!"
                LockType.CODE -> "It’s ${(lock.item as CodeContent).answer}!"
                LockType.SCRAMBLE -> "${(lock.item as ScrambleContent).word}!"
            }
            val ghosts = if (failed.isEmpty()) "" else " ${namesOf(failed)} ${if (failed.size == 1) "is a ghost" else "are ghosts"}"
            val free = if (passed.isEmpty() || failed.isNotEmpty()) "" else " ${namesOf(passed)} broke free"
            "$opener$ghosts$free"
        },
        maxWidth = 900,
    )
    when (lock.type) {
        LockType.DOOR -> DoorLock(lock, done, names)
        LockType.CODE -> CodeLock(lock, done, names)
        LockType.SCRAMBLE -> ScrambleLock(lock, done)
    }
    // The one facing it, big: nervous while it's open, a ghost or cheering after.
    val star = locked.firstOrNull()
    if (star != null && lock.type != LockType.CODE) Breakout(950, 360, if (done == null) -6f else 6f) {
        if (done != null && star in failed) GhostAvatar(star, 230) else Shaking(done == null) { Avatar(star.character, 230.u, label = star.name) }
    }
    if (r.state == RoundState.OPEN) TimerSticker(lock.turnDeadline, lock.turnSeconds, now, Sunny.Red)
    Corridor(
        g, track, c.room.index,
        marks = g.players.associate { p ->
            p.id to when {
                done != null && p in failed -> track.moves[p.id]?.let { Mark.Move(it) } ?: Mark.Ghost
                done != null && p in passed -> Mark.Free
                done != null -> if (p.id in track.revived) Mark.Back else Mark.None
                p in locked -> if (p.id in r.answered) Mark.LockedIn else Mark.Locked
                lock.type == LockType.DOOR -> if (p.id in r.answered) Mark.In else Mark.Waiting
                else -> Mark.None
            }
        },
        hint = when (r.state) {
            RoundState.OPEN -> when (lock.type) {
                LockType.DOOR -> "The others pick the trap"
                LockType.CODE -> "$who ${if (locked.size == 1) "types" else "type"} a number"
                LockType.SCRAMBLE -> "$who ${if (locked.size == 1) "taps" else "tap"} the letters in order"
            }
            RoundState.LOCKED -> g.driver?.let { "${it.name} reveals it from their phone" }.orEmpty()
            RoundState.REVEAL -> if (failed.isNotEmpty()) "Ghosts come back by catching the last one alive" else g.driver?.let { "${it.name} moves on from their phone" }.orEmpty()
        },
    )
}

@Composable
private fun DoorLock(lock: LockPlay, done: LockPlay?, names: Map<String, Member>) {
    val trapped = done?.trapped()
    listOf(Triple(90, 140, -3f), Triple(330, 130, 2f), Triple(570, 140, -2f)).forEachIndexed { i, (x, y, tilt) ->
        Box(Modifier.absoluteOffset(x.u, y.u).rotate(tilt).testTag(if (i == trapped) "door-trapped" else "door")) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Door(170, open = done != null && i != trapped)
                Box(
                    Modifier.absoluteOffset(0.u, (-8).u).size(58.u).clip(CircleShape).background(Color.White).border(5.u, Sunny.Ink, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { SText("${i + 1}", 32, display = true, weight = FontWeight.Black) }
            }
            if (done != null) {
                Box(Modifier.align(Alignment.TopCenter).absoluteOffset(0.u, 60.u)) { FaceRow(lock.locked.filter { done.doorOf(it) == i }.mapNotNull(names::get), 48) }
                if (i == trapped) Stamp("TRAP", Sunny.Red, Modifier.align(Alignment.Center).absoluteOffset(0.u, (-30).u))
            }
        }
    }
    if (done == null) LabelSticker("One door is trapped.\nThe others chose which.", Modifier.absoluteOffset(820.u, 200.u), size = 26)
}

@Composable
private fun CodeLock(lock: LockPlay, done: LockPlay?, names: Map<String, Member>) {
    val code = lock.item as CodeContent
    LabelSticker(
        code.prompt + if (code.within > 0) "\nWithin ${code.within} opens the lock." else "\nIt has to be exact.",
        Modifier.absoluteOffset(70.u, 160.u).widthIn(max = 600.u), size = 32,
    )
    // Who's typing, and at the reveal what each typed against the answer.
    Column(Modifier.absoluteOffset(80.u, 380.u), verticalArrangement = Arrangement.spacedBy(10.u)) {
        lock.locked.mapNotNull(names::get).take(4).forEach { p ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(p.character, 54.u, label = p.name)
                Spacer(Modifier.width(12.u))
                val typed = done?.numberOf(p.id)
                val ok = done?.passed(p.id) == true
                Box(
                    Modifier.clip(RoundedCornerShape(14.u)).background(if (done == null) Sunny.Ink else if (ok) Sunny.Lime else Color.White)
                        .border(4.u, Sunny.Ink, RoundedCornerShape(14.u)).padding(horizontal = 18.u, vertical = 2.u),
                ) {
                    SText(
                        if (done == null) "• • •" else typed?.let { "%,d".format(it) + if (ok) "  ✓" else "  ✗" } ?: "no number",
                        40, display = true, weight = FontWeight.Black, color = if (done == null) Sunny.Sun else Sunny.Ink,
                    )
                }
            }
        }
    }
    Breakout(860, 190) { Vault(340, spin = done == null) }
}

@Composable
private fun ScrambleLock(lock: LockPlay, done: LockPlay?) {
    val word = (lock.item as ScrambleContent)
    val letters = if (done != null) word.word else lock.letters
    val tile = if (letters.length > 6) 92 else 108
    Row(Modifier.absoluteOffset(80.u, 180.u), horizontalArrangement = Arrangement.spacedBy(12.u)) {
        letters.forEachIndexed { i, ch ->
            Box(
                Modifier.rotate(if (done != null) 0f else listOf(-6f, 4f, -3f, 7f, -5f, 3f, -4f, 5f)[i % 8])
                    .absoluteOffset(0.u, (if (done != null) 0 else listOf(0, 12, -6, 8, -10, 4, -4, 6)[i % 8]).u)
                    .size(tile.u, (tile + 10).u).drop(Sunny.Ink, RoundedCornerShape(16.u), 7.u)
                    .background(if (done != null) Sunny.Lime else Sunny.Cream, RoundedCornerShape(16.u)).border(5.u, Sunny.Ink, RoundedCornerShape(16.u)),
                contentAlignment = Alignment.Center,
            ) { SText("$ch", tile * 3 / 4, display = true, weight = FontWeight.Black) }
        }
    }
    LabelSticker("${word.prompt}.\n${word.word.length} letters. ${lock.type.seconds} seconds.", Modifier.absoluteOffset(80.u, 390.u), size = 30)
}

// ---- The Run ----

@Composable
private fun BoxScope.RunStepScreen(g: TvGame, c: RunContent, r: TvRound, now: Long, track: EscapeTrack, names: Map<String, Member>) {
    val done = (r.revealed as? RunPlay).takeIf { r.state == RoundState.REVEAL }
    val out = track.escaped.mapNotNull(names::get)
    SlantBanner(if (done != null && out.isNotEmpty()) "${namesOf(out)} escaped!" else c.prompt, maxWidth = 820)
    // The last stretch of the corridor fills the screen: from the hindmost runner to the door.
    val from = (g.players.minOfOrNull { track.positionOf(it.id) } ?: 0).coerceAtMost(track.exit - 6)
    val span = (track.exit - from).coerceAtLeast(1)
    val hallW = 960
    Box(
        Modifier.absoluteOffset(60.u, 175.u).size(hallW.u, 300.u).clip(RoundedCornerShape(20.u))
            .background(Color.White.copy(alpha = 0.35f)).border(5.u, Sunny.Ink, RoundedCornerShape(20.u)).testTag("run-hall"),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val dash = PathEffect.dashPathEffect(floatArrayOf(size.height / 30f, size.height / 30f))
            for (k in 1 until span) {
                val x = size.width * k / span
                drawLine(Sunny.Ink.copy(alpha = 0.3f), Offset(x, 0f), Offset(x, size.height), strokeWidth = size.width / 300f, pathEffect = dash)
            }
        }
        SText("THE RUN · " + if (from == 0) "from the front door" else "the last stretch", 18, Modifier.padding(start = 14.u, top = 8.u), color = Sunny.InkSoft, weight = FontWeight.Black)
    }
    val lane = (260 / g.players.size.coerceAtLeast(1)).coerceIn(32, 70)
    val face = (lane - 8).coerceAtMost(70)
    g.players.forEachIndexed { i, p ->
        key(p.id) {
            val pos = track.positionOf(p.id)
            val target = 70 + (pos - from).coerceAtLeast(0) * (hallW - 110) / span
            val x by animateFloatAsState(target.toFloat(), tween(900), label = "runner")
            Row(Modifier.absoluteOffset(x.u, (205 + i * lane).u), verticalAlignment = Alignment.CenterVertically) {
                if (p.id in track.ghosts) GhostAvatar(p, face) else Avatar(p.character, face.u, label = p.name)
                Spacer(Modifier.width(6.u))
                NameChip(p.name, (face / 3.5).toInt().coerceIn(14, 20))
                val mark = when {
                    done != null -> done.steps()[p.id]?.let { Mark.Move(it) } ?: Mark.None
                    p.id in r.answered -> Mark.In
                    else -> Mark.Waiting
                }
                MarkChip(mark)
            }
        }
    }
    Breakout(1050, 200) { Door(180, open = true, rattle = false) }
    // The answers, two rows of three; at the reveal the right ones light up.
    c.options.chunked(3).forEachIndexed { row, line ->
        Row(Modifier.absoluteOffset(60.u, (500 + row * 56).u), horizontalArrangement = Arrangement.spacedBy(12.u)) {
            line.forEachIndexed { k, label ->
                val i = row * 3 + k
                val right = i in c.correct
                Box(
                    Modifier.alpha(if (done != null && !right) 0.45f else 1f).clip(RoundedCornerShape(50)).background(if (done != null && right) Sunny.Lime else Color.White)
                        .border(4.u, Sunny.Ink, RoundedCornerShape(50)).padding(horizontal = 18.u, vertical = 4.u)
                        .testTag(if (done != null && right) "run-right" else "run-option"),
                ) { SText(label, 24, weight = FontWeight.Black) }
            }
        }
    }
    if (r.state == RoundState.OPEN) r.deadline?.let { d -> r.timerSeconds?.let { TimerSticker(d, it, now, styleOf(g.game).color) } }
    HintPill(
        when (r.state) {
            RoundState.OPEN -> "Each right tap is a step. A wrong tap is a step back."
            RoundState.LOCKED -> g.driver?.let { "${it.name} reveals it from their phone" }.orEmpty()
            RoundState.REVEAL -> g.driver?.let { "${it.name} moves on from their phone" }.orEmpty()
        },
        Modifier.align(Alignment.BottomEnd).padding(end = 24.u, bottom = 22.u),
    )
}

// ---- The corridor ----

/** What shows over a player in the corridor. */
private sealed interface Mark {
    data object In : Mark
    data object Waiting : Mark
    data object Locked : Mark
    data object LockedIn : Mark
    data object Ghost : Mark
    data object Free : Mark
    data object Back : Mark
    data class Move(val by: Int) : Mark
    data object None : Mark
}

private const val BAND_TOP = 580
private const val X0 = 46

/**
 * The corridor along the bottom (in place of the players' strip): the rooms in a row, three steps
 * each, the exit door at the end, and everyone standing where they've got to. Ghosts float above
 * the floor, see-through in a dashed sheet. The room being played is lit.
 */
@Composable
private fun BoxScope.Corridor(g: TvGame, track: EscapeTrack, room: Int, marks: Map<String, Mark>, hint: String) {
    val rooms = g.game.rooms
    val step = (1036 - X0) / track.exit.coerceAtLeast(1)
    val per = EscapeTrack.STEPS_PER_ROOM
    Box(
        Modifier.align(Alignment.BottomStart).fillMaxWidth().height((720 - BAND_TOP).u).background(Sunny.Cream)
            .drawBehind { drawRect(Sunny.Ink, size = Size(size.width, size.height / 28f)) }.testTag("corridor"),
    ) {
        rooms.forEachIndexed { i, name ->
            Box(
                Modifier.absoluteOffset((X0 + i * per * step).u, 0.u).size((per * step).u, (720 - BAND_TOP).u)
                    .background(if (i == room) Sunny.Sun.copy(alpha = 0.35f) else Color.Transparent)
                    .drawBehind { drawRect(Sunny.Ink.copy(alpha = 0.15f), size = Size(size.width / 70f, size.height)) },
            ) { SText(name.removePrefix("The "), 15, Modifier.padding(start = 8.u, top = 8.u), color = if (i == room) Sunny.Ink else Sunny.InkMute, weight = FontWeight.Black) }
        }
        Canvas(Modifier.absoluteOffset(X0.u, 112.u).size((track.exit * step).u, 4.u)) {
            drawLine(Sunny.Ink.copy(alpha = 0.3f), Offset(0f, size.height / 2), Offset(size.width, size.height / 2), strokeWidth = size.height,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(size.height * 3, size.height * 2)))
        }
        Box(Modifier.absoluteOffset((X0 + track.exit * step + 14).u, 36.u)) { Door(58, open = track.escaped.isNotEmpty()) }
        build.didi.dijo.tv.ui.sunny.WatchQr(modifier = Modifier.align(Alignment.BottomEnd).padding(end = 22.u, bottom = 14.u))
        val spots = corridorSpots(g.players.map { it.id }, track, step)
        g.players.forEach { p ->
            key(p.id) {
                val ghost = p.id in track.ghosts
                val x by animateFloatAsState(spots.getValue(p.id).toFloat(), tween(800), label = "walk")
                Column(
                    Modifier.absoluteOffset(x.u, (if (ghost) -4 else 30).u).width(60.u).testTag("walker"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.height(26.u), contentAlignment = Alignment.Center) { MarkChip((marks[p.id] ?: Mark.None).takeUnless { ghost && it == Mark.Ghost } ?: Mark.None) }
                    if (ghost) GhostAvatar(p, 46) else Avatar(p.character, 50.u, label = p.name)
                    if (!ghost) NameChip(p.name, 13)
                }
            }
        }
    }
    if (hint.isNotEmpty()) HintPill(hint, Modifier.align(Alignment.BottomEnd).padding(end = 24.u, bottom = (720 - BAND_TOP - 22).u))
}

/**
 * Where each player stands in the corridor, in design units: at their step, but never on top of
 * the one before them (the living in one line, the ghosts floating in another), so names stay
 * readable when several share a step. Whoever escaped waits past the door.
 */
private fun corridorSpots(players: List<String>, track: EscapeTrack, step: Int): Map<String, Int> {
    val spots = mutableMapOf<String, Int>()
    val door = X0 + track.exit * step
    track.escaped.forEachIndexed { i, id -> spots[id] = door + 70 + i * 24 }
    for (ghosts in listOf(false, true)) {
        var last = Int.MIN_VALUE
        players.filter { it !in track.escaped && (it in track.ghosts) == ghosts }.sortedBy { track.positionOf(it) }.forEach { id ->
            val x = maxOf(X0 + track.positionOf(id) * step + 4 + if (ghosts) 14 else 0, last + 58)
            spots[id] = x
            last = x
        }
    }
    return spots
}

@Composable
private fun MarkChip(mark: Mark) {
    when (mark) {
        Mark.In -> Box(Modifier.size(24.u).clip(CircleShape).background(Sunny.Lime).border(3.u, Sunny.Ink, CircleShape), contentAlignment = Alignment.Center) {
            SText("✓", 13, weight = FontWeight.Black)
        }
        Mark.Waiting -> SText("•••", 15, color = Sunny.InkMute, weight = FontWeight.Black)
        Mark.Locked -> Pill("locked", Sunny.Red, Color.White)
        Mark.LockedIn -> Pill("✓ locked", Sunny.Red, Color.White)
        Mark.Ghost -> Pill("ghost", Color(0xFFDCD6EC))
        Mark.Free -> Pill("free!", Sunny.Lime)
        Mark.Back -> Pill("back!", Sunny.Lime)
        is Mark.Move -> Pill(if (mark.by > 0) "+${mark.by}" else "−${-mark.by}", if (mark.by > 0) Sunny.Lime else Sunny.Red, if (mark.by > 0) Sunny.Ink else Color.White)
        Mark.None -> {}
    }
}

@Composable
private fun Pill(text: String, fill: Color, ink: Color = Sunny.Ink) = Box(
    Modifier.clip(RoundedCornerShape(50)).background(fill).border(2.5.u, Sunny.Ink, RoundedCornerShape(50)).padding(horizontal = 7.u),
) { SText(text, 13, color = ink, weight = FontWeight.Black) }

@Composable
private fun NameChip(name: String, size: Int) = Box(
    Modifier.clip(RoundedCornerShape(8.u)).background(Color.White).border(2.5.u, Sunny.Ink, RoundedCornerShape(8.u)).padding(horizontal = 6.u),
) { SText(name, size, weight = FontWeight.Black) }

@Composable
private fun HintPill(text: String, modifier: Modifier) = Row(
    modifier.clip(RoundedCornerShape(50)).background(Color.White).border(3.u, Sunny.Ink, RoundedCornerShape(50)).padding(horizontal = 14.u, vertical = 4.u),
    verticalAlignment = Alignment.CenterVertically,
) {
    StrokeIcon(Icons.PHONE, 18.u, Sunny.InkSoft)
    Spacer(Modifier.width(6.u))
    SText(text, 17, color = Sunny.InkSoft, weight = FontWeight.ExtraBold)
}

// ---- The house: ghosts, doors, locks, bats ----

/** A ghost: the character, faded, in a white sheet with a dashed edge, floating gently. */
@Composable
internal fun GhostAvatar(m: Member, size: Int) {
    val still = reducedMotion()
    val t = rememberInfiniteTransition(label = "ghost")
    val f by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1_100), RepeatMode.Reverse), label = "float")
    Box(Modifier.absoluteOffset(0.u, (if (still) 0f else -size * 0.08f * f).u).size(size.u, (size * 5 / 4).u).testTag("ghost")) {
        Canvas(Modifier.fillMaxSize()) {
            val k = this.size.width / 40f
            scale(k, k, pivot = Offset.Zero) {
                val sheet = svgPath("M4 47V20a16 16 0 0 1 32 0v27l-5-4-5 4-6-4-6 4-5-4z")
                drawPath(sheet, Color.White.copy(alpha = 0.85f))
                drawPath(sheet, Sunny.Ink, style = Stroke(2.2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 3f))))
            }
        }
        Avatar(m.character, (size * 3 / 5).u, Modifier.absoluteOffset((size / 5).u, (size * 3 / 20).u).alpha(0.55f), label = m.name)
    }
}

/** A gentle nervous shake. */
@Composable
private fun Shaking(on: Boolean, content: @Composable () -> Unit) {
    val still = reducedMotion() || !on
    val t = rememberInfiniteTransition(label = "shake")
    val f by t.animateFloat(-1f, 1f, infiniteRepeatable(tween(260), RepeatMode.Reverse), label = "shake")
    Box(Modifier.absoluteOffset((if (still) 0f else 4f * f).u, 0.u)) { content() }
}

/** A door with a green EXIT sign: shut (orange panels) or open (dark). A shut one can rattle. */
@Composable
private fun Door(width: Int, open: Boolean, rattle: Boolean = false) {
    val still = reducedMotion() || !rattle
    val t = rememberInfiniteTransition(label = "door")
    val f by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1_600)), label = "rattle")
    val wobble = if (still || f < 0.7f) 0f else kotlin.math.sin(f * 60f) * 3f
    Box(Modifier.size(width.u, (width * 190 / 120).u).rotate(wobble)) {
        Canvas(Modifier.fillMaxSize()) {
            val k = size.width / 120f
            scale(k, k, pivot = Offset.Zero) { drawDoor(open) }
        }
        SText("EXIT", width / 9, Modifier.align(Alignment.TopCenter).padding(top = (width / 60).u), color = Color.White, weight = FontWeight.Black)
    }
}

private fun DrawScope.drawDoor(open: Boolean) {
    fun box(x: Float, y: Float, w: Float, h: Float, fill: Color, edge: Float = 5f, r: Float = 5f) {
        val p = androidx.compose.ui.graphics.Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(x, y, x + w, y + h, r, r)) }
        drawPath(p, fill)
        drawPath(p, Sunny.Ink, style = Stroke(edge))
    }
    box(6f, 20f, 108f, 168f, Sunny.Cream)
    box(18f, 32f, 84f, 156f, if (open) Sunny.Ink else Color(0xFFFFB86B), r = 3f)
    if (!open) {
        box(30f, 46f, 60f, 44f, Color.Transparent, 4f, 4f)
        box(30f, 104f, 60f, 64f, Color.Transparent, 4f, 4f)
        drawCircle(Sunny.Sun, 6f, Offset(88f, 112f))
        drawCircle(Sunny.Ink, 6f, Offset(88f, 112f), style = Stroke(3f))
    }
    box(30f, 2f, 60f, 22f, Color(0xFF3FCB6B), 4f, 4f)
}

/** A padlock in [color]. */
@Composable
private fun Padlock(width: Int, color: Color) = Canvas(Modifier.size(width.u, (width * 6 / 5).u)) {
    val k = size.width / 100f
    scale(k, k, pivot = Offset.Zero) {
        val shackle = svgPath("M26 54V36a24 24 0 0 1 48 0v18")
        drawPath(shackle, Sunny.Ink, style = Stroke(10f, cap = StrokeCap.Round))
        drawPath(shackle, Color(0xFFC9C3D9), style = Stroke(4f, cap = StrokeCap.Round))
        val body = androidx.compose.ui.graphics.Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(10f, 52f, 90f, 114f, 12f, 12f)) }
        drawPath(body, color)
        drawPath(body, Sunny.Ink, style = Stroke(5f))
        drawCircle(Sunny.Ink, 8f, Offset(50f, 78f))
        drawLine(Sunny.Ink, Offset(50f, 82f), Offset(50f, 96f), strokeWidth = 7f, cap = StrokeCap.Round)
    }
}

/** A safe's dial, turning back and forth while someone types the code. */
@Composable
private fun Vault(width: Int, spin: Boolean) {
    val still = reducedMotion() || !spin
    val t = rememberInfiniteTransition(label = "vault")
    val turn by t.animateFloat(0f, 200f, infiniteRepeatable(tween(3_000), RepeatMode.Reverse), label = "turn")
    Canvas(Modifier.size(width.u)) {
        val k = size.width / 100f
        scale(k, k, pivot = Offset.Zero) {
            val c = Offset(50f, 50f)
            drawCircle(Color(0xFFC9C3D9), 47f, c); drawCircle(Sunny.Ink, 47f, c, style = Stroke(4f))
            drawCircle(Color.White, 42f, c); drawCircle(Sunny.Ink, 42f, c, style = Stroke(3f))
            rotate(if (still) 0f else turn, c) {
                for (i in 0 until 40) {
                    val a = Math.toRadians(i * 9.0)
                    val inner = if (i % 5 == 0) 31f else 34f
                    drawLine(Sunny.Ink, Offset(50f + 40f * kotlin.math.sin(a).toFloat(), 50f - 40f * kotlin.math.cos(a).toFloat()),
                        Offset(50f + inner * kotlin.math.sin(a).toFloat(), 50f - inner * kotlin.math.cos(a).toFloat()), strokeWidth = if (i % 5 == 0) 3f else 2f)
                }
                drawCircle(Sunny.Sun, 20f, c); drawCircle(Sunny.Ink, 20f, c, style = Stroke(4f))
                drawLine(Sunny.Red, Offset(50f, 30f), Offset(50f, 20f), strokeWidth = 5f, cap = StrokeCap.Round)
            }
            drawCircle(Sunny.Ink, 5f, c)
        }
    }
}

/** A cobweb in the top-right corner and two bats flapping about: the house is haunted. */
@Composable
private fun BoxScope.Haunting() {
    Canvas(Modifier.align(Alignment.TopEnd).size(170.u)) {
        val k = size.width / 100f
        scale(k, k, pivot = Offset.Zero) {
            val ink = Sunny.Ink.copy(alpha = 0.45f)
            listOf(Offset(0f, 100f), Offset(30f, 100f), Offset(0f, 30f), Offset(65f, 100f), Offset(0f, 65f)).forEach { drawLine(ink, Offset(100f, 0f), it, strokeWidth = 1.6f) }
            listOf("M80 0Q82 18 100 20", "M58 0Q62 38 100 42", "M36 0Q42 58 100 64", "M14 0Q22 78 100 86").forEach { drawPath(svgPath(it), ink, style = Stroke(1.6f)) }
        }
    }
    Bat(800, 120, 60, 0)
    Bat(900, 540, 42, 600)
}

@Composable
private fun Bat(x: Int, y: Int, width: Int, delay: Int) {
    val still = reducedMotion()
    val t = rememberInfiniteTransition(label = "bat")
    val f by t.animateFloat(0f, 1f, infiniteRepeatable(tween(900, delayMillis = delay), RepeatMode.Reverse), label = "flap")
    Canvas(Modifier.absoluteOffset((x + if (still) 0f else 30f * f).u, (y - if (still) 0f else 16f * f).u).size(width.u, (width / 2).u)) {
        val k = size.width / 60f
        scale(k, k * (if (still) 1f else 1f - 0.3f * f), pivot = Offset(0f, size.height / 2 / k * k)) {
            drawPath(svgPath("M30 12c-3-6-8-8-13-6 2 2 2 5 0 7-3-3-9-3-14 0 5 1 8 5 9 9 3-3 8-4 12-2 2-2 4-3 6-3s4 1 6 3c4-2 9-1 12 2 1-4 4-8 9-9-5-3-11-3-14 0-2-2-2-5 0-7-5-2-10 0-13 6z"), Sunny.Ink)
            drawCircle(Sunny.Sun, 1.4f, Offset(27f, 13f)); drawCircle(Sunny.Sun, 1.4f, Offset(33f, 13f))
        }
    }
}

/** "Ama", "Ama & Leo", "Ama, Kwesi & Leo". */
internal fun namesOf(people: List<Member>): String = when (people.size) {
    0 -> ""
    1 -> people[0].name
    else -> people.dropLast(1).joinToString(", ") { it.name } + " & " + people.last().name
}
