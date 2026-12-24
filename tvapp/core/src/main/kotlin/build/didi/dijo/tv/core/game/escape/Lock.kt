package build.didi.dijo.tv.core.game.escape

import build.didi.dijo.tv.core.game.block.PlayContext
import build.didi.dijo.tv.core.game.block.RoundContent
import build.didi.dijo.tv.core.game.block.RoundPlay
import build.didi.dijo.tv.core.game.block.matchKey
import build.didi.dijo.tv.core.game.night.Refusal
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import kotlin.math.abs
import kotlin.random.Random

/** The three Locks, taken in turn (D36). */
enum class LockType(val seconds: Int) {
    /** Pick one of three doors; the others chose which one is trapped. */
    DOOR(12),
    /** A number question; close enough opens it. */
    CODE(15),
    /** Put a jumbled word back in order; try as often as the time allows. */
    SCRAMBLE(20),
}

/**
 * The Lock after a room question: everyone living who got it wrong (or didn't answer) faces it.
 * When everyone was right there's nobody to lock in, and the game moves straight past it.
 */
data class LockStep(val room: Room, val codes: List<CodeContent>, val scrambles: List<ScrambleContent>, val exit: Int) : RoundContent {
    override val kind = "lock"
    override val prompt = "Lock"
    /** Each Lock runs its own clock (its type decides how long). */
    override val timerSeconds: Int? = null
    override val followsPrevious = true

    override fun play(players: List<String>, previous: RoundPlay?): RoundPlay = play(PlayContext(players, previous))

    override fun play(context: PlayContext): RoundPlay {
        val question = context.previous as? RoomQuestionPlay
        val track = EscapeTrack.of(context.players, context.revealed, exit)
        val right = question?.right().orEmpty().toSet()
        val locked = if (question == null) emptySet() else context.players.filter { it !in right && it !in track.ghosts }.toSet()
        val earlier = context.revealed.filterIsInstance<LockPlay>()
        val used = earlier.mapNotNull { it.item }.toSet()
        fun <T : LockItem> pick(pool: List<T>): T? =
            (pool.filter { it !in used && it.subject == room.category }.ifEmpty { pool.filter { it !in used } }.ifEmpty { pool })
                .randomOrNull(context.random)
        val type = LockType.entries[earlier.size % LockType.entries.size]
        val item: LockItem? = when (type) {
            LockType.DOOR -> null
            LockType.CODE -> pick(codes)
            LockType.SCRAMBLE -> pick(scrambles)
        }
        val actual = if (type != LockType.DOOR && item == null) LockType.DOOR else type
        return LockPlay(this, actual, locked, context.players.filter { it !in locked }, item, context.clock(), context.random)
    }
}

