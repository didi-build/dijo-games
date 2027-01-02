package build.didi.dijo.tv.core.game.tv

import build.didi.dijo.tv.core.game.block.ImposterStealPlay
import build.didi.dijo.tv.core.game.escape.LockPlay
import build.didi.dijo.tv.core.game.escape.RoomQuestionPlay
import build.didi.dijo.tv.core.game.night.Phase
import build.didi.dijo.tv.core.game.night.RoundState

/** A sound the TV plays as a game moves (D38). */
enum class GameCue {
    /** The game starts: a big whoosh. */
    START,
    /** A new round or step slides in: a whoosh. */
    ROUND_IN,
    /** Someone's answer is in: a pop. */
    ANSWER_IN,
    /** The answer is shown: a ding. */
    REVEAL,
    /** Something bad for someone: caught, locked in, a ghost. A buzz. */
    BUSTED,
    /** A watcher's reaction floats up: a high pop. */
    REACTION,
    /** The final results drop in: a sparkle. */
    WINNER,
    /** A timer's last seconds (5, 4, 3, 2 left): a short beep (D43). */
    COUNTDOWN,
    /** A timer's last second: a higher beep. */
    COUNTDOWN_LAST,
}

/** Beeps start this many seconds before a timer ends (D43). */
const val COUNTDOWN_FROM = 5

/**
 * The beep, if any, for the clock moving from [before] to [now] against [deadline] (ms): one as each
 * whole second from [COUNTDOWN_FROM] down is reached, the last one higher. Nothing for a jump of
 * more than a second (the TV caught up after a pause) or past the end.
 */
fun countdownCue(deadline: Long?, before: Long, now: Long): GameCue? {
    if (deadline == null || now <= before || now - before > 1_000 || now >= deadline) return null
    val left = ((deadline - now + 999) / 1000).toInt() // whole seconds left, as the timer shows
    val leftBefore = ((deadline - before + 999) / 1000).toInt()
    if (left == leftBefore || left > COUNTDOWN_FROM) return null
    return if (left == 1) GameCue.COUNTDOWN_LAST else GameCue.COUNTDOWN
}

/**
 * The sounds for the TV going from [before] to [after]: worked out from the two snapshots alone, so
 * the same change always sounds the same, and nothing plays twice for one change.
 */
fun cuesBetween(before: TvState, after: TvState): List<GameCue> {
    val cues = mutableListOf<GameCue>()
    if (after.reactions.any { r -> before.reactions.none { it.seq == r.seq } }) cues += GameCue.REACTION
    val a = after.game ?: return cues
    val b = before.game?.takeIf { it.game.id == a.game.id }
    when {
        a.phase == Phase.RESULTS && b?.phase != Phase.RESULTS -> cues += GameCue.WINNER
        a.phase == Phase.ROUND && b?.phase != Phase.ROUND -> cues += GameCue.START
        a.phase == Phase.ROUND -> {
            val ra = a.round ?: return cues
            val rb = b?.round
            val newStep = rb == null || rb.live !== ra.live
            when {
                newStep && ra.live is ImposterStealPlay && (ra.live as ImposterStealPlay).caught -> cues += GameCue.BUSTED
                newStep -> cues += GameCue.ROUND_IN
                ra.state == RoundState.REVEAL && rb.state != RoundState.REVEAL -> cues += if (bad(a, ra)) GameCue.BUSTED else GameCue.REVEAL
                ra.state == RoundState.OPEN && ra.answered.size > rb.answered.size -> cues += GameCue.ANSWER_IN
            }
        }
    }
    return cues
}

/** A reveal that's bad news for someone: a Trivia Escape question that locks anyone in, a failed Lock. */
private fun bad(g: TvGame, r: TvRound): Boolean = when (val p = r.revealed) {
    is LockPlay -> p.failed().isNotEmpty()
    is RoomQuestionPlay -> {
        val right = p.right().toSet()
        val ghosts = g.escape?.ghosts.orEmpty()
        g.players.any { it.id !in right && it.id !in ghosts }
    }
    else -> false
}
