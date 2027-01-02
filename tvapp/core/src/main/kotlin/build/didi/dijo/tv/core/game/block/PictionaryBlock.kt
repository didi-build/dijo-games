package build.didi.dijo.tv.core.game.block

import build.didi.dijo.tv.core.game.md.RawRound
import build.didi.dijo.tv.core.game.night.Refusal
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

/**
 * Pictionary (ours, `## pictionary`, D31). One round: everyone draws once, in opt-in order.
 * The drawer picks 1 of 3 words (the players' Input-round words mixed with the round's own,
 * never their own), then draws live on the TV for [PictionaryContent.drawSeconds]. Everyone
 * else guesses on their phone, as often as they like. Several can get it: 3 points for the
 * first, 2 for the second, 1 after that; the drawer gets 1 per player who got it. The turn
 * ends when time runs out or everyone has it.
 */
object PictionaryBlock : Block {
    override val kind = "pictionary"
    override val fields = listOf(
        Field(Field.OPTIONS, "Words", "Things to draw, one per line. Mixed with what players write in an Input round.", FieldType.CHOICES),
        Field("timer", "Time to draw", "Seconds each player has to draw.", FieldType.SECONDS, "60"),
        Field("choosetimer", "Time to pick a word", "Seconds the drawer has to pick 1 of 3 words.", FieldType.SECONDS, "15"),
    )

    override fun content(round: RawRound, warnings: MutableList<String>) = PictionaryContent(
        words = round.labels.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy(::matchKey),
        drawSeconds = timerOf(round.fields["timer"], 60) ?: 60,
        chooseSeconds = timerOf(round.fields["choosetimer"], 15) ?: 15,
    )

    /** Empty (can't be played) with fewer than [OPTIONS] words of its own. */
    override fun contents(round: RawRound, warnings: MutableList<String>): List<RoundContent> {
        val c = content(round, warnings)
        if (c.words.size >= OPTIONS) return listOf(c)
        warnings += "A ## pictionary round needs at least $OPTIONS words."
        return emptyList()
    }

    const val OPTIONS = 3
    /** Most player-written words among a drawer's [OPTIONS]. */
    const val FROM_PLAYERS = 2
    const val GUESS_MAX = 40
    /** Wrong guesses kept per turn (the TV shows the latest). */
    const val WRONG_KEPT = 30

    /** Points for the [place]th right guess (0 = first). */
    fun guessPoints(place: Int) = when (place) { 0 -> 3; 1 -> 2; else -> 1 }
}

data class PictionaryContent(val words: List<String>, val drawSeconds: Int, val chooseSeconds: Int) : RoundContent {
    override val kind = PictionaryBlock.kind
    override val prompt get() = "Pictionary"
    override val timerSeconds: Int? get() = null
    /** When everyone has drawn, the round's summary shows at once. */
    override val revealsWhenLocked get() = true
    override fun play(players: List<String>, previous: RoundPlay?) = play(PlayContext(players, previous))
    override fun play(context: PlayContext) = PictionaryPlay(this, context.players, context.playerWords, context.random, context.clock)
}

/** A word a drawer can pick; [byPlayer] says it came from the Input round (never who wrote it). */
data class WordOption(val word: String, val byPlayer: Boolean)

/** A wrong guess, shown on the TV with who made it. */
data class WrongGuess(val player: String, val text: String)

/** One finished turn: the word, who got it in order, and the drawing. */
data class PictionaryTurn(val drawer: String, val word: String?, val got: List<String>, val strokes: List<Stroke>) {
    val points: Map<String, Int>
        get() = got.withIndex().associate { (i, who) -> who to PictionaryBlock.guessPoints(i) } + (drawer to got.size)
}

/**
 * Answers: the drawer `{"pick": 0..2}` while choosing, then drawing answers (see [Sketch]);
 * everyone else `{"text": "..."}` guesses while the drawing is on. Anyone but the drawer may
 * `{"skip": true}` a drawer who hasn't picked a word yet (they left, or aren't ready).
 *
 * State changes replace whole values, so the TV (on its own thread) never sees one half-done.
 */
