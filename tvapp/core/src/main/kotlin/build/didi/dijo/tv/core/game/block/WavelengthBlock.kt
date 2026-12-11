package build.didi.dijo.tv.core.game.block

import build.didi.dijo.tv.core.game.md.RawRound
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Wavelength (ours, `## wavelength`, D31): one round in two steps. The clue-giver (taking
 * turns, in opt-in order) sees a secret target on a scale from [WavelengthClueContent.left]
 * to [WavelengthClueContent.right] and writes a clue; then everyone else drags a dial to
 * where they think the clue lands. Bullseye 3, close 2, nearby 1; the clue-giver gets the
 * guessers' average, rounded.
 */
object WavelengthBlock : Block {
    override val kind = "wavelength"
    override val fields = listOf(
        Field("left", "Left end", "One end of the scale, e.g. Cold.", FieldType.TEXT, "Cold"),
        Field("right", "Right end", "The other end, e.g. Hot.", FieldType.TEXT, "Hot"),
        Field("timer", "Time for the clue", "Seconds to write the clue. Turn off for an untimed clue.", FieldType.SECONDS, "45"),
        Field("guesstimer", "Time to guess", "Seconds to set the dial. Turn off for an untimed guess.", FieldType.SECONDS, "30"),
    )

    override fun content(round: RawRound, warnings: MutableList<String>) = clue(round)

    override fun contents(round: RawRound, warnings: MutableList<String>): List<RoundContent> {
        val clue = clue(round)
        return listOf(clue, WavelengthGuessContent(clue.left, clue.right, timerOf(round.fields["guesstimer"], 30)))
    }

    private fun clue(round: RawRound) = WavelengthClueContent(
        left = round.fields["left"]?.trim()?.ifEmpty { null } ?: "Cold",
        right = round.fields["right"]?.trim()?.ifEmpty { null } ?: "Hot",
        timerSeconds = timerOf(round.fields["timer"], 45),
    )

    /** The dial runs from 0 (all the way left) to [DIAL_MAX] (all the way right). */
    const val DIAL_MAX = 100
    const val CLUE_MAX = 40

    /** Points for a guess [distance] away from the target. */
    fun pointsFor(distance: Int): Int = when {
        distance <= BULLSEYE -> 3
        distance <= CLOSE -> 2
        distance <= NEARBY -> 1
        else -> 0
    }

    const val BULLSEYE = 5
    const val CLOSE = 12
    const val NEARBY = 20
}

/** The clue step. Nothing to reveal: once the clue is in, the dials open. */
data class WavelengthClueContent(
    val left: String,
    val right: String,
    override val timerSeconds: Int?,
) : RoundContent {
    override val kind = WavelengthBlock.kind
    override val prompt get() = "$left ↔ $right"
    override val advancesWhenLocked get() = true
    override fun play(players: List<String>, previous: RoundPlay?) = play(PlayContext(players, previous))
    override fun play(context: PlayContext): WavelengthCluePlay {
        val giver = context.players.takeIf { it.isNotEmpty() }?.let { it[context.turn % it.size] }
        return WavelengthCluePlay(this, giver, context.random.nextInt(5, WavelengthBlock.DIAL_MAX - 4))
    }
}

/** An answer (from the clue-giver only) is `{"text": "..."}`. */
class WavelengthCluePlay internal constructor(
    override val content: WavelengthClueContent,
    /** Who gives the clue this round (null: nobody is playing). */
    val giver: String?,
    /** Where the target sits on the dial. Only the clue-giver's phone sees it before the reveal. */
    val target: Int,
) : RoundPlay {
    var clue: String? = null; private set

    override fun answer(player: String, json: JsonElement): Boolean {
        if (player != giver) return false
        clue = textOf(json, WavelengthBlock.CLUE_MAX) ?: return false
        return true
    }

    override fun whyRefused(json: JsonElement) = null

    /** Only the clue-giver has anything to do. */
    override fun hasAnswered(player: String) = player != giver || clue != null
    override fun points(): Map<String, Int> = emptyMap()

    override fun questionView(): JsonObject = view(showTarget = false)

    override fun questionViewFor(member: String?, isPlayer: Boolean) = view(showTarget = member != null && member == giver)

    private fun view(showTarget: Boolean) = buildJsonObject {
        put("kind", content.kind)
        put("left", content.left)
        put("right", content.right)
        put("giver", giver)
        put("maxLength", WavelengthBlock.CLUE_MAX)
        if (showTarget) put("target", target)
    }

    override fun ownAnswerView(player: String): JsonElement? = clue?.takeIf { player == giver }?.let { buildJsonObject { put("text", it) } }
    override fun revealView(): JsonObject = buildJsonObject { put("kind", content.kind) }
}

/** The guessing step: everyone but the clue-giver sets the dial. */
data class WavelengthGuessContent(
    val left: String,
    val right: String,
    override val timerSeconds: Int?,
) : RoundContent {
    override val kind = "wlguess"
    override val prompt get() = "$left ↔ $right"
    override val followsPrevious get() = true
    override fun play(players: List<String>, previous: RoundPlay?): WavelengthGuessPlay {
        val clue = previous as? WavelengthCluePlay
        return WavelengthGuessPlay(this, clue?.giver, clue?.clue, clue?.target ?: WavelengthBlock.DIAL_MAX / 2)
    }
}

/** An answer is `{"dial": 0..100}`; it can be moved until the dials close. */
class WavelengthGuessPlay internal constructor(
    override val content: WavelengthGuessContent,
    val giver: String?,
    /** The clue, or null if the clue-giver ran out of time. */
    val clue: String?,
    val target: Int,
) : RoundPlay {
    private val dials = linkedMapOf<String, Int>()

    override fun answer(player: String, json: JsonElement): Boolean {
        if (player == giver) return false
        val raw = (json as? JsonObject)?.get("dial") as? JsonPrimitive ?: return false
        val dial = raw.takeUnless { it.isString }?.intOrNull ?: return false
        if (dial !in 0..WavelengthBlock.DIAL_MAX) return false
        dials[player] = dial
        return true
    }

    override fun hasAnswered(player: String) = player == giver || player in dials

    /** Each guess and where it landed, in the order guessed. */
    val guesses: Map<String, Int> get() = dials

    override fun points(): Map<String, Int> {
        val pts = dials.mapValues { (_, d) -> WavelengthBlock.pointsFor(abs(d - target)) }
        if (giver == null || pts.isEmpty()) return pts
        return pts + (giver to pts.values.average().roundToInt())
    }

    override fun questionView(): JsonObject = view(showTarget = false)

    override fun questionViewFor(member: String?, isPlayer: Boolean) = view(showTarget = member != null && member == giver)

    private fun view(showTarget: Boolean) = buildJsonObject {
        put("kind", content.kind)
        put("left", content.left)
        put("right", content.right)
        put("giver", giver)
        put("clue", clue)
        if (showTarget) put("target", target)
    }

    override fun ownAnswerView(player: String): JsonElement? = dials[player]?.let { buildJsonObject { put("dial", it) } }

    override fun revealView(): JsonObject = buildJsonObject {
        put("kind", content.kind)
        put("target", target)
        putJsonObject("dials") { dials.forEach { (who, d) -> put(who, d) } }
        put("bands", JsonArray(listOf(WavelengthBlock.BULLSEYE, WavelengthBlock.CLOSE, WavelengthBlock.NEARBY).map(::JsonPrimitive)))
    }
}
