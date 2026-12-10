package build.didi.dijo.tv.core.game.block

import build.didi.dijo.tv.core.game.md.RawRound
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * "Say what everyone else will say" (Doot `hivemind`): everyone types an answer, there's no
 * right one, and you score by matching the room: 1 point for each other player who said the
 * same thing (D28; Doot scores by share of the room on a 0–1000 scale).
 */
object HivemindBlock : Block {
    override val kind = "hivemind"
    override val fields = listOf(
        Field("prompt", "Question", "Something with many possible answers, e.g. Name something you find in a kitchen.", FieldType.TEXT, "Name something you find in a kitchen."),
        Field("placeholder", "Hint in the answer box", "Optional greyed-out hint inside the empty answer box.", FieldType.TEXT),
        Field("maxlength", "Longest answer", "Most characters an answer can have.", FieldType.NUMBER, "40"),
        Field("timer", "Time to answer", "Seconds to answer. Turn off for an untimed round.", FieldType.SECONDS, "30"),
    )

    override fun content(round: RawRound, warnings: MutableList<String>) = HivemindContent(
        prompt = round.fields["prompt"] ?: "Name something you find in a kitchen.",
        placeholder = round.fields["placeholder"].orEmpty(),
        maxLength = lengthOf(round.fields["maxlength"], 40, 120),
        timerSeconds = timerOf(round.fields["timer"], 30),
    )
}

data class HivemindContent(
    override val prompt: String,
    val placeholder: String,
    val maxLength: Int,
    override val timerSeconds: Int?,
) : RoundContent {
    override val kind = HivemindBlock.kind
    override fun play(players: List<String>, previous: RoundPlay?) = HivemindPlay(this)
}

/** Answers that matched: the first one typed is shown, with everyone who typed it. */
data class Cluster(val label: String, val players: List<String>)

class HivemindPlay internal constructor(override val content: HivemindContent) : RoundPlay {
    private val answers = linkedMapOf<String, String>()

    override fun answer(player: String, json: JsonElement): Boolean {
        val text = textOf(json, content.maxLength)?.takeIf { matchKey(it).isNotEmpty() } ?: return false
        answers.remove(player) // a changed answer counts from when it was changed
        answers[player] = text
        return true
    }

    override fun hasAnswered(player: String) = player in answers

    /** Matching answers grouped, biggest first (ties: whoever answered first). */
    fun clusters(): List<Cluster> = answers.entries.groupBy { matchKey(it.value) }.values
        .map { group -> Cluster(group.first().value, group.map { it.key }) }
        .sortedByDescending { it.players.size }

    override fun points(): Map<String, Int> = clusters().flatMap { c -> c.players.map { it to c.players.size - 1 } }.toMap()

    override fun questionView(): JsonObject = buildJsonObject {
        put("kind", content.kind)
        put("prompt", content.prompt)
        put("placeholder", content.placeholder)
        put("maxLength", content.maxLength)
    }

    override fun ownAnswerView(player: String): JsonElement? = answers[player]?.let { buildJsonObject { put("text", it) } }

    override fun revealView(): JsonObject = buildJsonObject {
        put("kind", content.kind)
        put("clusters", JsonArray(clusters().map { c -> buildJsonObject { put("label", c.label); put("players", JsonArray(c.players.map(::JsonPrimitive))) } }))
    }
}
