package build.didi.dijo.tv.core.game.block

import build.didi.dijo.tv.core.game.md.RawRound
import build.didi.dijo.tv.core.game.night.Refusal
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * Telestrations (Doot's doodle-chain, D31). Everyone writes a word or phrase to start their
 * chain; chains then pass from phone to phone, drawn, guessed, drawn again, so that every chain
 * passes through everyone once and ends on a guess. In an even group you draw your own word
 * first; in an odd group it goes straight to the next person. Then the driver plays each chain
 * on the TV one step at a time, and everyone votes for its funniest moment: 1 point per vote.
 */
object TelestrationsBlock : Block {
    override val kind = "telestrations"
    override val fields = listOf(
        Field(Field.OPTIONS, "Suggestions", "Things to draw, one per line, offered to anyone stuck for a starting word.", FieldType.CHOICES),
        Field("writetimer", "Time to write", "Seconds to write your starting word or phrase.", FieldType.SECONDS, "45"),
        Field("drawtimer", "Time to draw", "Seconds for each drawing.", FieldType.SECONDS, "60"),
        Field("guesstimer", "Time to guess", "Seconds for each guess.", FieldType.SECONDS, "20"),
        Field("votetimer", "Time to vote", "Seconds to vote for each chain's funniest moment.", FieldType.SECONDS, "30"),
    )

    override fun content(round: RawRound, warnings: MutableList<String>) = TelestrationsContent(
        suggestions = round.labels.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy(::matchKey),
        writeSeconds = timerOf(round.fields["writetimer"], 45) ?: 45,
        drawSeconds = timerOf(round.fields["drawtimer"], 60) ?: 60,
        guessSeconds = timerOf(round.fields["guesstimer"], 20) ?: 20,
        voteSeconds = timerOf(round.fields["votetimer"], 30) ?: 30,
    )

    /** Empty (can't be played) with fewer than [SUGGESTIONS] suggestions. */
    override fun contents(round: RawRound, warnings: MutableList<String>): List<RoundContent> {
        val c = content(round, warnings)
        if (c.suggestions.size >= SUGGESTIONS) return listOf(c)
        warnings += "A ## telestrations round needs at least $SUGGESTIONS suggestions."
        return emptyList()
    }

    /** Suggestions shown at once (the phone offers more on request). */
    const val SUGGESTIONS = 3
    const val TEXT_MAX = 60
    const val NO_GUESS = "(no guess)"
}

data class TelestrationsContent(
    val suggestions: List<String>,
    val writeSeconds: Int,
    val drawSeconds: Int,
    val guessSeconds: Int,
    val voteSeconds: Int,
) : RoundContent {
    override val kind = TelestrationsBlock.kind
    override val prompt get() = "Telestrations"
    override val timerSeconds: Int? get() = null
    /** Once every chain has been shown and voted on, the scores show at once. */
    override val revealsWhenLocked get() = true
    override fun play(players: List<String>, previous: RoundPlay?) = play(PlayContext(players, previous))
    override fun play(context: PlayContext) = TelestrationsPlay(this, context.players, context.random, context.clock, context.driver)
}

/** One step of a chain: the starting word or a guess ([text]), or a drawing ([strokes]). */
data class ChainItem(val author: String, val text: String?, val strokes: List<Stroke>?) {
    val isDrawing: Boolean get() = strokes != null
}

enum class TelestrationsPhase { WRITE, DRAW, GUESS, SHOW, VOTE, RESULT, DONE }

/**
 * Answers, by phase: WRITE `{"text"}`; DRAW drawing answers (see [Sketch]) then `{"done": true}`;
 * GUESS `{"text"}`; SHOW and RESULT `{"next": true}` from the driver; VOTE `{"vote": <step>}`,
 * any step of the chain on show but your own.
 *
 * State changes replace whole values, so the TV (on its own thread) never sees one half-done.
 */
class TelestrationsPlay internal constructor(
    override val content: TelestrationsContent,
    /** The players, in opt-in order: chain i starts with order[i]'s word. */
    val order: List<String>,
    random: kotlin.random.Random,
    private val clock: () -> Long,
    private val driver: () -> String?,
) : RoundPlay {
    private val n = order.size
    private val even = n % 2 == 0
    /** Draw and guess steps after the writing: every chain passes through everyone once and ends on a guess. */
    val steps: Int = if (even) n else maxOf(n - 1, 0)
    /** Suggestions for anyone stuck for a starting word, in a fixed shuffled order. */
    val suggestions: List<String> = content.suggestions.shuffled(random)

    @Volatile var phase = TelestrationsPhase.WRITE; private set
    /** The draw or guess step under way (1-based; 0 while writing). */
    @Volatile var step = 0; private set
    @Volatile private var since = clock()
    @Volatile private var words = mapOf<String, String>()
    @Volatile private var sketches = mapOf<String, Sketch>()
    @Volatile private var guesses = mapOf<String, String>()
    /** Who has finished the current step. */
    @Volatile var done: Set<String> = emptySet(); private set
    /** Chain i belongs to order[i], in the order its steps were made. */
    @Volatile var chains: List<List<ChainItem>> = order.map { emptyList() }; private set
    /** The chain on show (SHOW, VOTE, RESULT) and how many of its steps are shown. */
    @Volatile var chainShown = 0; private set
    @Volatile var shown = 0; private set
    /** The current chain's votes: voter → step. */
    @Volatile var votes: Map<String, Int> = emptyMap(); private set
    /** Each chain's votes, once voting on it has closed. */
    @Volatile var chainVotes: List<Map<String, Int>> = emptyList(); private set
    @Volatile private var refusal: Refusal? = null

    /** The chain [player] works on at [s]. */
    fun chainOf(player: String, s: Int = step): Int = Math.floorMod(order.indexOf(player) - s + (if (even) 1 else 0), n)

    /** What [player] is drawing or guessing from now: the last step of their chain. */
    fun taskOf(player: String): ChainItem? = chains.getOrNull(chainOf(player))?.lastOrNull()

    override val turnDeadline: Long? get() = secondsFor(phase)?.let { since + it * 1000L }
    override val turnSeconds: Int? get() = secondsFor(phase)

    private fun secondsFor(p: TelestrationsPhase) = when (p) {
        TelestrationsPhase.WRITE -> content.writeSeconds
        TelestrationsPhase.DRAW -> content.drawSeconds
        TelestrationsPhase.GUESS -> content.guessSeconds
        TelestrationsPhase.VOTE -> content.voteSeconds
        else -> null
    }

    override fun answer(player: String, json: JsonElement): Boolean {
        refusal = null
        val obj = json as? JsonObject ?: return false
        if (player !in order) return false
        fun flag(name: String) = (obj[name] as? JsonPrimitive)?.booleanOrNull == true
        when (phase) {
            TelestrationsPhase.WRITE -> {
                words = words + (player to (textOf(obj, TelestrationsBlock.TEXT_MAX) ?: return false))
                done = words.keys
                if (done.size == n) endWriting()
            }
            TelestrationsPhase.DRAW -> {
                if (player in done) return false
                if (flag("done")) finish(player) else return sketches[player]?.apply(obj) == true
            }
            TelestrationsPhase.GUESS -> {
                if (player in done) return false
                guesses = guesses + (player to (textOf(obj, TelestrationsBlock.TEXT_MAX) ?: return false))
                finish(player)
            }
            TelestrationsPhase.SHOW, TelestrationsPhase.RESULT -> {
                if (!flag("next")) return false
                if (driver()?.let { it != player } == true) { refusal = Refusal.NOT_THE_DRIVER; return false }
                if (phase == TelestrationsPhase.SHOW) showMore() else nextChain()
            }
            TelestrationsPhase.VOTE -> {
                val i = (obj["vote"] as? JsonPrimitive)?.intOrNull ?: return false
                val item = chains[chainShown].getOrNull(i) ?: return false
                if (item.author == player) return false
                votes = votes + (player to i)
                if (order.all { it in votes || !canVote(it) }) closeVote()
            }
            TelestrationsPhase.DONE -> return false
        }
        return true
    }

    override fun whyRefused(json: JsonElement): Refusal? = refusal

    private fun canVote(player: String) = chains[chainShown].any { it.author != player }

    private fun finish(player: String) {
        done = done + player
        if (done.size == n) endStep()
    }

    /** Words not written in time come from the suggestions. */
    private fun endWriting() {
        var spare = suggestions.filter { s -> words.values.none { matchKey(it) == matchKey(s) } }
        chains = order.map { p ->
            val w = words[p] ?: spare.firstOrNull()?.also { spare = spare.drop(1) } ?: suggestions.first()
            listOf(ChainItem(p, w, null))
        }
        if (steps > 0) startStep(1) else startShow()
    }

    private fun startStep(s: Int) {
        step = s
        phase = if (s % 2 == 1) TelestrationsPhase.DRAW else TelestrationsPhase.GUESS
        sketches = order.associateWith { Sketch() }
        guesses = emptyMap()
        done = emptySet()
        since = clock()
    }

    /** Everyone's work goes onto the chain they had: a drawing as it stands, a missing guess as "(no guess)". */
    private fun endStep() {
        val drawing = phase == TelestrationsPhase.DRAW
        val added = order.associate { p ->
            chainOf(p) to if (drawing) ChainItem(p, null, sketches.getValue(p).strokes) else ChainItem(p, guesses[p] ?: TelestrationsBlock.NO_GUESS, null)
        }
        chains = chains.mapIndexed { c, items -> added[c]?.let { items + it } ?: items }
        if (step < steps) startStep(step + 1) else startShow()
    }

    private fun startShow() {
        phase = TelestrationsPhase.SHOW
        chainShown = 0
        shown = 1
        done = emptySet()
    }

    /** One more step of the chain; once it's all shown, the vote on it. */
    private fun showMore() {
        if (shown < chains[chainShown].size) { shown++; return }
        phase = TelestrationsPhase.VOTE
        votes = emptyMap()
        since = clock()
    }

    private fun closeVote() {
        chainVotes = chainVotes + listOf(votes)
        phase = TelestrationsPhase.RESULT
    }

    private fun nextChain() {
        if (chainShown + 1 < n) {
            chainShown++
            shown = 1
            phase = TelestrationsPhase.SHOW
        } else {
            phase = TelestrationsPhase.DONE
        }
    }

    override fun tick(now: Long): Boolean {
        val d = turnDeadline ?: return false
        if (now < d) return false
        when (phase) {
            TelestrationsPhase.WRITE -> endWriting()
            TelestrationsPhase.DRAW, TelestrationsPhase.GUESS -> endStep()
            TelestrationsPhase.VOTE -> closeVote()
            else -> return false
        }
        return true
    }

    /** The round is done for everyone once every chain has been shown and voted on. */
    override fun hasAnswered(player: String) = phase == TelestrationsPhase.DONE

    /** 1 point per vote, to whoever made the step voted for. */
    override fun points(): Map<String, Int> {
        val pts = linkedMapOf<String, Int>()
        chainVotes.forEachIndexed { c, v -> v.values.forEach { i -> chains[c].getOrNull(i)?.author?.let { pts[it] = (pts[it] ?: 0) + 1 } } }
        return pts
    }

    /** The step(s) of chain [c] with the most votes. */
    fun winners(c: Int): List<Int> {
        val tally = chainVotes.getOrNull(c)?.values?.groupingBy { it }?.eachCount().orEmpty()
        val top = tally.values.maxOrNull() ?: return emptyList()
        return tally.filterValues { it == top }.keys.sorted()
    }

    override fun questionView(): JsonObject = view(null)
    override fun questionViewFor(member: String?, isPlayer: Boolean) = view(member.takeIf { isPlayer && it in order })

    /** What [me]'s phone sees: their own task while chains go round; each chain once it's on show. */
    private fun view(me: String?) = buildJsonObject {
        put("kind", content.kind)
        put("phase", phase.name.lowercase())
        put("order", JsonArray(order.map(::JsonPrimitive)))
        put("step", step)
        put("steps", steps)
        put("done", JsonArray(done.map(::JsonPrimitive)))
        when (phase) {
            TelestrationsPhase.WRITE -> if (me != null) {
                put("suggestions", JsonArray(suggestions.take(12).map(::JsonPrimitive)))
                words[me]?.let { put("mine", it) }
            }
            TelestrationsPhase.DRAW, TelestrationsPhase.GUESS -> if (me != null) taskOf(me)?.let { t ->
                put("from", t.author)
                if (t.isDrawing) put("strokes", Drawing.json(t.strokes!!)) else put("prompt", t.text)
                guesses[me]?.let { put("mine", it) }
                // Their own drawing so far, so a phone that reloaded carries on from it.
                if (phase == TelestrationsPhase.DRAW) sketches[me]?.strokes?.takeIf { it.isNotEmpty() }?.let { put("drawn", Drawing.json(it)) }
            }
            TelestrationsPhase.SHOW -> {
                put("owner", order[chainShown])
                put("chain", chainShown)
                put("shown", shown)
                put("total", chains[chainShown].size)
            }
            TelestrationsPhase.VOTE, TelestrationsPhase.RESULT -> {
                put("owner", order[chainShown])
                put("chain", chainShown)
                put("items", itemsJson(chains[chainShown]))
                me?.let { m -> votes[m]?.let { put("myVote", it) } }
                if (phase == TelestrationsPhase.RESULT) {
                    put("winners", JsonArray(winners(chainShown).map(::JsonPrimitive)))
                    putJsonObject("votes") { chainVotes.lastOrNull().orEmpty().forEach { (who, i) -> put(who, i) } }
                }
            }
            TelestrationsPhase.DONE -> {}
        }
    }

    private fun itemsJson(items: List<ChainItem>) = JsonArray(items.map { it ->
        buildJsonObject {
            put("author", it.author)
            if (it.isDrawing) put("strokes", Drawing.json(it.strokes!!)) else put("text", it.text)
        }
    })

    override fun ownAnswerView(player: String): JsonElement? = null

    override fun revealView(): JsonObject = buildJsonObject {
        put("kind", content.kind)
        put("points", JsonObject(points().mapValues { JsonPrimitive(it.value) }))
    }
}
