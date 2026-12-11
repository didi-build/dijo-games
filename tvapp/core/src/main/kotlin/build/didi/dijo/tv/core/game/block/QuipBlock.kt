package build.didi.dijo.tv.core.game.block

import build.didi.dijo.tv.core.game.md.RawRound
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

/**
 * Quip Clash (Doot `## quip`): one round in two steps. Everyone writes an answer to the
 * prompt; then everyone votes for the best one, anonymously and not for their own. Authors
 * score 1 point per vote (D28). With `truth:` it's Fib Finder (D29): everyone writes a fake
 * answer to a trivia question, then picks the real one from among the fakes.
 */
object QuipBlock : Block {
    override val kind = "quip"
    override val fields = listOf(
        Field("prompt", "Prompt", "What everyone writes an answer to, e.g. The worst thing to say on a first date.", FieldType.TEXT, "Write your funniest answer."),
        Field("placeholder", "Hint in the answer box", "Optional greyed-out hint inside the empty answer box.", FieldType.TEXT),
        Field("maxlength", "Longest answer", "Most characters an answer can have.", FieldType.NUMBER, "80"),
        Field("timer", "Time to write", "Seconds to write an answer. Turn off for an untimed round.", FieldType.SECONDS, "60"),
        Field("voteprompt", "Vote question", "Shown while everyone votes.", FieldType.TEXT, "Which answer wins?"),
        Field("votetimer", "Time to vote", "Seconds to vote. Turn off for an untimed vote.", FieldType.SECONDS, "30"),
        Field("truth", "Real answer (Fib Finder)", "Optional. Set it and everyone writes a fake answer, then hunts for this real one among the fakes.", FieldType.TEXT),
    )

    override fun content(round: RawRound, warnings: MutableList<String>) = write(round)

    override fun contents(round: RawRound, warnings: MutableList<String>): List<RoundContent> {
        val truth = round.fields["truth"]?.trim().orEmpty()
        val write = write(round, truth.ifEmpty { null })
        val vote = if (truth.isNotEmpty()) {
            FibVoteContent(write.prompt, round.fields["voteprompt"] ?: "Which one is true?", truth, timerOf(round.fields["votetimer"], 30))
        } else {
            QuipVoteContent(write.prompt, round.fields["voteprompt"] ?: "Which answer wins?", timerOf(round.fields["votetimer"], 30))
        }
        return listOf(write, vote)
    }

    private fun write(round: RawRound, truth: String? = null) = QuipWriteContent(
        prompt = round.fields["prompt"] ?: if (truth != null) "Write a believable fake answer." else "Write your funniest answer.",
        placeholder = round.fields["placeholder"].orEmpty(),
        maxLength = lengthOf(round.fields["maxlength"], if (truth != null) 40 else 80, 280),
        timerSeconds = timerOf(round.fields["timer"], 60),
        truth = truth,
    )
}

/** The writing step. Nothing to reveal: when answers close, the vote opens. */
data class QuipWriteContent(
    override val prompt: String,
    val placeholder: String,
    val maxLength: Int,
    override val timerSeconds: Int?,
    /** Fib Finder's real answer: never sent anywhere before the reveal; nobody may write it as their fake. */
    val truth: String? = null,
) : TakesPrompt {
    override val kind = QuipBlock.kind
    override val advancesWhenLocked get() = true
    override fun withPrompt(prompt: String) = copy(prompt = prompt)
    override fun play(players: List<String>, previous: RoundPlay?) = QuipWritePlay(this)
}

class QuipWritePlay internal constructor(override val content: QuipWriteContent) : RoundPlay, Writing {
    private val answers = linkedMapOf<String, String>()

    /** What each player wrote. Never sent anywhere with its author until the vote's reveal. */
    override val written: Map<String, List<Segment>> get() = answers.mapValues { listOf(Segment(it.value)) }

