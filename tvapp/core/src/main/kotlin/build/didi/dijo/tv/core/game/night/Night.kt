package build.didi.dijo.tv.core.game.night

import build.didi.dijo.tv.core.game.LoadedGame
import kotlinx.serialization.json.JsonElement

/** Someone who joined tonight. [id] is their name's key: the same name is the same person. */
data class Member(val id: String, val name: String, val character: Character, val connected: Boolean)

/** A watcher's reaction, shown floating up the TV for a few seconds. */
data class Reaction(val seq: Long, val member: String, val emoji: String, val at: Long)

/**
 * The night (D22): everyone who joined, their characters, the game being played, and recent
 * reactions. All rules live here and in [Session]; callers (the server and the TV) only
 * call these methods, from one thread or under one lock, and read the state back.
 * Time comes from [clock] so the rules are testable without waiting.
 */
class Night(
    private val random: kotlin.random.Random = kotlin.random.Random.Default,
    /** Questions asked on earlier nights (D32); the TV keeps it in a file. */
    private val history: QuestionHistory = MemoryQuestionHistory(),
    private val clock: () -> Long,
) {
    private val members = linkedMapOf<String, Member>()
    /**
     * Phones whose connection closed, and when (D42). A phone whose screen went to sleep drops its
     * connection and reconnects when woken, so it still counts as here for [DROP_GRACE_MS]: the game
     * doesn't close a round without them or move the driving on.
     */
    private val droppedAt = mutableMapOf<String, Long>()
    private val lastReactionAt = mutableMapOf<String, Long>()
    private var reactionSeq = 0L
    private val _reactions = ArrayDeque<Reaction>()

    var session: Session? = null; private set

    /** Bumped on every change, so listeners know to send fresh state. */
    var revision = 0L; private set

    val everyone: List<Member> get() = members.values.toList()
    fun member(id: String): Member? = members[id]
    fun isConnected(id: String) = members[id]?.connected == true

    /** Reactions from the last [REACTION_SHOW_MS], oldest first. */
    val reactions: List<Reaction> get() = clock().let { now -> _reactions.filter { now - it.at < REACTION_SHOW_MS } }

    /**
     * Joins, or rejoins: the same name (any case or spacing) is the same person and gets
     * their role and score back. A rejoin may update the character.
     */
    fun join(rawName: String, character: Character?): Result<Member> {
        val name = cleanName(rawName) ?: return Result.failure(IllegalArgumentException("A name is needed (up to $NAME_MAX characters)."))
        if (character != null && !character.isValid) return Result.failure(IllegalArgumentException("Unknown character."))
        val id = keyOf(name)
        val existing = members[id]
        val member = Member(
            id = id,
            name = existing?.name ?: name,
            character = character ?: existing?.character ?: Character.DEFAULT,
            connected = true,
        )
        members[id] = member
        droppedAt.remove(id)
        session?.admit(id)
        changed()
        return Result.success(member)
    }

    /** [id]'s phone lost its connection: they're still counted as here until [DROP_GRACE_MS] passes without them back. */
    fun disconnect(id: String) {
        if (id !in members) return
        droppedAt.putIfAbsent(id, clock())
    }

    /** True while [id]'s phone is away but within its grace period. */
    fun isAway(id: String) = id in droppedAt

    /** Gone for good (for tonight, until they rejoin): the game carries on without them. */
    private fun drop(id: String) {
        val m = members[id] ?: return
        members[id] = m.copy(connected = false)
        session?.onDisconnect()
        changed()
    }

    /** The TV picks a game: everyone here is asked in-or-watch. Replaces a finished game. */
    fun pickGame(game: LoadedGame): Outcome {
        val current = session
        if (current != null && current.phase != Phase.RESULTS) return Outcome.Refused(Refusal.WRONG_PHASE)
        if (!game.playable) return Outcome.Refused(Refusal.INVALID)
        session = Session(game, ::isConnected, clock, random, history).also { s -> members.values.filter { it.connected }.forEach { s.admit(it.id) } }
        changed()
        return Outcome.Ok
    }

    /** Back to the launcher (the TV's Back button). Always allowed. */
    fun closeGame() {
        if (session == null) return
        session = null
        changed()
    }

    fun optIn(id: String, playing: Boolean) = act { optIn(id, playing) }
    fun start(id: String) = act { start(id, clock()) }
    fun answer(id: String, json: JsonElement) = act { answer(id, json) }
    fun chooseCategories(id: String, chosen: List<String>) = act { chooseCategories(id, chosen) }
    fun reveal(id: String) = act { reveal(id) }
    fun next(id: String) = act { next(id, clock()) }
    fun end(id: String) = act { end(id) }

    /** Watchers react; at most one reaction per member every [REACTION_GAP_MS]. */
    fun react(id: String, emoji: String): Outcome {
        val s = session ?: return Outcome.Refused(Refusal.WRONG_PHASE)
        // Players and watchers both react (D39); someone still deciding, or not in the game, can't.
        if (s.roleOf(id) != Role.WATCHER && s.roleOf(id) != Role.PLAYER) return Outcome.Refused(Refusal.NOT_A_MEMBER)
        if (emoji !in REACTIONS) return Outcome.Refused(Refusal.INVALID)
        val now = clock()
        if (now - (lastReactionAt[id] ?: Long.MIN_VALUE / 2) < REACTION_GAP_MS) return Outcome.Refused(Refusal.TOO_SOON)
        lastReactionAt[id] = now
        _reactions.addLast(Reaction(++reactionSeq, id, emoji, now))
        while (_reactions.size > REACTION_KEEP) _reactions.removeFirst()
        changed()
        return Outcome.Ok
    }

    /** Call regularly (or at the session's deadline): timed rounds lock on their own. */
    fun tick() {
        val now = clock()
        droppedAt.filterValues { now - it >= DROP_GRACE_MS }.keys.toList().forEach { droppedAt.remove(it); drop(it) }
        val s = session ?: return
        if (s.tick(now)) changed()
    }

    private inline fun act(block: Session.() -> Outcome): Outcome {
        val s = session ?: return Outcome.Refused(Refusal.WRONG_PHASE)
        val outcome = s.block()
        if (outcome == Outcome.Ok) changed()
        return outcome
    }

    private fun changed() { revision++ }

    companion object {
        const val NAME_MAX = 16
        const val REACTION_GAP_MS = 700L
        const val REACTION_SHOW_MS = 5_000L
        /** How long a phone may be away (asleep, reconnecting) and still count as here (D42). */
        const val DROP_GRACE_MS = 90_000L
        private const val REACTION_KEEP = 40

        /** Trimmed, inner spaces collapsed, at most [NAME_MAX] characters; null if empty. */
        fun cleanName(raw: String): String? = raw.trim().replace(Regex("""\s+"""), " ").take(NAME_MAX).trim().ifEmpty { null }

        fun keyOf(name: String) = name.lowercase()
    }
}
