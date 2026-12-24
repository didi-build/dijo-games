package build.didi.dijo.tv.core.game.escape

import build.didi.dijo.tv.core.game.block.RoundPlay
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * One question of The Run: tap every right answer. Each right tap is a step forward and each
 * wrong one a step back; the game ends once a living player reaches the exit.
 */
class RunPlay internal constructor(override val content: RunContent, private val players: List<String>, private val exit: Int) : RoundPlay {
    private val picks = linkedMapOf<String, Set<Int>>()

    /** `{"picks": [0, 2]}`: at least one option, each once. */
    override fun answer(player: String, json: JsonElement): Boolean {
        val arr = (json as? JsonObject)?.get("picks") as? JsonArray ?: return false
        val chosen = arr.map { (it as? JsonPrimitive)?.takeUnless { p -> p.isString }?.intOrNull ?: return false }
        if (chosen.isEmpty() || chosen.size != chosen.toSet().size || chosen.any { it !in content.options.indices }) return false
        picks[player] = chosen.toSet()
        return true
    }

    override fun hasAnswered(player: String) = player in picks

    /** How far each player who answered moves: right taps minus wrong taps. */
    fun steps(): Map<String, Int> = picks.mapValues { (_, p) -> p.count { it in content.correct } - p.count { it !in content.correct } }

    fun picksOf(player: String): Set<Int> = picks[player].orEmpty()

    override fun points(): Map<String, Int> = steps()

    override fun endsGame(revealed: List<RoundPlay>): Boolean = EscapeTrack.of(players, revealed, exit).escaped.isNotEmpty()

    override fun questionView(): JsonObject = buildJsonObject {
        put("kind", content.kind)
        put("subject", content.subject)
        put("prompt", content.prompt)
        put("options", JsonArray(content.options.map(::JsonPrimitive)))
        put("multi", true)
    }

    override fun ownAnswerView(player: String): JsonElement? = picks[player]?.let { p -> buildJsonObject { put("picks", JsonArray(p.sorted().map(::JsonPrimitive))) } }

    override fun revealView(): JsonObject = buildJsonObject {
        put("kind", content.kind)
        put("correct", JsonArray(content.correct.sorted().map(::JsonPrimitive)))
        putJsonObject("picks") { picks.forEach { (who, p) -> put(who, JsonArray(p.sorted().map(::JsonPrimitive))) } }
        putJsonObject("steps") { steps().forEach { (who, n) -> put(who, n) } }
    }
}
