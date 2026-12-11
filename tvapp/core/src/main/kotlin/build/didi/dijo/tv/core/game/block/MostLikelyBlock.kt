package build.didi.dijo.tv.core.game.block

import build.didi.dijo.tv.core.game.md.RawRound
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * "Who's most likely to…?" (Doot `mostlikely`): the options are the game's players, everyone
 * votes for one (themselves too), and the reveal shows who picked whom. Ties crown everyone
 * tied. No points: votes are tallied apart, as who got called out most (design "Wave 1").
 */
object MostLikelyBlock : Block {
    override val kind = "mostlikely"
    override val fields = listOf(
        Field("prompt", "Most likely to…", "Finish the sentence, e.g. Most likely to cry at a TV advert.", FieldType.TEXT, "Most likely to..."),
        Field("timer", "Time to vote", "Seconds to vote. Turn off for an untimed round.", FieldType.SECONDS, "20"),
    )

    override fun content(round: RawRound, warnings: MutableList<String>) = MostLikelyContent(
        prompt = round.fields["prompt"] ?: "Most likely to...",
        timerSeconds = timerOf(round.fields["timer"], 20),
    )
}

data class MostLikelyContent(
    override val prompt: String,
    override val timerSeconds: Int?,
) : TakesPrompt {
    override val kind = MostLikelyBlock.kind
    /** A player's prompt; "cry at adverts" becomes "Most likely to cry at adverts". */
    override fun withPrompt(prompt: String) = copy(prompt = if (LEAD.containsMatchIn(prompt)) prompt else "Most likely to $prompt")
    override fun play(players: List<String>, previous: RoundPlay?) = MostLikelyPlay(this, players)

    /** The prompt without its "Most likely to" lead, for "Who's most likely to… cry at a TV advert?". */
    val rest: String get() = LEAD.find(prompt)?.let { prompt.substring(it.range.last + 1).trim() } ?: prompt

    private companion object {
        val LEAD = Regex("""^\s*(who'?s\s+)?most\s+likely\s+to\b\.*""", RegexOption.IGNORE_CASE)
    }
}

/** One playing: an answer is `{"choice": "<player id>"}`, one of the game's players. */
class MostLikelyPlay internal constructor(
    override val content: MostLikelyContent,
    /** Who can be picked: the game's players when the round opened. */
    val nominees: List<String>,
) : RoundPlay {
    private val votes = linkedMapOf<String, String>()

    override fun answer(player: String, json: JsonElement): Boolean {
        val raw = (json as? JsonObject)?.get("choice") as? JsonPrimitive ?: return false
        val choice = raw.takeIf { it.isString }?.contentOrNull ?: return false
        if (choice !in nominees) return false
        votes[player] = choice
        return true
    }

    override fun hasAnswered(player: String) = player in votes

    fun voteOf(player: String): String? = votes[player]

    /** Everyone who got a vote, most votes first (ties by who opted in first), with their voters. */
    fun tally(): List<Pair<String, List<String>>> = nominees
        .map { n -> n to votes.filterValues { it == n }.keys.toList() }
        .filter { it.second.isNotEmpty() }
        .sortedByDescending { it.second.size }

    /** Who the room picked: everyone tied on the most votes; nobody if nobody voted. */
    fun winners(): List<String> {
        val t = tally()
        val top = t.firstOrNull()?.second?.size ?: return emptyList()
        return t.takeWhile { it.second.size == top }.map { it.first }
    }

    override fun points(): Map<String, Int> = emptyMap()

    override fun questionView(): JsonObject = buildJsonObject {
        put("kind", content.kind)
        put("prompt", content.prompt)
        put("rest", content.rest)
        put("options", JsonArray(nominees.map(::JsonPrimitive)))
    }

    override fun ownAnswerView(player: String): JsonElement? = votes[player]?.let { buildJsonObject { put("choice", it) } }

    override fun revealView(): JsonObject = buildJsonObject {
        put("kind", content.kind)
        putJsonObject("votes") { tally().forEach { (who, by) -> put(who, JsonArray(by.map(::JsonPrimitive))) } }
        put("winners", JsonArray(winners().map(::JsonPrimitive)))
    }
}

/** The end of a game with "most likely" rounds: each round's verdict, and who got called out most. */
data class MostLikelySummary(
    /** Each revealed round's prompt and who the room picked (several on a tie, none if no votes). */
    val verdicts: List<Pair<MostLikelyContent, List<String>>>,
    /** Votes each player received across the game, most first. */
    val calledOut: List<Pair<String, Int>>,
) {
    companion object {
        fun of(plays: List<RoundPlay>): MostLikelySummary? {
            val ml = plays.filterIsInstance<MostLikelyPlay>().ifEmpty { return null }
            val received = linkedMapOf<String, Int>()
            ml.forEach { p -> p.tally().forEach { (who, by) -> received[who] = (received[who] ?: 0) + by.size } }
            return MostLikelySummary(
                verdicts = ml.map { it.content to it.winners() },
                calledOut = received.entries.sortedByDescending { it.value }.map { it.key to it.value },
            )
        }
    }
}
