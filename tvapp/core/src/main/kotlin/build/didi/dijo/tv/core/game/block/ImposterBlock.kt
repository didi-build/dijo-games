package build.didi.dijo.tv.core.game.block

import build.didi.dijo.tv.core.game.md.RawRound
import build.didi.dijo.tv.core.game.night.Refusal
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * Imposter (ours, `## imposter`, D31, D41). One `## imposter` round is one case: a random imposter
 * gets a hint (a close-but-wrong word) instead of the word. Everyone writes a clue at the same time,
 * against one timer, for [ImposterContent.turns] rounds; the clues appear together when the round
 * closes, then the room talks it over. Then everyone votes. If the imposter is caught they get one
 * guess at the word to steal the case.
 *
 * Steps: a clue step per round, the vote, then the steal (which ends the case). Each step is
 * handed the case's [ImposterCase] and everything said so far.
 */
object ImposterBlock : Block {
    override val kind = "imposter"
    override val fields = listOf(
        Field("category", "Category", "Shown to everyone, e.g. Food.", FieldType.TEXT, "Food"),
        Field("word", "Secret word", "Everyone but the imposter sees it, e.g. Turkey.", FieldType.TEXT),
        Field("hint", "Imposter's hint", "A close-but-wrong word, shown to the imposter in round 1 only, e.g. Chicken.", FieldType.TEXT),
        Field("turns", "Clue rounds", "How many times everyone writes a clue before the vote (1 to 5).", FieldType.NUMBER, "2"),
        Field("timer", "Time to write", "Seconds everyone has to write their clue, all at once.", FieldType.SECONDS, "90"),
        Field("votetimer", "Time to vote", "Seconds to vote. Turn off for an untimed vote.", FieldType.SECONDS, "45"),
        Field("guesstimer", "Time to steal", "Seconds a caught imposter has to guess the word.", FieldType.SECONDS, "20"),
    )

    override fun content(round: RawRound, warnings: MutableList<String>) = ImposterClueContent(case(round), 1)

    private fun case(round: RawRound) = ImposterContent(
        category = round.fields["category"]?.trim()?.ifEmpty { null } ?: "Anything",
        word = round.fields["word"]?.trim().orEmpty(),
        hint = round.fields["hint"]?.trim().orEmpty(),
        turns = lengthOf(round.fields["turns"], 2, 5),
        clueSeconds = timerOf(round.fields["timer"], 90) ?: 90,
    )

    /** Empty (can't be played) without a word. */
    override fun contents(round: RawRound, warnings: MutableList<String>): List<RoundContent> {
        val c = case(round)
        if (c.word.isEmpty()) {
            warnings += "An ## imposter round needs a word:."
            return emptyList()
        }
        return (1..c.turns).map { ImposterClueContent(c, it) } +
            ImposterVoteContent(c, timerOf(round.fields["votetimer"], 45)) +
            ImposterStealContent(c, timerOf(round.fields["guesstimer"], 20))
    }

    const val CLUE_MAX = 30
    const val STEAL_POINTS = 2
}

/** One case, as authored. [word] never reaches the TV or the imposter's phone before the reveal. */
data class ImposterContent(val category: String, val word: String, val hint: String, val turns: Int, val clueSeconds: Int)

/** Who is the imposter in this playing of a case, and the order players are shown in. */
class ImposterCase(val imposter: String?, val order: List<String>) {
    /** Each player's clues so far, one per round (null: they wrote nothing in time). */
    // Swapped whole, never changed in place: the TV reads it on its own thread.
    @Volatile var clues: Map<String, List<String?>> = emptyMap(); internal set

    companion object {
        /** A random imposter; players are shown starting from someone else, then in opt-in order. */
        fun pick(players: List<String>, random: kotlin.random.Random): ImposterCase {
            if (players.isEmpty()) return ImposterCase(null, emptyList())
            val imposter = players[random.nextInt(players.size)]
            val starters = players.indices.filter { players[it] != imposter || players.size == 1 }
            val start = starters[random.nextInt(starters.size)]
            return ImposterCase(imposter, players.drop(start) + players.take(start))
        }
    }
}

private fun JsonObjectBuilder.cluesJson(case: ImposterCase) = putJsonObject("clues") {
    case.clues.forEach { (who, said) -> put(who, JsonArray(said.map { it?.let(::JsonPrimitive) ?: JsonNull })) }
}

/** What a phone may know about the case: the word for those who have it, the hint for the imposter in round 1. */
private fun JsonObjectBuilder.secretFor(c: ImposterContent, case: ImposterCase, member: String?, isPlayer: Boolean, turn: Int) {
    if (!isPlayer || member == null || member !in case.order) return
    if (member == case.imposter) {
        put("imposter", true)
        if (turn == 1 && c.hint.isNotEmpty()) put("hint", c.hint)
    } else {
        put("word", c.word)
    }
}

/**
 * One round of clues: everyone writes at once against the round's timer. Clues stay hidden (the TV
 * only shows who has sent one) until the round closes; then they all appear and the room talks.
 */
