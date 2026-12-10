package build.didi.dijo.tv.core.game.block

import build.didi.dijo.tv.core.game.md.RawRound
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Doot's `## fill` (D29): everyone fills a template's {blanks}, then the room judges.
 * - Mad Libs (default): the blanks are filled blind, then everyone votes for the funniest
 *   story (Quip Clash's vote: not your own, 1 point per vote).
 * - Split the Room (`split: true`): everyone finishes the same dilemma, seeing it; then
 *   everyone votes yes or no on every dilemma but their own, and authors score up to 3
 *   points for splitting the room close to 50/50.
 */
object FillBlock : Block {
    override val kind = "fill"
    override val fields = listOf(
        Field("template", "The story", "Write it with {blanks} in curly brackets, e.g. At my wedding, the {animal} ate all the {food}.", FieldType.TEXT, "The {noun} went to the {place}."),
        Field(Field.OPTIONS, "Hints for the blanks", "Optional, one per blank: what players are asked for, e.g. animal: An animal.", FieldType.CHOICES),
        Field("split", "Split the Room", "On: players finish a dilemma and the room votes yes or no on each. Off: Mad Libs.", FieldType.TEXT),
        Field("maxlength", "Longest answer", "Most characters per blank.", FieldType.NUMBER, "30"),
        Field("timer", "Time to fill in", "Seconds to fill the blanks. Turn off for an untimed round.", FieldType.SECONDS, "75"),
        Field("voteprompt", "Vote question", "Shown while everyone votes.", FieldType.TEXT),
        Field("votetimer", "Time to vote", "Seconds to vote. Turn off for an untimed vote.", FieldType.SECONDS, "30"),
    )

    private val BLANK = Regex("""\{(\w+)\}""")
    private val HINT = Regex("""^(\w+)\s*[:=]\s*(.+)$""")

    override fun content(round: RawRound, warnings: MutableList<String>) = write(round)

    override fun contents(round: RawRound, warnings: MutableList<String>): List<RoundContent> {
        val write = write(round)
        val vote = if (write.split) {
            SplitVoteContent(write.prompt, round.fields["voteprompt"] ?: "Would you? Vote yes or no on each", timerOf(round.fields["votetimer"], 40))
        } else {
            QuipVoteContent(storyStart(write.template), round.fields["voteprompt"] ?: "Funniest story wins", timerOf(round.fields["votetimer"], 30))
        }
        return listOf(write, vote)
    }

    private fun write(round: RawRound): FillWriteContent {
        val template = round.fields["template"] ?: "The {noun} went to the {place}."
        // A hint's own brackets ("A food (more than one)") are read as item flags, so put them back.
        val hints = round.items.map { it.label + it.flags.joinToString("") { f -> " ($f)" } }
            .mapNotNull { HINT.find(it.trim()) }.associate { it.groupValues[1] to it.groupValues[2].trim() }
        val ids = BLANK.findAll(template).map { it.groupValues[1] }.distinct().toList().ifEmpty { listOf("noun", "place") }
        val split = round.fields["split"]?.trim()?.lowercase() in setOf("true", "yes", "on", "1") || round.fields["mode"]?.trim()?.lowercase() == "split"
        return FillWriteContent(
            prompt = if (split) BLANK.replace(template, "___") else round.fields["prompt"] ?: "Fill in the blanks (no peeking at the story!)",
            template = template,
            blanks = ids.map { Blank(it, hints[it] ?: pretty(it)) },
            maxLength = lengthOf(round.fields["maxlength"], if (split) 60 else 30, 60),
            timerSeconds = timerOf(round.fields["timer"], 75),
            split = split,
        )
    }

    /** "At my wedding, the {animal}…" → "At my wedding…" (what the TV shows above the stories). */
    private fun storyStart(template: String): String {
        val head = template.substringBefore('{').trim()
        val clause = head.substringBefore(',').substringBefore(';').trim().trimEnd(':')
        val start = clause.takeIf { it.split(' ').size >= 2 } ?: head.trimEnd(',', ';', ':', ' ')
        return if (start.split(' ').size >= 2) "$start…" else "Funniest story wins"
    }

    private fun pretty(id: String) = id.replace('_', ' ').replaceFirstChar { it.uppercase() }

    internal fun render(template: String, values: Map<String, String>): List<Segment> {
        val out = mutableListOf<Segment>()
        var at = 0
        BLANK.findAll(template).forEach { m ->
            if (m.range.first > at) out += Segment(template.substring(at, m.range.first))
            out += Segment(values[m.groupValues[1]].orEmpty(), filled = true)
            at = m.range.last + 1
        }
        if (at < template.length) out += Segment(template.substring(at))
        return out
    }
}

/** One blank: its {id} in the template and what players are asked for. */
data class Blank(val id: String, val label: String)

/** The filling step. Mad Libs keeps the story secret until the vote; Split the Room shows it. */
data class FillWriteContent(
    override val prompt: String,
    val template: String,
    val blanks: List<Blank>,
    val maxLength: Int,
    override val timerSeconds: Int?,
    val split: Boolean,
) : RoundContent {
    override val kind = FillBlock.kind
    override val advancesWhenLocked get() = true
    override fun play(players: List<String>, previous: RoundPlay?) = FillWritePlay(this)
}

class FillWritePlay internal constructor(override val content: FillWriteContent) : RoundPlay, Writing {
    private val values = linkedMapOf<String, Map<String, String>>()

    override val written: Map<String, List<Segment>> get() = values.mapValues { FillBlock.render(content.template, it.value) }

    /** `{"values": {"animal": "goose", ...}}`, every blank filled. */
    override fun answer(player: String, json: JsonElement): Boolean {
        val given = (json as? JsonObject)?.get("values") as? JsonObject ?: return false
        val filled = content.blanks.associate { b ->
            val v = (given[b.id] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()?.replace(Regex("\\s+"), " ")
            if (v.isNullOrEmpty() || v.length > content.maxLength) return false
            b.id to v
        }
        values[player] = filled
        return true
    }

    override fun hasAnswered(player: String) = player in values
    override fun points(): Map<String, Int> = emptyMap()

    override fun questionView(): JsonObject = buildJsonObject {
        put("kind", content.kind)
        put("prompt", content.prompt)
        put("split", content.split)
        put("blanks", JsonArray(content.blanks.map { b -> buildJsonObject { put("id", b.id); put("label", b.label) } }))
        put("maxLength", content.maxLength)
        // Mad Libs are filled blind: the template only goes out for Split the Room.
        if (content.split) put("template", content.template)
    }

    override fun ownAnswerView(player: String): JsonElement? =
        values[player]?.let { v -> buildJsonObject { put("values", JsonObject(v.mapValues { JsonPrimitive(it.value) })) } }

    override fun revealView(): JsonObject = buildJsonObject { put("kind", content.kind) }
}

/** Split the Room's vote: every dilemma at once, yes or no, never on your own. */
data class SplitVoteContent(
    /** The dilemma with a blank: "Would you ___ for a million dollars?". */
    override val prompt: String,
    val votePrompt: String,
    override val timerSeconds: Int?,
) : RoundContent {
    override val kind = "split"
    override val followsPrevious get() = true
    override fun play(players: List<String>, previous: RoundPlay?) = SplitVotePlay(this, (previous as? Writing)?.written.orEmpty())
}

class SplitVotePlay internal constructor(override val content: SplitVoteContent, written: Map<String, List<Segment>>) : RoundPlay {
    val entries: List<Entry> = shuffled(written.map { (who, parts) -> Entry(parts.joined(), who, parts) })
    private val votes = linkedMapOf<String, Map<Int, Boolean>>()

    /** `{"votes": {"0": "yes", "2": "no"}}`: any of the dilemmas but your own; replaces your earlier votes. */
    override fun answer(player: String, json: JsonElement): Boolean {
        val given = (json as? JsonObject)?.get("votes") as? JsonObject ?: return false
        val parsed = given.entries.associate { (k, v) ->
            val i = k.toIntOrNull()?.takeIf { it in entries.indices && entries[it].author != player } ?: return false
            val yes = when ((v as? JsonPrimitive)?.contentOrNull) { "yes" -> true; "no" -> false; else -> return false }
            i to yes
        }
        votes[player] = parsed
        return true
    }

    /** Voted on every dilemma but their own. */
    override fun hasAnswered(player: String): Boolean {
        val mine = votes[player].orEmpty()
        return entries.indices.all { i -> entries[i].author == player || i in mine }
    }

    fun yesOf(i: Int): List<String> = votes.filterValues { it[i] == true }.keys.toList()
    fun noOf(i: Int): List<String> = votes.filterValues { it[i] == false }.keys.toList()

    /** Up to [MAX_POINTS], the closer the room landed to 50/50 (Doot's closeness, scaled). */
    fun pointsFor(i: Int): Int {
        val yes = yesOf(i).size
        val total = yes + noOf(i).size
        if (total == 0) return 0
        val closeness = (1 - abs(yes.toDouble() / total - 0.5) * 2).coerceAtLeast(0.0)
        return (closeness * MAX_POINTS).roundToInt()
    }

    override fun points(): Map<String, Int> = entries.indices.associate { entries[it].author!! to pointsFor(it) }

    override fun questionView(): JsonObject = buildJsonObject {
        put("kind", content.kind)
        put("prompt", content.prompt)
        put("votePrompt", content.votePrompt)
        put("options", JsonArray(entries.map { JsonPrimitive(it.text) }))
        storiesJson(entries)?.let { put("stories", it) }
    }

    override fun ownAnswerView(player: String): JsonElement? {
        val own = entries.indexOfFirst { it.author == player }.takeIf { it >= 0 }
        val mine = votes[player]
        if (own == null && mine == null) return null
        return buildJsonObject {
            own?.let { put("own", it) }
            mine?.let { m -> put("votes", JsonObject(m.entries.associate { (i, yes) -> "$i" to JsonPrimitive(if (yes) "yes" else "no") })) }
        }
    }

    override fun revealView(): JsonObject = buildJsonObject {
        put("kind", content.kind)
        put("entries", JsonArray(entries.indices.map { i ->
            buildJsonObject {
                put("text", entries[i].text)
                put("author", entries[i].author)
                put("yes", JsonArray(yesOf(i).map(::JsonPrimitive)))
                put("no", JsonArray(noOf(i).map(::JsonPrimitive)))
                put("points", pointsFor(i))
            }
        }))
        storiesJson(entries)?.let { put("stories", it) }
    }

    companion object {
        const val MAX_POINTS = 3
    }
}