    override fun answer(player: String, json: JsonElement): Boolean {
        val text = textOf(json, content.maxLength) ?: return false
        if (isTheTruth(text)) return false
        answers[player] = text
        return true
    }

    override fun whyRefused(json: JsonElement) =
        textOf(json, content.maxLength)?.takeIf(::isTheTruth)?.let { build.didi.dijo.tv.core.game.night.Refusal.IS_THE_TRUTH }

    private fun isTheTruth(text: String) = content.truth != null && matchKey(text) == matchKey(content.truth)

    override fun hasAnswered(player: String) = player in answers
    override fun points(): Map<String, Int> = emptyMap()

    override fun questionView(): JsonObject = buildJsonObject {
        put("kind", content.kind)
        put("prompt", content.prompt)
        put("placeholder", content.placeholder)
        put("maxLength", content.maxLength)
        put("fib", content.truth != null)
    }

    override fun ownAnswerView(player: String): JsonElement? = answers[player]?.let { buildJsonObject { put("text", it) } }
    override fun revealView(): JsonObject = buildJsonObject { put("kind", content.kind) }
}

/** The voting step: the answers just written (one-liners or Mad Libs stories), without their authors. */
data class QuipVoteContent(
    /** Shown big on the TV: the writing prompt (or the start of a Mad Libs story). */
    override val prompt: String,
    val votePrompt: String,
    override val timerSeconds: Int?,
) : TakesPrompt {
    override val kind = "vote"
    override val followsPrevious get() = true
    override fun withPrompt(prompt: String) = copy(prompt = prompt)
    override fun play(players: List<String>, previous: RoundPlay?) =
        QuipVotePlay(this, (previous as? Writing)?.written.orEmpty())
}

class QuipVotePlay internal constructor(override val content: QuipVoteContent, written: Map<String, List<Segment>>) : RoundPlay {
    val entries: List<Entry> = shuffled(written.map { (who, parts) -> Entry(parts.joined(), who, parts) })
    private val votes = linkedMapOf<String, Int>()

    override fun answer(player: String, json: JsonElement): Boolean {
        val raw = (json as? JsonObject)?.get("choice") as? JsonPrimitive ?: return false
        val choice = raw.takeUnless { it.isString }?.intOrNull ?: return false
        if (choice !in entries.indices || entries[choice].author == player) return false
        votes[player] = choice
        return true
    }

    /** Voted, or has nothing they may vote for (only their own answer is up). */
    override fun hasAnswered(player: String) = player in votes || entries.none { it.author != player }

    fun ownEntry(player: String): Int? = entries.indexOfFirst { it.author == player }.takeIf { it >= 0 }

    /** Who voted for each entry, in entry order. */
    fun votersOf(): List<List<String>> = entries.indices.map { i -> votes.filterValues { it == i }.keys.toList() }

    override fun points(): Map<String, Int> = entries.zip(votersOf()).filter { it.second.isNotEmpty() }.associate { (e, by) -> e.author!! to by.size }

    /** The authors with the most votes (none if nobody got a vote). */
    fun winners(): List<String> {
        val counts = votersOf().map { it.size }
        val top = counts.maxOrNull()?.takeIf { it > 0 } ?: return emptyList()
        return entries.filterIndexed { i, _ -> counts[i] == top }.mapNotNull { it.author }
    }

    override fun questionView(): JsonObject = buildJsonObject {
        put("kind", content.kind)
        put("prompt", content.prompt)
        put("votePrompt", content.votePrompt)
        put("options", JsonArray(entries.map { JsonPrimitive(it.text) }))
        storiesJson(entries)?.let { put("stories", it) }
    }

    /** Which entry is theirs (so their phone can grey it out) and what they voted for. */
    override fun ownAnswerView(player: String): JsonElement? {
        val own = ownEntry(player)
        val choice = votes[player]
        if (own == null && choice == null) return null
        return buildJsonObject { own?.let { put("own", it) }; choice?.let { put("choice", it) } }
    }