class LockPlay internal constructor(
    override val content: LockStep,
    val type: LockType,
    /** Who faces the Lock. */
    val locked: Set<String>,
    /** Everyone else: in Pick a door they choose the trap. */
    val others: List<String>,
    /** The code question or the word (null for Pick a door). */
    val item: LockItem?,
    start: Long,
    random: Random,
) : RoundPlay {
    private val deadline = start + type.seconds * 1000L
    private var timedOut = false
    /** Breaks a tie in the trap vote, fixed when the Lock opens. */
    private val tieBreak = random.nextInt(0, 1_000_000)
    /** The word's letters, jumbled (never in their real order). */
    val letters: String = (item as? ScrambleContent)?.word?.let { jumble(it, random) }.orEmpty()

    private val doors = linkedMapOf<String, Int>()
    private val traps = linkedMapOf<String, Int>()
    private val numbers = linkedMapOf<String, Long>()
    private val solved = linkedSetOf<String>()

    override val skip get() = locked.isEmpty()
    override val turnDeadline get() = deadline
    override val turnSeconds get() = type.seconds

    override fun tick(now: Long): Boolean {
        if (timedOut || now < deadline) return false
        timedOut = true
        return true
    }

    override fun answer(player: String, json: JsonElement): Boolean {
        if (timedOut) return false
        val o = json as? JsonObject ?: return false
        fun int(key: String) = (o[key] as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull
        if (player in locked) when (type) {
            LockType.DOOR -> { val d = int("door")?.takeIf { it in 0 until DOORS } ?: return false; doors[player] = d }
            LockType.CODE -> {
                val n = (o["number"] as? JsonPrimitive)?.takeUnless { it.isString }?.longOrNull?.takeIf { it in 0..MAX_NUMBER } ?: return false
                numbers[player] = n
            }
            LockType.SCRAMBLE -> {
                val text = (o["text"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return false
                if (matchKey(text) != matchKey((item as ScrambleContent).word)) return false
                solved += player
            }
        } else if (type == LockType.DOOR && player in others) {
            traps[player] = int("trap")?.takeIf { it in 0 until DOORS } ?: return false
        } else return false
        return true
    }

    override fun whyRefused(json: JsonElement): Refusal = Refusal.INVALID_ANSWER

    override fun hasAnswered(player: String): Boolean = timedOut || when {
        player in locked -> when (type) {
            LockType.DOOR -> player in doors
            LockType.CODE -> player in numbers
            LockType.SCRAMBLE -> player in solved
        }
        type == LockType.DOOR -> player in traps
        else -> true
    }

    /** The trapped door: the one most of the others chose (a tie, or no votes, settled at random). */
    fun trapped(): Int {
        val votes = (0 until DOORS).map { d -> traps.values.count { it == d } }
        val top = votes.max()
        val candidates = (0 until DOORS).filter { votes[it] == top }
        return candidates[tieBreak % candidates.size]
    }

    fun passed(player: String): Boolean = player in locked && when (type) {
        LockType.DOOR -> doors[player]?.let { it != trapped() } ?: false
        LockType.CODE -> numbers[player]?.let { abs(it - (item as CodeContent).answer) <= item.within } ?: false
        LockType.SCRAMBLE -> player in solved
    }

    fun failed(): List<String> = locked.filter { !passed(it) }

    override fun points(): Map<String, Int> = emptyMap()

    override fun questionView(): JsonObject = buildJsonObject {
        put("kind", content.kind)
        put("type", type.name.lowercase())
        put("locked", JsonArray(locked.map(::JsonPrimitive)))
        put("seconds", type.seconds)
        put("room", content.room.name)
        put("subject", content.room.category)
        when (val it = item) {
            is CodeContent -> put("prompt", it.prompt)
            is ScrambleContent -> { put("prompt", it.prompt); put("letters", letters) }
            null -> put("doors", DOORS)
        }
    }

    override fun questionViewFor(member: String?, isPlayer: Boolean): JsonObject = JsonObject(questionView() + buildJsonObject {
        put("role", when {
            member in locked -> "locked"
            isPlayer && type == LockType.DOOR -> "trap"
            else -> "watch"
        })
    })

    override fun ownAnswerView(player: String): JsonElement? = when {
        player in doors -> buildJsonObject { put("door", doors.getValue(player)) }
        player in traps -> buildJsonObject { put("trap", traps.getValue(player)) }
        player in numbers -> buildJsonObject { put("number", numbers.getValue(player)) }
        player in solved -> buildJsonObject { put("solved", true) }
        else -> null
    }

    override fun revealView(): JsonObject = buildJsonObject {
        put("kind", content.kind)
        put("type", type.name.lowercase())
        put("passed", JsonArray(locked.filter(::passed).map(::JsonPrimitive)))
        put("failed", JsonArray(failed().map(::JsonPrimitive)))
        when (val it = item) {
            is CodeContent -> {
                put("answer", it.answer)
                put("within", it.within)
                putJsonObject("numbers") { numbers.forEach { (who, n) -> put(who, n) } }
            }
            is ScrambleContent -> put("word", it.word)
            null -> {
                put("trapped", trapped())
                putJsonObject("doors") { doors.forEach { (who, d) -> put(who, d) } }
            }
        }
    }

    /** Pick a door's choices, for the TV at the reveal. */
    fun doorOf(player: String): Int? = doors[player]
    fun numberOf(player: String): Long? = numbers[player]

    companion object {
        const val DOORS = 3
        const val MAX_NUMBER = 999_999_999L

        /** [word]'s letters in an order that isn't the word itself (when the letters allow). */
        internal fun jumble(word: String, random: Random): String {
            if (word.toSet().size < 2) return word
            var s: String
            do s = word.toList().shuffled(random).joinToString("") while (s == word)
            return s
        }
    }
}
