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
}

/** One round's content, as authored. Safe to show on the TV only through [RoundPlay]. */
interface RoundContent {
    val kind: String
    val prompt: String
    /** Seconds to answer, or null for an untimed round. */
    val timerSeconds: Int?

    /** A fresh playing of this round, by the game's [players] (ids, in opt-in order). */
    fun play(players: List<String> = emptyList()): RoundPlay
}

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
}

/**
 * One playing of a round: holds the answers, keeps the answer key private until the reveal.
 * Answers arrive as JSON from phones; invalid ones are refused, never coerced.
 */
interface RoundPlay {
    val content: RoundContent

    /** Records (or replaces) [player]'s answer. False if the JSON isn't a valid answer. */
    fun answer(player: String, json: JsonElement): Boolean

    fun hasAnswered(player: String): Boolean

    /** Points each player earns in this round (players who earn nothing may be absent). */
    fun points(): Map<String, Int>

    /** What a phone may see while the round is open: the question, never the answer key. */
    fun questionView(): JsonObject

    /** [player]'s own answer, for their phone (null if they haven't answered). */
    fun ownAnswerView(player: String): JsonElement?

    /** Everything public at the reveal: the answer key, and who picked what. */
    fun revealView(): JsonObject
}

/** Doot's timer field: seconds, or `none`/`off`/`no`/`null` for untimed; anything else: the default. */
internal fun timerOf(value: String?, default: Int?): Int? {
    if (value.isNullOrBlank()) return default
    if (value.trim().lowercase() in setOf("none", "null", "off", "no")) return null
    return value.trim().toIntOrNull()?.takeIf { it >= 0 } ?: default
}

/** Doot's list rule: at least two options, else two placeholders. */
internal fun optionsOf(round: RawRound): List<String> = round.labels.takeIf { it.size >= 2 } ?: listOf("Option A", "Option B")
