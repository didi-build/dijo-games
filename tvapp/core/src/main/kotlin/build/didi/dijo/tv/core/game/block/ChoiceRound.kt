package build.didi.dijo.tv.core.game.block

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

/**
 * Shared play for one-pick-from-a-list rounds (guess, poll): an answer is
 * `{"choice": <index>}`, and the reveal says who picked each option.
 */
abstract class ChoicePlay(private val options: List<String>) : RoundPlay {
    private val choices = linkedMapOf<String, Int>()

    override fun answer(player: String, json: JsonElement): Boolean {
        val raw = (json as? JsonObject)?.get("choice") as? JsonPrimitive ?: return false
        val choice = raw.takeUnless { it.isString }?.intOrNull ?: return false
        if (choice !in options.indices) return false
        choices[player] = choice
        return true
    }

    override fun hasAnswered(player: String) = player in choices

    /** The players who picked each option, in answer order. */
    fun pickedBy(): List<List<String>> = options.indices.map { i -> choices.filterValues { it == i }.keys.toList() }

    fun choiceOf(player: String): Int? = choices[player]

    override fun ownAnswerView(player: String): JsonElement? =
        choices[player]?.let { buildJsonObject { put("choice", it) } }

    protected fun pickedByJson() = JsonArray(pickedBy().map { JsonArray(it.map(::JsonPrimitive)) })

    protected fun optionsJson() = JsonArray(options.map(::JsonPrimitive))
}
