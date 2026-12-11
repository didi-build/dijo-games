package build.didi.dijo.tv.core.game.night

import build.didi.dijo.tv.core.game.LoadedGame
import build.didi.dijo.tv.core.game.block.InputPlay
import build.didi.dijo.tv.core.game.block.RoundPlay
import build.didi.dijo.tv.core.game.block.TakesPrompt
import kotlinx.serialization.json.JsonElement

enum class Role { UNDECIDED, PLAYER, WATCHER }

/** Why someone is watching, so their phone can say it plainly. */
enum class WatchReason { CHOSE, LATE, FULL }

enum class Phase { LOBBY, ROUND, RESULTS }

/** Inside a round: answering, answers closed, answer shown. */
enum class RoundState { OPEN, LOCKED, REVEAL }

/** Why an action was refused. Phones show these; nothing else changes. */
enum class Refusal { NOT_A_MEMBER, NOT_THE_DRIVER, WRONG_PHASE, NOT_A_PLAYER, TOO_FEW_PLAYERS, INVALID_ANSWER, IS_THE_TRUTH, INVALID, TOO_SOON }

sealed interface Outcome {
    data object Ok : Outcome
    data class Refused(val why: Refusal) : Outcome
}

/**
 * One game, from its lobby to its results (D22). Members are identified by their night id.
 * Not thread-safe: the [Night] owner serializes every call.
 */
