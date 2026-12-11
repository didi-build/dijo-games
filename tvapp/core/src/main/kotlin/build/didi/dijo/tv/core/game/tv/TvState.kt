package build.didi.dijo.tv.core.game.tv

import build.didi.dijo.tv.core.game.LoadedGame
import build.didi.dijo.tv.core.game.block.MostLikelySummary
import build.didi.dijo.tv.core.game.block.Entry
import build.didi.dijo.tv.core.game.block.FibVotePlay
import build.didi.dijo.tv.core.game.block.QuipVotePlay
import build.didi.dijo.tv.core.game.block.SplitVotePlay
import build.didi.dijo.tv.core.game.block.RoundContent
import build.didi.dijo.tv.core.game.block.RoundPlay
import build.didi.dijo.tv.core.game.night.Member
import build.didi.dijo.tv.core.game.night.Night
import build.didi.dijo.tv.core.game.night.Phase
import build.didi.dijo.tv.core.game.night.Reaction
import build.didi.dijo.tv.core.game.night.RoundState
import build.didi.dijo.tv.core.game.night.Session
import build.didi.dijo.tv.core.game.night.WatchReason

/**
 * What the TV draws, as one immutable snapshot taken under the hub's lock. Like the phones'
 * view, it only exposes who picked what once a round is revealed: the TV is in front of
 * everyone.
 */
data class TvState(
    val here: List<Member>,
    val reactions: List<Reaction>,
    val game: TvGame?,
) {
    companion object {
        val EMPTY = TvState(emptyList(), emptyList(), null)

        fun of(night: Night): TvState = TvState(
            here = night.everyone,
            reactions = night.reactions,
            game = night.session?.let { s -> game(night, s) },
        )

        private fun game(night: Night, s: Session): TvGame {
            fun members(ids: List<String>) = ids.mapNotNull(night::member)
            val play = s.play
            return TvGame(
                game = s.game,
                phase = s.phase,
                players = members(s.players),
                watchers = members(s.watchers),
                undecided = members(s.undecided),
                driver = s.driver?.let(night::member),
                watchReasons = s.watchers.associateWith { s.watchReason(it) ?: WatchReason.CHOSE },
                round = if (s.phase == Phase.ROUND && play != null) TvRound(
                    index = s.roundNumber(s.roundIndex) - 1,
                    count = s.roundTotal,
                    state = s.roundState,
                    // A timer inside the round (a hot-seat turn, one clue) shows in place of the round's.
                    deadline = play.turnDeadline ?: s.deadline,
                    timerSeconds = play.turnSeconds ?: play.content.timerSeconds,
                    content = play.content,
                    answered = s.players.filter(play::hasAnswered).toSet(),
                    revealed = play.takeIf { s.roundState == RoundState.REVEAL },
                    live = play,
                    voteEntries = when (play) {
                        is QuipVotePlay -> play.entries
                        is FibVotePlay -> play.entries
                        is SplitVotePlay -> play.entries
                        else -> emptyList()
                    }.map { it.copy(author = null) }, // authors stay secret until the reveal
                ) else null,
                standings = s.scores.mapNotNull { (id, pts) -> night.member(id)?.let { it to pts } }
                    .sortedWith(compareByDescending<Pair<Member, Int>> { it.second }.thenBy { it.first.name.lowercase() }),
                mostLikely = if (s.phase == Phase.RESULTS) MostLikelySummary.of(s.revealed) else null,
                rounds = s.rounds,
                categories = s.game.categories.takeIf { s.game.pick != null }.orEmpty(),
                chosen = s.categories,
            )
        }
    }
}

data class TvGame(
    val game: LoadedGame,
    val phase: Phase,
    val players: List<Member>,
    val watchers: List<Member>,
    val undecided: List<Member>,
    val driver: Member?,
    val watchReasons: Map<String, WatchReason>,
    val round: TvRound?,
    /** Players by score, best first (ties by name). */
    val standings: List<Pair<Member, Int>>,
    /** At the results of a game with "most likely" rounds: its verdicts (ids resolve via players). */
    val mostLikely: MostLikelySummary? = null,
    /** The rounds this game plays (picked at the start, for a game that picks; D32). */
    val rounds: List<RoundContent> = game.rounds,
    /** A picking game's categories (empty for others), and the ones the driver has chosen. */
    val categories: List<String> = emptyList(),
    val chosen: Set<String> = emptySet(),
)

data class TvRound(
    val index: Int,
    val count: Int,
    val state: RoundState,
    val deadline: Long?,
    /** The full length of [deadline]'s timer, in seconds. */
    val timerSeconds: Int?,
    val content: RoundContent,
    /** Who has answered (never what). */
    val answered: Set<String>,
    /** The round's play once revealed (answer key, picks, points); null until then. */
    val revealed: RoundPlay?,
    /** A vote on what the room wrote: the answers up for it, authors removed. */
    val voteEntries: List<Entry> = emptyList(),
    /**
     * The round as it's being played, for turn-taking rounds whose public progress the TV shows
     * (whose go it is, the clues so far). The TV is in front of everyone: screens may show only
     * what [RoundPlay.questionView] would, never a word, a target or an imposter before the reveal.
     */
    val live: RoundPlay? = null,
)
