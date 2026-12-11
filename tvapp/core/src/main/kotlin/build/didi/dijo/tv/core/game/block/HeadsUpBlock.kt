package build.didi.dijo.tv.core.game.block

import build.didi.dijo.tv.core.game.md.RawRound
import build.didi.dijo.tv.core.game.night.Refusal
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Heads Up (ours, `## headsup`, D31). One round is one category: everyone takes one turn in
 * the hot seat, in opt-in order. The hot-seat player taps "Start my turn", then guesses out
 * loud while everyone else sees the word on their phone (never on the TV), and taps "Got it"
 * or "Pass" on their own phone. 1 point per word got.
 */
object HeadsUpBlock : Block {
    override val kind = "headsup"
    override val fields = listOf(
        Field("category", "Category", "Shown to everyone, e.g. Animals.", FieldType.TEXT, "Animals"),
        Field("timer", "Turn length", "Seconds each player has in the hot seat.", FieldType.SECONDS, "60"),
        Field(Field.OPTIONS, "Words", "One word or phrase per line. Shared out, shuffled.", FieldType.CHOICES),
    )

    override fun content(round: RawRound, warnings: MutableList<String>) = HeadsUpContent(
        category = round.fields["category"]?.trim()?.ifEmpty { null } ?: "Anything",
        words = round.labels.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy(::matchKey),
        turnSeconds = timerOf(round.fields["timer"], 60) ?: 60,
    )

    /** Empty (can't be played) with fewer than two words. */
    override fun contents(round: RawRound, warnings: MutableList<String>): List<RoundContent> {
        val c = content(round, warnings)
        if (c.words.size >= 2) return listOf(c)
        warnings += "A ## headsup round needs at least two words."
        return emptyList()
    }
}

data class HeadsUpContent(val category: String, val words: List<String>, val turnSeconds: Int) : RoundContent {
    override val kind = HeadsUpBlock.kind
    override val prompt get() = category
    /** The round has no timer of its own: each turn does. */
    override val timerSeconds: Int? get() = null
    /** When the last turn ends, the round's summary shows at once. */
    override val revealsWhenLocked get() = true
    override fun play(players: List<String>, previous: RoundPlay?) = play(PlayContext(players, previous))
    override fun play(context: PlayContext) = HeadsUpPlay(this, context.players, context.random, context.clock)
}

/** One hot-seat turn: the words got and passed, in order. */
data class HeadsUpTurn(val player: String, val got: List<String>, val passed: List<String>)

/**
 * Answers come from the hot-seat player only: `{"start": true}`, then `{"got": true}` or
 * `{"pass": true}` for each word. Anyone else may `{"skip": true}` a hot-seat player who
 * hasn't started (they left, or they're not ready).
 */
class HeadsUpPlay internal constructor(
    override val content: HeadsUpContent,
    /** Hot-seat order: the game's players, in opt-in order. */
    val order: List<String>,
    private val random: kotlin.random.Random,
    private val clock: () -> Long,
) : RoundPlay {
    @Volatile private var seat = 0
    @Volatile private var startedAt: Long? = null
    private var deck = ArrayDeque<String>()
    // Swapped whole, never changed in place: the TV reads them on its own thread.
    @Volatile private var got = listOf<String>()
    @Volatile private var passed = listOf<String>()
    @Volatile private var turnsTaken = listOf<HeadsUpTurn>()
    private var refusal: Refusal? = null

    /** The word on the helpers' phones (null between turns). */
    var word: String? = null; private set

    /** Who's in the hot seat, or waiting to start (null once everyone has had a turn). */
    val hotSeat: String? get() = order.getOrNull(seat)
    val running: Boolean get() = startedAt != null
    val turns: List<HeadsUpTurn> get() = turnsTaken
    val gotSoFar: Int get() = got.size
    val passedSoFar: Int get() = passed.size

    override val turnDeadline: Long? get() = startedAt?.let { it + content.turnSeconds * 1000L }
    override val turnSeconds: Int get() = content.turnSeconds

    override fun answer(player: String, json: JsonElement): Boolean {
        refusal = null
        val obj = json as? JsonObject ?: return false
        fun flag(name: String) = (obj[name] as? JsonPrimitive)?.booleanOrNull == true
        val seatPlayer = hotSeat ?: return false
        when {
            flag("skip") -> {
                if (running || player == seatPlayer) return false
                endTurn()
            }
            player != seatPlayer -> { refusal = Refusal.NOT_YOUR_TURN; return false }
            flag("start") -> {
                if (running) return false
                startedAt = clock()
                draw()
            }
            flag("got") || flag("pass") -> {
                val w = word?.takeIf { running } ?: return false
                if (flag("got")) got = got + w else passed = passed + w
                draw()
            }
            else -> return false
        }
        return true
    }

    override fun whyRefused(json: JsonElement): Refusal? = refusal

    /** The next word; when the words run out they're shuffled again, never the same twice in a row. */
    private fun draw() {
        if (deck.isEmpty()) deck = ArrayDeque(content.words.shuffled(random).let { if (it.first() == word && it.size > 1) it.drop(1) + it.first() else it })
        word = deck.removeFirst()
    }

    override fun tick(now: Long): Boolean {
        val d = turnDeadline ?: return false
        if (now < d) return false
        endTurn()
        return true
    }

    private fun endTurn() {
        hotSeat?.let { turnsTaken = turnsTaken + HeadsUpTurn(it, got, passed) }
        // An unfinished word goes back for someone else.
        word?.let { if (running) deck.addLast(it) }
        seat++
        startedAt = null
        word = null
        got = emptyList()
        passed = emptyList()
    }

    /** The round is done for everyone once everyone has had their turn. */
    override fun hasAnswered(player: String) = hotSeat == null

    override fun points(): Map<String, Int> = turnsTaken.filter { it.got.isNotEmpty() }.associate { it.player to it.got.size }

    override fun questionView(): JsonObject = view(showWord = false)

    /** Everyone but the hot-seat player sees the word (watchers too: they're helping). */
    override fun questionViewFor(member: String?, isPlayer: Boolean) = view(showWord = member != null && member != hotSeat)

    private fun view(showWord: Boolean) = buildJsonObject {
        put("kind", content.kind)
        put("category", content.category)
        put("order", JsonArray(order.map(::JsonPrimitive)))
        put("seat", hotSeat)
        put("running", running)
        put("got", got.size)
        put("passed", passed.size)
        if (showWord && running) put("word", word)
        turnsTaken.lastOrNull()?.let { put("lastTurn", turnJson(it)) }
    }

    override fun ownAnswerView(player: String): JsonElement? = null

    override fun revealView(): JsonObject = buildJsonObject {
        put("kind", content.kind)
        put("turns", JsonArray(turnsTaken.map(::turnJson)))
    }

    private fun turnJson(t: HeadsUpTurn) = buildJsonObject {
        put("player", t.player)
        put("got", JsonArray(t.got.map(::JsonPrimitive)))
        put("passed", JsonArray(t.passed.map(::JsonPrimitive)))
    }
}