class PictionaryPlay internal constructor(
    override val content: PictionaryContent,
    /** Drawing order: the game's players, in opt-in order. */
    val order: List<String>,
    private val playerWords: Map<String, List<String>>,
    private val random: kotlin.random.Random,
    private val clock: () -> Long,
) : RoundPlay {
    @Volatile private var seat = 0
    @Volatile private var since = clock()
    @Volatile private var used = setOf<String>()
    @Volatile private var refusal: Refusal? = null

    /** The drawer's three words while they choose (empty while drawing). */
    @Volatile var options: List<WordOption> = emptyList(); private set
    /** The word being drawn (null while choosing). Never on the TV before the turn ends. */
    @Volatile var word: String? = null; private set
    /** The drawing so far. */
    @Volatile var sketch = Sketch(); private set
    /** Who got it this turn, in order. */
    @Volatile var got: List<String> = emptyList(); private set
    /** This turn's wrong guesses, oldest first. */
    @Volatile var wrong: List<WrongGuess> = emptyList(); private set
    @Volatile var turns: List<PictionaryTurn> = emptyList(); private set

    /** Who's drawing, or picking a word (null once everyone has drawn). */
    val drawer: String? get() = order.getOrNull(seat)
    val drawing: Boolean get() = word != null

    init { offerWords() }

    override val turnDeadline: Long? get() = drawer?.let { since + (if (drawing) content.drawSeconds else content.chooseSeconds) * 1000L }
    override val turnSeconds: Int get() = if (drawing) content.drawSeconds else content.chooseSeconds

    /** Three words for the drawer: up to [PictionaryBlock.FROM_PLAYERS] written by others, the rest the round's own. */
    private fun offerWords() {
        val d = drawer ?: return
        fun fresh(w: String) = matchKey(w) !in used
        val theirs = playerWords.filterKeys { it != d }.values.flatten().filter(::fresh).distinctBy(::matchKey)
        val mine = playerWords[d].orEmpty().map(::matchKey).toSet()
        val fromPlayers = theirs.filter { matchKey(it) !in mine }.shuffled(random)
        val builtIn = content.words.filter(::fresh).filter { matchKey(it) !in mine }.shuffled(random)
        val picks = fromPlayers.take(PictionaryBlock.FROM_PLAYERS).map { WordOption(it, true) }
        val fill = builtIn.filter { b -> picks.none { matchKey(it.word) == matchKey(b) } }.map { WordOption(it, false) }
        // Past the round's own words (a long game), fall back on any word not used yet.
        val spare = (fromPlayers.drop(PictionaryBlock.FROM_PLAYERS).map { WordOption(it, true) } + content.words.map { WordOption(it, false) })
        options = (picks + fill + spare).distinctBy { matchKey(it.word) }.take(PictionaryBlock.OPTIONS).shuffled(random)
        since = clock()
    }

    override fun answer(player: String, json: JsonElement): Boolean {
        refusal = null
        val obj = json as? JsonObject ?: return false
        val d = drawer ?: return false
        if ((obj["skip"] as? JsonPrimitive)?.booleanOrNull == true) {
            if (drawing || player == d) return false
            endTurn()
            return true
        }
        if (player == d) {
            if (!drawing) {
                val i = (obj["pick"] as? JsonPrimitive)?.intOrNull ?: return false
                pick(options.getOrNull(i) ?: return false)
                return true
            }
            return sketch.apply(obj) == true
        }
        if (!drawing) { refusal = Refusal.NOT_YOUR_TURN; return false }
        if (player in got) return false
        val guess = textOf(obj, PictionaryBlock.GUESS_MAX) ?: return false
        if (matchKey(guess) == matchKey(word!!)) {
            got = got + player
            if (order.all { it == d || it in got }) endTurn()
        } else {
            wrong = (wrong + WrongGuess(player, guess)).takeLast(PictionaryBlock.WRONG_KEPT)
        }
        return true
    }

    override fun whyRefused(json: JsonElement): Refusal? = refusal

    private fun pick(option: WordOption) {
        word = option.word
        used = used + matchKey(option.word)
        options = emptyList()
        since = clock()
    }

    override fun tick(now: Long): Boolean {
        val d = turnDeadline ?: return false
        if (now < d) return false
        // Out of time drawing: the turn ends. Out of time choosing: the first word is picked for them.
        if (drawing) endTurn() else options.firstOrNull()?.let(::pick) ?: endTurn()
        return true
    }

    private fun endTurn() {
        drawer?.let { turns = turns + PictionaryTurn(it, word, got, sketch.strokes) }
        seat++
        word = null
        sketch = Sketch()
        got = emptyList()
        wrong = emptyList()
        offerWords()
    }

    /** The round is done for everyone once everyone has drawn. */
    override fun hasAnswered(player: String) = drawer == null

    override fun points(): Map<String, Int> {
        val pts = linkedMapOf<String, Int>()
        turns.forEach { t -> t.points.forEach { (who, n) -> if (n > 0) pts[who] = (pts[who] ?: 0) + n } }
        return pts
    }

    override fun questionView(): JsonObject = view(null)

    override fun questionViewFor(member: String?, isPlayer: Boolean) = view(member.takeIf { isPlayer })

    /**
     * What [me]'s phone sees. The drawer sees their options, then their word; a player who got
     * it sees the word too. Nobody else does, and no phone gets the drawing (it's on the TV).
     */
    private fun view(me: String?) = buildJsonObject {
        put("kind", content.kind)
        put("order", JsonArray(order.map(::JsonPrimitive)))
        put("drawer", drawer)
        put("drawing", drawing)
        put("got", JsonArray(got.map(::JsonPrimitive)))
        if (me != null && me == drawer) {
            if (drawing) put("word", word) else put("options", JsonArray(options.map { o -> buildJsonObject { put("word", o.word); put("byPlayer", o.byPlayer) } }))
            // Their drawing so far, so a phone that reloaded carries on from it.
            if (drawing) sketch.strokes.takeIf { it.isNotEmpty() }?.let { put("drawn", Drawing.json(it)) }
            put("guesses", JsonArray(wrong.takeLast(6).map { g -> buildJsonObject { put("player", g.player); put("text", g.text) } }))
        } else if (me != null && me in got) {
            put("word", word)
            put("place", got.indexOf(me))
            put("points", PictionaryBlock.guessPoints(got.indexOf(me)))
        } else if (me != null) {
            put("mine", JsonArray(wrong.filter { it.player == me }.map { JsonPrimitive(it.text) }))
        }
        turns.lastOrNull()?.let { put("lastTurn", turnJson(it)) }
    }

    override fun ownAnswerView(player: String): JsonElement? = null

    override fun revealView(): JsonObject = buildJsonObject {
        put("kind", content.kind)
        put("turns", JsonArray(turns.map(::turnJson)))
    }

    private fun turnJson(t: PictionaryTurn) = buildJsonObject {
        put("drawer", t.drawer)
        put("word", t.word)
        put("got", JsonArray(t.got.map(::JsonPrimitive)))
        putPoints(t.points)
    }

    private fun JsonObjectBuilder.putPoints(points: Map<String, Int>) =
        put("points", JsonObject(points.mapValues { JsonPrimitive(it.value) }))
}
