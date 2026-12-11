package build.didi.dijo.tv.core.game.block

import build.didi.dijo.tv.core.game.md.RawRound
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * The Input round (ours, `## input`, D31): at the start, everyone writes [InputContent.count]
 * prompts for the rounds after it. The game plays the players' prompts first (shuffled, never
 * credited) and falls back to the file's own. Nothing to reveal: when writing closes, round 1
 * opens. Rounds that can take a player's prompt are [TakesPrompt].
 */
object InputBlock : Block {
    override val kind = "input"
    override val fields = listOf(
        Field("prompt", "What to write", "Tell everyone what to write, e.g. Write a \"most likely to\" about the group.", FieldType.TEXT, "Write a prompt for the game."),
        Field("count", "Prompts each", "How many prompts each player writes (1 to 3).", FieldType.NUMBER, "1"),
        Field("placeholder", "Hint in the answer box", "Optional greyed-out hint inside each empty box.", FieldType.TEXT),
        Field("maxlength", "Longest prompt", "Most characters a prompt can have.", FieldType.NUMBER, "80"),
        Field("timer", "Time to write", "Seconds to write. Turn off for an untimed round.", FieldType.SECONDS, "90"),
    )

    override fun content(round: RawRound, warnings: MutableList<String>) = InputContent(
        prompt = round.fields["prompt"] ?: "Write a prompt for the game.",
        count = lengthOf(round.fields["count"], 1, MAX_COUNT),
        placeholder = round.fields["placeholder"].orEmpty(),
        maxLength = lengthOf(round.fields["maxlength"], 80, 140),
        timerSeconds = timerOf(round.fields["timer"], 90),
    )

    const val MAX_COUNT = 3
}

/** A round whose prompt a player's written prompt can replace (D31). */
interface TakesPrompt : RoundContent {
    fun withPrompt(prompt: String): RoundContent
}

data class InputContent(
    override val prompt: String,
    val count: Int,
    val placeholder: String,
    val maxLength: Int,
    override val timerSeconds: Int?,
) : RoundContent {
    override val kind = InputBlock.kind
    override val advancesWhenLocked get() = true
    override val countsAsRound get() = false
    override fun play(players: List<String>, previous: RoundPlay?) = InputPlay(this)
}

/** An answer is `{"texts": [...]}`: exactly [InputContent.count] prompts, none empty or too long. */
class InputPlay internal constructor(override val content: InputContent) : RoundPlay {
    private val written = linkedMapOf<String, List<String>>()

    override fun answer(player: String, json: JsonElement): Boolean {
        val raw = (json as? JsonObject)?.get("texts") as? JsonArray ?: return false
        if (raw.size != content.count) return false
        val texts = raw.map { textOf(buildJsonObject { put("text", it) }, content.maxLength) ?: return false }
        written[player] = texts
        return true
    }

    override fun hasAnswered(player: String) = player in written

    /** What each player wrote: for rounds that keep authors apart from their own words (Pictionary). */
    internal fun byPlayer(): Map<String, List<String>> = LinkedHashMap(written)
    override fun points(): Map<String, Int> = emptyMap()

    /**
     * Every prompt written, in an order that doesn't give away who wrote which (players' own
     * repeats dropped, so the same prompt isn't played twice).
     */
    fun prompts(): List<String> = written.values.flatten().distinctBy(::matchKey)
        .sortedBy { matchKey(it).hashCode() }

    override fun questionView(): JsonObject = buildJsonObject {
        put("kind", content.kind)
        put("prompt", content.prompt)
        put("count", content.count)
        put("placeholder", content.placeholder)
        put("maxLength", content.maxLength)
    }

    override fun ownAnswerView(player: String): JsonElement? =
        written[player]?.let { texts -> buildJsonObject { put("texts", JsonArray(texts.map(::JsonPrimitive))) } }

    override fun revealView(): JsonObject = buildJsonObject { put("kind", content.kind) }
}