class Session internal constructor(
    val game: LoadedGame,
    private val isConnected: (String) -> Boolean,
    /** For steps that open by themselves (a vote after writing). */
    private val clock: () -> Long = { 0L },
) {
    private val roles = linkedMapOf<String, Role>()
    private val watchReasons = mutableMapOf<String, WatchReason>()
    /** Players in the order they opted in: the first connected one drives. */
    private val optInOrder = mutableListOf<String>()
    private val totals = linkedMapOf<String, Int>()

    var phase = Phase.LOBBY; private set
    var roundIndex = 0; private set
    var roundState = RoundState.OPEN; private set
    /** When the open round locks by itself (epoch ms), or null when untimed / not open. */
    var deadline: Long? = null; private set
    var play: RoundPlay? = null; private set
    private val revealedPlays = mutableListOf<RoundPlay>()
    /** Prompts the players wrote in an Input round, for the rounds after it (D31). */
    private val playerPrompts = ArrayDeque<String>()
    /** The player's prompt the current round plays with (its later steps too), if any. */
    private var roundPrompt: String? = null
    /** Every round revealed so far, in order (for end-of-game summaries). */
    val revealed: List<RoundPlay> get() = revealedPlays

    val maxPlayers get() = game.players.last
    val minPlayers get() = game.players.first
    /** Players in the order they opted in (so the driver comes first). */
    val players: List<String> get() = optInOrder.filter { roles[it] == Role.PLAYER }
    val watchers: List<String> get() = roles.filterValues { it == Role.WATCHER }.keys.toList()
    val undecided: List<String> get() = roles.filterValues { it == Role.UNDECIDED }.keys.toList()
    val driver: String? get() = optInOrder.firstOrNull { roles[it] == Role.PLAYER && isConnected(it) }
    val roundCount get() = game.rounds.size
    val scores: Map<String, Int> get() = players.associateWith { totals[it] ?: 0 }

    fun roleOf(member: String): Role? = roles[member]
    fun watchReason(member: String): WatchReason? = watchReasons[member]

    /** A member arrives (or is present when the game is picked). */
    internal fun admit(member: String) {
        if (member in roles) return
        if (phase == Phase.LOBBY) {
            if (players.size >= maxPlayers) watch(member, WatchReason.FULL) else roles[member] = Role.UNDECIDED
        } else {
            watch(member, WatchReason.LATE)
        }
    }

    internal fun optIn(member: String, playing: Boolean): Outcome {
        if (member !in roles) return Outcome.Refused(Refusal.NOT_A_MEMBER)
        if (phase != Phase.LOBBY) return Outcome.Refused(Refusal.WRONG_PHASE)
        if (!playing) {
            optInOrder.remove(member)
            watch(member, WatchReason.CHOSE)
            return Outcome.Ok
        }
        if (roles[member] == Role.PLAYER) return Outcome.Ok
        if (players.size >= maxPlayers) {
            watch(member, WatchReason.FULL)
            return Outcome.Ok
        }
        roles[member] = Role.PLAYER
        watchReasons.remove(member)
        optInOrder += member
        if (players.size >= maxPlayers) undecided.forEach { watch(it, WatchReason.FULL) }
        return Outcome.Ok
    }

    internal fun start(by: String, now: Long): Outcome {
        if (by != driver) return Outcome.Refused(Refusal.NOT_THE_DRIVER)
        if (phase != Phase.LOBBY) return Outcome.Refused(Refusal.WRONG_PHASE)
        if (players.size < minPlayers) return Outcome.Refused(Refusal.TOO_FEW_PLAYERS)
        undecided.forEach { watch(it, WatchReason.LATE) }
        players.forEach { totals[it] = 0 }
        openRound(0, now)
        return Outcome.Ok
    }

    internal fun answer(member: String, json: JsonElement): Outcome {
        if (roles[member] != Role.PLAYER) return Outcome.Refused(Refusal.NOT_A_PLAYER)
        if (phase != Phase.ROUND || roundState != RoundState.OPEN) return Outcome.Refused(Refusal.WRONG_PHASE)
        val p = play ?: return Outcome.Refused(Refusal.WRONG_PHASE)
        if (!p.answer(member, json)) return Outcome.Refused(p.whyRefused(json) ?: Refusal.INVALID_ANSWER)
        if (players.filter(isConnected).all(p::hasAnswered)) lock()
        return Outcome.Ok
    }

    /** The driver shows the answer (closing answers first if still open). */
    internal fun reveal(by: String): Outcome {
        if (by != driver) return Outcome.Refused(Refusal.NOT_THE_DRIVER)
        if (phase != Phase.ROUND || roundState == RoundState.REVEAL) return Outcome.Refused(Refusal.WRONG_PHASE)
        lock()
        if (roundState == RoundState.OPEN) return Outcome.Ok // a writing step: closing it opened the vote
        roundState = RoundState.REVEAL
        play?.let(revealedPlays::add)
        play?.points()?.forEach { (who, pts) -> if (who in totals) totals[who] = totals.getValue(who) + pts }
        return Outcome.Ok
    }

    /** The driver moves on: the next round, or the results after the last one. */
    internal fun next(by: String, now: Long): Outcome {
        if (by != driver) return Outcome.Refused(Refusal.NOT_THE_DRIVER)
        if (phase != Phase.ROUND || roundState != RoundState.REVEAL) return Outcome.Refused(Refusal.WRONG_PHASE)
        if (roundIndex + 1 < roundCount) openRound(roundIndex + 1, now) else finish()
        return Outcome.Ok
    }

    /** The driver ends early: straight to the results. */
    internal fun end(by: String): Outcome {
        if (by != driver) return Outcome.Refused(Refusal.NOT_THE_DRIVER)
        if (phase != Phase.ROUND) return Outcome.Refused(Refusal.WRONG_PHASE)
        finish()
        return Outcome.Ok
    }

    /** Time passing: a timed round locks at its deadline. */
    internal fun tick(now: Long) {
        val d = deadline ?: return
        if (phase == Phase.ROUND && roundState == RoundState.OPEN && now >= d) lock()
    }

    /** Someone dropped: if everyone still connected has answered, close the round. */
    internal fun onDisconnect() {
        val p = play ?: return
        if (phase == Phase.ROUND && roundState == RoundState.OPEN && players.filter(isConnected).all(p::hasAnswered)) lock()
    }

    private fun watch(member: String, why: WatchReason) {
        roles[member] = Role.WATCHER
        watchReasons[member] = why
    }

    private fun openRound(index: Int, now: Long) {
        phase = Phase.ROUND
        roundIndex = index
        roundState = RoundState.OPEN
        val authored = game.rounds[index]
        if (!authored.followsPrevious) roundPrompt = if (authored is TakesPrompt) playerPrompts.removeFirstOrNull() else null
        val content = roundPrompt?.let { (authored as? TakesPrompt)?.withPrompt(it) } ?: authored
        play = content.play(players, previous = play.takeIf { content.followsPrevious })
        deadline = content.timerSeconds?.let { now + it * 1000L }
        // A vote nobody can take part in (nothing was written) closes at once.
        if (content.followsPrevious && players.filter(isConnected).all(play!!::hasAnswered)) lock()
    }

    private fun lock() {
        if (roundState != RoundState.OPEN) return
        roundState = RoundState.LOCKED
        deadline = null
        (play as? InputPlay)?.let { playerPrompts.addAll(it.prompts()) }
        // A step with nothing to reveal (writing) goes straight on to the next (its vote).
        if (game.rounds[roundIndex].advancesWhenLocked && roundIndex + 1 < roundCount) openRound(roundIndex + 1, clock())
    }

    private fun finish() {
        phase = Phase.RESULTS
        deadline = null
    }
}