data class ImposterClueContent(val case: ImposterContent, val turn: Int) : RoundContent {
    override val kind get() = if (turn == 1) ImposterBlock.kind else "impclue"
    override val prompt get() = case.category
    override val timerSeconds: Int get() = case.clueSeconds
    override val followsPrevious get() = turn > 1
    override val revealsWhenLocked get() = true
    /** Remembered by its word, so a game with `rounds:` doesn't deal the same words every night. */
    override val memoryKey get() = case.category + "|" + case.word
    override fun play(players: List<String>, previous: RoundPlay?) = play(PlayContext(players, previous))
    override fun play(context: PlayContext): ImposterCluePlay {
        val imposterCase = (context.previous as? ImposterCluePlay)?.imposterCase ?: ImposterCase.pick(context.players, context.random)
        return ImposterCluePlay(this, imposterCase)
    }
}

/**
 * An answer is `{"text": "..."}`: your clue, sent (and replaced if you send again). While typing,
 * phones also send `{"draft": "..."}`: not an answer, but what counts as your clue if time runs
 * out before you send one.
 */
class ImposterCluePlay internal constructor(
    override val content: ImposterClueContent,
    val imposterCase: ImposterCase,
) : RoundPlay {
    private val sent = LinkedHashMap<String, String>()
    private val drafts = HashMap<String, String>()
    private var isClosed = false

    /** Why the last answer was refused (it depends on who sent it, which [whyRefused] isn't told). */
    private var refusal: Refusal? = null

    /** Who has sent their clue this round. */
    val done: Set<String> get() = sent.keys.toSet()

    override fun answer(player: String, json: JsonElement): Boolean {
        refusal = null
        if (player !in imposterCase.order || isClosed) return false
        val draft = ((json as? JsonObject)?.get("draft") as? JsonPrimitive)?.takeIf { it.isString }
        if (draft != null) {
            drafts[player] = draft.content.trim().take(ImposterBlock.CLUE_MAX)
            return true
        }
        val text = textOf(json, ImposterBlock.CLUE_MAX) ?: return false
        // Never refused for the imposter: that would tell them the word.
        if (player != imposterCase.imposter && givesItAway(text)) { refusal = Refusal.GIVES_IT_AWAY; return false }
        sent[player] = text
        return true
    }

    override fun whyRefused(json: JsonElement): Refusal? = refusal

    /** A clue may not be the word, or contain it. */
    private fun givesItAway(text: String): Boolean {
        val word = matchKey(content.case.word)
        return word.isNotEmpty() && (" ${matchKey(text)} ").contains(" $word ")
    }

    /** The round is over: each player's clue is what they sent, else what they'd typed (if it keeps the word secret). */
    override fun closed() {
        if (isClosed) return
        isClosed = true
        val said = imposterCase.order.associateWith { who ->
            sent[who] ?: drafts[who]?.takeIf { it.isNotEmpty() && (who == imposterCase.imposter || !givesItAway(it)) }
        }
        imposterCase.clues = imposterCase.order.associateWith { who -> imposterCase.clues[who].orEmpty() + said[who] }
    }

    override fun hasAnswered(player: String) = player !in imposterCase.order || player in sent
    override fun points(): Map<String, Int> = emptyMap()

    override fun questionView(): JsonObject = view(null, false)
    override fun questionViewFor(member: String?, isPlayer: Boolean) = view(member, isPlayer)

    private fun view(member: String?, isPlayer: Boolean) = buildJsonObject {
        put("kind", "impclue")
        put("category", content.case.category)
        put("turn", content.turn)
        put("turns", content.case.turns)
        put("order", JsonArray(imposterCase.order.map(::JsonPrimitive)))
        put("done", JsonArray(imposterCase.order.filter { it in sent }.map(::JsonPrimitive)))
        put("maxLength", ImposterBlock.CLUE_MAX)
        cluesJson(imposterCase) // earlier rounds only: this round's appear when it closes
        secretFor(content.case, imposterCase, member, isPlayer, content.turn)
    }

    override fun ownAnswerView(player: String): JsonElement? = sent[player]?.let { buildJsonObject { put("text", it) } }

    /** Talk time: everything said so far (nothing secret). */
    override fun revealView(): JsonObject = buildJsonObject {
        put("kind", "impclue")
        put("turn", content.turn)
        put("turns", content.case.turns)
        cluesJson(imposterCase)
    }
}

/** The vote: who's the imposter? Not yourself. */
data class ImposterVoteContent(val case: ImposterContent, override val timerSeconds: Int?) : RoundContent {
    override val kind = "impvote"
    override val prompt get() = case.category
    override val followsPrevious get() = true
    override val advancesWhenLocked get() = true
    override fun play(players: List<String>, previous: RoundPlay?): ImposterVotePlay {
        val p = previous as? ImposterCluePlay
        return ImposterVotePlay(this, p?.imposterCase ?: ImposterCase(null, players))
    }
}

