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
 * score 1 point per vote (D28). With `truth:` Doot makes it Fib Finder, which isn't playable
 * yet, so such a round is reported rather than played as something else.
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
    )

    override fun content(round: RawRound, warnings: MutableList<String>) = write(round)

    override fun contents(round: RawRound, warnings: MutableList<String>): List<RoundContent> {
        if (!round.fields["truth"].isNullOrBlank()) {
            warnings += "\"## ${round.heading}\" has truth: (Fib Finder), which isn't supported yet."
            return emptyList()
        }
        val write = write(round)
        return listOf(write, QuipVoteContent(write, round.fields["voteprompt"] ?: "Which answer wins?", timerOf(round.fields["votetimer"], 30)))
    }

    private fun write(round: RawRound) = QuipWriteContent(
        prompt = round.fields["prompt"] ?: "Write your funniest answer.",
        placeholder = round.fields["placeholder"].orEmpty(),
        maxLength = lengthOf(round.fields["maxlength"], 80, 280),
        timerSeconds = timerOf(round.fields["timer"], 60),
    )
}

/** The writing step. Nothing to reveal: when answers close, the vote opens. */
data class QuipWriteContent(
    override val prompt: String,
    val placeholder: String,
    val maxLength: Int,
    override val timerSeconds: Int?,
) : RoundContent {
    override val kind = QuipBlock.kind
    override val advancesWhenLocked get() = true
    override fun play(players: List<String>, previous: RoundPlay?) = QuipWritePlay(this)
}

class QuipWritePlay internal constructor(override val content: QuipWriteContent) : RoundPlay {
    private val answers = linkedMapOf<String, String>()

    /** What each player wrote, in the order written. Never sent anywhere with its author until the vote's reveal. */
    val written: Map<String, String> get() = answers

    override fun answer(player: String, json: JsonElement): Boolean {
        answers[player] = textOf(json, content.maxLength) ?: return false
        return true
    }

    override fun hasAnswered(player: String) = player in answers
    override fun points(): Map<String, Int> = emptyMap()

    override fun questionView(): JsonObject = buildJsonObject {
        put("kind", content.kind)
        put("prompt", content.prompt)
        put("placeholder", content.placeholder)
        put("maxLength", content.maxLength)
    }

    override fun ownAnswerView(player: String): JsonElement? = answers[player]?.let { buildJsonObject { put("text", it) } }
    override fun revealView(): JsonObject = buildJsonObject { put("kind", content.kind) }
}

/** The voting step: the answers just written, without their authors. */
data class QuipVoteContent(
    val write: QuipWriteContent,
    val votePrompt: String,
    override val timerSeconds: Int?,
) : RoundContent {
    override val kind = "vote"
    /** The TV shows the writing prompt big; [votePrompt] is the instruction. */
    override val prompt get() = write.prompt
    override val followsPrevious get() = true
    override fun play(players: List<String>, previous: RoundPlay?) =
        QuipVotePlay(this, (previous as? QuipWritePlay)?.written.orEmpty())
}

/** One answer up for the vote. [author] is withheld until the reveal. */
data class Entry(val text: String, val author: String)

class QuipVotePlay internal constructor(override val content: QuipVoteContent, written: Map<String, String>) : RoundPlay {
    /** The answers in a fixed order that doesn't give away who wrote them (not the order written). */
    val entries: List<Entry> = written.map { (who, text) -> Entry(text, who) }.sortedBy { (it.text.lowercase() + "\u0000" + it.author).hashCode() }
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

    override fun points(): Map<String, Int> = entries.zip(votersOf()).filter { it.second.isNotEmpty() }.associate { (e, by) -> e.author to by.size }

    /** The authors with the most votes (none if nobody got a vote). */
    fun winners(): List<String> {
        val counts = votersOf().map { it.size }
        val top = counts.maxOrNull()?.takeIf { it > 0 } ?: return emptyList()
        return entries.filterIndexed { i, _ -> counts[i] == top }.map { it.author }
    }

    override fun questionView(): JsonObject = buildJsonObject {
        put("kind", content.kind)
        put("prompt", content.prompt)
        put("votePrompt", content.votePrompt)
        put("options", JsonArray(entries.map { JsonPrimitive(it.text) }))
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