    override fun revealView(): JsonObject = buildJsonObject {
        put("kind", content.kind)
        put("entries", JsonArray(entries.zip(votersOf()).map { (e, by) ->
            buildJsonObject { put("text", e.text); put("author", e.author); put("voters", JsonArray(by.map(::JsonPrimitive))) }
        }))
        put("winners", JsonArray(winners().map(::JsonPrimitive)))
    }
}

/** Mad Libs stories as parts, so screens can highlight the filled-in words; null for one-liners. */
internal fun storiesJson(entries: List<Entry>): JsonArray? = entries.takeIf { es -> es.any { e -> e.segments.any { it.filled } } }?.let { es ->
    JsonArray(es.map { e -> JsonArray(e.segments.map { seg -> buildJsonObject { put("t", seg.text); put("f", seg.filled) } }) })
}

/**
 * Fib Finder's vote: everyone's fakes and the real answer, shuffled together. Pick the real
 * one (never your own fake): 2 points for finding it, and 1 point to a fake's author for each
 * player it fooled (D29).
 */
data class FibVoteContent(
    override val prompt: String,
    val votePrompt: String,
    /** The real answer. Which entry it is stays hidden until the reveal. */
    val truth: String,
    override val timerSeconds: Int?,
) : RoundContent {
    override val kind = "fib"
    override val followsPrevious get() = true
    override fun play(players: List<String>, previous: RoundPlay?) = FibVotePlay(this, (previous as? Writing)?.written.orEmpty())
}

class FibVotePlay internal constructor(override val content: FibVoteContent, written: Map<String, List<Segment>>) : RoundPlay {
    val entries: List<Entry> = shuffled(written.map { (who, parts) -> Entry(parts.joined(), who) } + Entry(content.truth, null))
    val truthIndex: Int = entries.indexOfFirst { it.author == null }
    private val votes = linkedMapOf<String, Int>()

    override fun answer(player: String, json: JsonElement): Boolean {
        val raw = (json as? JsonObject)?.get("choice") as? JsonPrimitive ?: return false
        val choice = raw.takeUnless { it.isString }?.intOrNull ?: return false
        if (choice !in entries.indices || entries[choice].author == player) return false
        votes[player] = choice
        return true
    }

    override fun hasAnswered(player: String) = player in votes

    fun votersOf(): List<List<String>> = entries.indices.map { i -> votes.filterValues { it == i }.keys.toList() }

    /** Who picked the real answer. */
    fun finders(): List<String> = votersOf()[truthIndex]

    override fun points(): Map<String, Int> {
        val pts = linkedMapOf<String, Int>()
        finders().forEach { pts[it] = (pts[it] ?: 0) + TRUTH_POINTS }
        entries.zip(votersOf()).forEach { (e, by) -> if (e.author != null && by.isNotEmpty()) pts[e.author] = (pts[e.author] ?: 0) + by.size }
        return pts
    }

    override fun questionView(): JsonObject = buildJsonObject {
        put("kind", content.kind)
        put("prompt", content.prompt)
        put("votePrompt", content.votePrompt)
        put("options", JsonArray(entries.map { JsonPrimitive(it.text) }))
    }

    override fun ownAnswerView(player: String): JsonElement? {
        val own = entries.indexOfFirst { it.author == player }.takeIf { it >= 0 }
        val choice = votes[player]
        if (own == null && choice == null) return null
        return buildJsonObject { own?.let { put("own", it) }; choice?.let { put("choice", it) } }
    }

    override fun revealView(): JsonObject = buildJsonObject {
        put("kind", content.kind)
        put("truth", truthIndex)
        put("entries", JsonArray(entries.zip(votersOf()).map { (e, by) ->
            buildJsonObject { put("text", e.text); put("author", e.author); put("voters", JsonArray(by.map(::JsonPrimitive))) }
        }))
    }

    companion object {
        const val TRUTH_POINTS = 2
    }
}