/** An answer is `{"choice": "<player id>"}`, anyone in the case but yourself. */
class ImposterVotePlay internal constructor(override val content: ImposterVoteContent, val imposterCase: ImposterCase) : RoundPlay {
    private val votes = linkedMapOf<String, String>()
    val allVotes: Map<String, String> get() = votes

    override fun answer(player: String, json: JsonElement): Boolean {
        val raw = (json as? JsonObject)?.get("choice") as? JsonPrimitive ?: return false
        val choice = raw.takeIf { it.isString }?.contentOrNull ?: return false
        if (choice !in imposterCase.order || choice == player) return false
        votes[player] = choice
        return true
    }

    override fun hasAnswered(player: String) = player in votes || player !in imposterCase.order
    override fun points(): Map<String, Int> = emptyMap()

    override fun questionView(): JsonObject = view(null, false)
    override fun questionViewFor(member: String?, isPlayer: Boolean) = view(member, isPlayer)

    private fun view(member: String?, isPlayer: Boolean) = buildJsonObject {
        put("kind", "impvote")
        put("category", content.case.category)
        put("options", JsonArray(imposterCase.order.map(::JsonPrimitive)))
        cluesJson(imposterCase)
        secretFor(content.case, imposterCase, member, isPlayer, turn = 0)
    }

    override fun ownAnswerView(player: String): JsonElement? = votes[player]?.let { buildJsonObject { put("choice", it) } }
    override fun revealView(): JsonObject = buildJsonObject { put("kind", "impvote") }
}

/** The end of a case: if caught, the imposter's one guess; then the reveal and the points. */
data class ImposterStealContent(val case: ImposterContent, override val timerSeconds: Int?) : RoundContent {
    override val kind = "impsteal"
    override val prompt get() = case.category
    override val followsPrevious get() = true
    override fun play(players: List<String>, previous: RoundPlay?): ImposterStealPlay {
        val p = previous as? ImposterVotePlay
        return ImposterStealPlay(this, p?.imposterCase ?: ImposterCase(null, players), p?.allVotes.orEmpty())
    }
}

/** An answer (from a caught imposter only) is `{"text": "..."}`: one guess at the word. */
class ImposterStealPlay internal constructor(
    override val content: ImposterStealContent,
    val imposterCase: ImposterCase,
    val votes: Map<String, String>,
) : RoundPlay {
    val imposter: String? get() = imposterCase.imposter

    /** Everyone who got a vote, most first, with who voted for them. */
    fun tally(): List<Pair<String, List<String>>> = imposterCase.order
        .map { p -> p to votes.filterValues { it == p }.keys.toList() }
        .filter { it.second.isNotEmpty() }
        .sortedByDescending { it.second.size }

    /** Caught: the imposter got the most votes (a tie at the top counts). */
    val caught: Boolean = run {
        val t = tally()
        val top = t.firstOrNull()?.second?.size ?: 0
        top > 0 && t.any { it.first == imposter && it.second.size == top }
    }

    var guess: String? = null; private set
    val stolen: Boolean get() = guess?.let { matchKey(it) == matchKey(content.case.word) } == true

    /** Who voted for the imposter. */
    val catchers: List<String> get() = votes.filterValues { it == imposter }.keys.toList()

    /** Players who voted for someone else (the imposter's own vote doesn't count). */
    val fooled: List<String> get() = votes.filter { (who, whom) -> who != imposter && whom != imposter }.keys.toList()

    override fun answer(player: String, json: JsonElement): Boolean {
        if (!caught || player != imposter || guess != null) return false
        guess = textOf(json, 40) ?: return false
        return true
    }

    override fun hasAnswered(player: String) = !caught || guess != null || player != imposter

    override fun points(): Map<String, Int> {
        val imp = imposter ?: return emptyMap()
        return when {
            !caught -> mapOf(imp to 1 + fooled.size)
            stolen -> mapOf(imp to ImposterBlock.STEAL_POINTS)
            else -> catchers.associateWith { 1 }
        }
    }

    override fun questionView(): JsonObject = buildJsonObject {
        put("kind", "impsteal")
        put("category", content.case.category)
        put("caught", caught)
        // Only a caught imposter is named before the reveal: they're the one guessing.
        if (caught) {
            put("imposter", imposter)
            put("votesFor", catchers.size)
            put("voters", votes.size)
        }
    }

    override fun questionViewFor(member: String?, isPlayer: Boolean) = buildJsonObject {
        questionView().forEach { (k, v) -> put(k, v) }
        if (isPlayer && member != null && member in imposterCase.order && member != imposter) put("word", content.case.word)
    }

    override fun ownAnswerView(player: String): JsonElement? = guess?.takeIf { player == imposter }?.let { buildJsonObject { put("text", it) } }

    override fun revealView(): JsonObject = buildJsonObject {
        put("kind", "impsteal")
        put("imposter", imposter)
        put("word", content.case.word)
        put("caught", caught)
        put("guess", guess)
        put("stolen", stolen)
        putJsonObject("votes") { tally().forEach { (who, by) -> put(who, JsonArray(by.map(::JsonPrimitive))) } }
        cluesJson(imposterCase)
    }
}
