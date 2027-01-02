package build.didi.dijo.tv.core.game.block

import build.didi.dijo.tv.core.game.md.RawRound
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * A round kind (Doot's "block"): `guess`, `poll`, ... Each block turns a Markdown round into
 * content with Doot's defaults, and starts a fresh [RoundPlay] for each time that round is
 * played. Blocks know nothing about players joining, phones or the TV.
 */
interface Block {
    /** The normalized `## heading` this block answers to. */
    val kind: String

    /** What a game author fills in for this block, in order (D25): the game builder's form. */
    val fields: List<Field>

    /** Content for one Markdown round. Problems the author should fix go into [warnings]. */
    fun content(round: RawRound, warnings: MutableList<String>): RoundContent

    /**
     * The steps one Markdown round plays as: usually just [content]; `## quip` is a writing
     * step then a vote on what was written. Empty means this round can't be played (yet).
     */
    fun contents(round: RawRound, warnings: MutableList<String>): List<RoundContent> = listOf(content(round, warnings))
}

/** One round's content, as authored. Safe to show on the TV only through [RoundPlay]. */
interface RoundContent {
    val kind: String
    val prompt: String
    /** Seconds to answer, or null for an untimed round. */
    val timerSeconds: Int?

    /**
     * True for a step that continues the round before it (a vote on what was just written):
     * it shares that round's number, and its play is given the previous play.
     */
    val followsPrevious: Boolean get() = false

    /** False for a step players don't count as a round (the Input round's writing). */
    val countsAsRound: Boolean get() = true

    /** True for a step with nothing secret to hold back: once answers close, it shows at once. */
    val revealsWhenLocked: Boolean get() = false

    /** True for a step with nothing to reveal: once answers close, the next step opens. */
    val advancesWhenLocked: Boolean get() = false

    /** How a game with `rounds:` remembers having dealt this round (D32): its question, unless it says otherwise. */
    val memoryKey: String get() = prompt

    /**
     * A fresh playing of this round, by the game's [players] (ids, in opt-in order).
     * [previous] is the previous step's play, for steps that [followsPrevious].
     */
    fun play(players: List<String> = emptyList(), previous: RoundPlay? = null): RoundPlay

    /** A fresh playing with everything the session knows; turn-taking rounds need more than the players. */
    fun play(context: PlayContext): RoundPlay = play(context.players, context.previous)
}

/** What a play is started with (D31). */
class PlayContext(
    /** The game's players, in opt-in order. */
    val players: List<String>,
    /** The previous step's play, for steps that [RoundContent.followsPrevious]. */
    val previous: RoundPlay? = null,
    /** For anything picked at random (an imposter, a target, the order of words). */
    val random: kotlin.random.Random = kotlin.random.Random.Default,
    /** The session's clock (epoch ms), for timers inside a round. */
    val clock: () -> Long = { 0L },
    /** How many rounds of this kind were played before this one: whose turn it is. */
    val turn: Int = 0,
    /** What each player wrote in the game's Input rounds so far (never shown with its author). */
    val playerWords: Map<String, List<String>> = emptyMap(),
    /** Who's driving now (moves a turn-taking round on between its steps). */
    val driver: () -> String? = { null },
    /** Every play revealed so far this game, in order (an escape game's corridor is built from them). */
    val revealed: List<RoundPlay> = emptyList(),
)

/**
 * One thing an author fills in for a block, described well enough to build a form from (D25):
 * the Markdown field it becomes, a plain label and help line, and its default.
 */
data class Field(
    /** The Markdown field (`prompt:`), or [OPTIONS] for the round's list items. */
    val name: String,
    val label: String,
    val help: String,
    val type: FieldType,
    /** Shown when the author leaves it empty (null: nothing). */
    val default: String? = null,
) {
    companion object {
        /** The list items under the heading (`- Saturn (correct)`). */
        const val OPTIONS = "options"
    }
}

enum class FieldType {
    /** A short line of text. */
    TEXT,
    /** Seconds, or off for an untimed round. */
    SECONDS,
    /** Answer choices, at least two. */
    CHOICES,
    /** Answer choices where exactly one is marked right. */
    CHOICES_WITH_ANSWER,
    /** A whole number (e.g. a character limit). */
    NUMBER,
}

/**
 * One playing of a round: holds the answers, keeps the answer key private until the reveal.
 * Answers arrive as JSON from phones; invalid ones are refused, never coerced.
 */
interface RoundPlay {
    val content: RoundContent

    /** Records (or replaces) [player]'s answer. False if the JSON isn't a valid answer. */
    fun answer(player: String, json: JsonElement): Boolean

    /** Why [json] was refused, when there's something more useful to say than "invalid". */
    fun whyRefused(json: JsonElement): build.didi.dijo.tv.core.game.night.Refusal? = null

    fun hasAnswered(player: String): Boolean

    /** Points each player earns in this round (players who earn nothing may be absent). */
    fun points(): Map<String, Int>

    /** What a phone may see while the round is open: the question, never the answer key. */
    fun questionView(): JsonObject

    /**
     * What [member]'s phone may see: the same for everyone, except in rounds where some phones
     * hold a secret (the word, the target) that others mustn't see. [isPlayer] is false for watchers.
     */
    fun questionViewFor(member: String?, isPlayer: Boolean): JsonObject = questionView()

    /** A timer inside the round (a hot-seat turn, one player's clue): when it ends, or null. */
    val turnDeadline: Long? get() = null

    /** The full length of [turnDeadline]'s timer, in seconds. */
    val turnSeconds: Int? get() = null

    /** Time passing inside the round. True if anything changed. */
    fun tick(now: Long): Boolean = false

    /** Answers have closed (time ran out, everyone answered, or the driver closed them). */
    fun closed() {}

    /** [player]'s own answer, for their phone (null if they haven't answered). */
    fun ownAnswerView(player: String): JsonElement?

    /** Everything public at the reveal: the answer key, and who picked what. */
    fun revealView(): JsonObject

    /** True for a step with nobody to play it (a Lock when everyone was right): the game moves straight past it. */
    val skip: Boolean get() = false

    /** True once this step, revealed, ends the game early (someone escaped). [revealed] includes this play. */
    fun endsGame(revealed: List<RoundPlay>): Boolean = false
}

/** Doot's timer field: seconds, or `none`/`off`/`no`/`null` for untimed; anything else: the default. */
internal fun timerOf(value: String?, default: Int?): Int? {
    if (value.isNullOrBlank()) return default
    if (value.trim().lowercase() in setOf("none", "null", "off", "no")) return null
    return value.trim().toIntOrNull()?.takeIf { it >= 0 } ?: default
}

/** Doot's list rule: at least two options, else two placeholders. */
internal fun optionsOf(round: RawRound): List<String> = round.labels.takeIf { it.size >= 2 } ?: listOf("Option A", "Option B")

/** Doot's answer matching: capitals, accents, punctuation, spacing and a leading the/a/an don't count. */
fun matchKey(text: String): String {
    val folded = java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")
    return folded.lowercase().replace(Regex("[^\\p{L}\\p{N}\\s]"), " ").replace(Regex("\\s+"), " ").trim()
        .replace(Regex("^(the|a|an)\\s+"), "")
}

/** A typed answer: `{"text": "..."}`, trimmed, not empty, at most [maxLength] characters. */
internal fun textOf(json: kotlinx.serialization.json.JsonElement, maxLength: Int): String? {
    val raw = (json as? JsonObject)?.get("text") as? kotlinx.serialization.json.JsonPrimitive ?: return null
    if (!raw.isString) return null
    return raw.content.trim().replace(Regex("\\s+"), " ").takeIf { it.isNotEmpty() && it.length <= maxLength }
}

/** Doot's number fields: a positive whole number up to [max], else [default]. */
internal fun lengthOf(value: String?, default: Int, max: Int): Int =
    value?.trim()?.toIntOrNull()?.takeIf { it > 0 }?.coerceAtMost(max) ?: default

/** A piece of a written answer; [filled] marks words a player typed into a template's blank. */
data class Segment(val text: String, val filled: Boolean = false)

fun List<Segment>.joined(): String = joinToString("") { it.text }

/** A writing step's result, for the vote after it: what each player wrote, in parts. */
interface Writing {
    val written: Map<String, List<Segment>>
}

/** One answer up for a vote. [author] is withheld until the reveal (null: the real answer). */
data class Entry(val text: String, val author: String?, val segments: List<Segment> = listOf(Segment(text)))

/** Entries in a fixed order that doesn't give away who wrote them (not the order written). */
internal fun shuffled(entries: List<Entry>): List<Entry> = entries.sortedBy { (it.text.lowercase() + "\u0000" + it.author).hashCode() }
