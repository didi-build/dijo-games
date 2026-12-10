package build.didi.dijo.tv.core.game.md

/**
 * The syntax layer of Doot's Markdown game format (Doot `packages/games/src/markdown.ts`,
 * MIT, ported). It knows the shape of a game file, not what any block means:
 *
 * ```
 * # Game Title                 one title
 * description: ...             header fields, above the first round
 * players: 3-8                 (our addition: the player range for the launcher filter)
 *
 * ## guess                     each `## <kind>` heading starts a round of that block kind
 * prompt: Who painted this?    `key: value` lines are the round's fields
 * - Leonardo (correct)         `- item` lines, with optional `(flag, flag)` at the end
 * ```
 *
 * Turning a round's fields into block content is each block's job (`game/block`), so a new
 * block never changes this parser. Content decks (`## deck <id>`) are not supported yet and
 * are reported as warnings rather than half-handled.
 */
object MarkdownGame {
    /** Doot's shared prompt cap (`PROMPT_MAX` in its sdk), so a runaway prompt can't overflow the TV. */
    const val PROMPT_MAX = 400
    private const val DESCRIPTION_MAX = 300
    private const val MAX_TAGS = 8

    private val itemLine = Regex("""^[-*]\s+(.+)$""")
    private val trailingFlags = Regex("""\(([^)]*)\)\s*$""")
    private val fieldLine = Regex("""^([a-zA-Z][\w-]*)\s*:\s*(.*)$""")
    private val deckHeading = Regex("""^deck\s+(.+)$""", RegexOption.IGNORE_CASE)
    private val deckFields = setOf("draw", "pool", "bind")

    fun parse(markdown: String): GameSpec {
        var title = "Imported game"
        val header = linkedMapOf<String, String>()
        val rounds = mutableListOf<RawRound>()
        val warnings = mutableListOf<String>()
        var current: RoundBuilder? = null
        var inDeck: String? = null

        fun flush() {
            current?.let { rounds += it.build() }
            current = null
            inDeck = null
        }

        for (line in markdown.replace("\r\n", "\n").split('\n')) {
            val t = line.trim()
            if (t.isEmpty()) continue
            if (t.startsWith("## ")) {
                flush()
                val head = t.removePrefix("## ").trim()
                val deck = deckHeading.find(head)
                if (deck != null) {
                    inDeck = deck.groupValues[1].trim()
                    warnings += "Content decks aren't supported yet; deck \"$inDeck\" was skipped."
                } else {
                    current = RoundBuilder(head)
                }
                continue
            }
            if (t.startsWith("# ")) {
                flush()
                title = t.removePrefix("# ").trim().ifEmpty { title }
                continue
            }
            if (inDeck != null) continue // a deck's CSV rows

            val item = itemLine.find(t)
            if (item != null) {
                current?.let { it.items += parseItem(item.groupValues[1].trim()) }
                continue
            }
            val field = fieldLine.find(t) ?: continue
            val key = field.groupValues[1].lowercase()
            var value = field.groupValues[2].trim()
            if ((key == "prompt" || key == "voteprompt") && value.length > PROMPT_MAX) {
                warnings += "A $key was shortened to $PROMPT_MAX characters (it was ${value.length})."
                value = value.take(PROMPT_MAX)
            }
            val round = current
            if (round == null) {
                header[key] = value
            } else {
                if (key in deckFields) {
                    warnings += "Deck fields ($key) aren't supported yet; ignored on \"## ${round.heading}\"."
                    continue
                }
                round.fields[key] = value
            }
        }
        flush()

        if (rounds.isEmpty()) warnings += "No rounds found. Add at least one \"## <block>\" heading."
        return GameSpec(
            title = title,
            description = (header["description"] ?: header["desc"])?.take(DESCRIPTION_MAX),
            tags = header["tags"]?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }?.take(MAX_TAGS).orEmpty(),
            cover = header["cover"] ?: header["coverimage"] ?: header["cover-image"],
            players = header["players"]?.let(::parsePlayers),
            header = header,
            rounds = rounds,
            warnings = warnings,
        )
    }

    private fun parseItem(text: String): RawItem {
        val flag = trailingFlags.find(text) ?: return RawItem(text, emptyList())
        val flags = flag.groupValues[1].split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        return RawItem(text.substring(0, flag.range.first).trim(), flags)
    }

    /** `3-8`, `3–8`, `3 to 8`, `2+` (2 to [OPEN_MAX]) or a single number. Anything else: null. */
    fun parsePlayers(value: String): IntRange? {
        val v = value.trim()
        Regex("""^(\d+)\s*(?:-|–|to)\s*(\d+)$""", RegexOption.IGNORE_CASE).find(v)?.let {
            val (lo, hi) = it.destructured
            return (lo.toInt()..hi.toInt()).takeIf { r -> r.first >= 1 && r.last >= r.first }
        }
        Regex("""^(\d+)\s*\+$""").find(v)?.let { return it.groupValues[1].toInt()..OPEN_MAX }
        return v.toIntOrNull()?.takeIf { it >= 1 }?.let { it..it }
    }

    /** Upper bound used for an open-ended `players: 2+`. */
    const val OPEN_MAX = 16

    private class RoundBuilder(val heading: String) {
        val fields = linkedMapOf<String, String>()
        val items = mutableListOf<RawItem>()
        fun build() = RawRound(kind = normalizeKind(heading), heading = heading, fields = fields.toMap(), items = items.toList())
    }

    /** `## most likely`, `## most-likely` and `## MostLikely` all name the block `mostlikely`. */
    fun normalizeKind(heading: String) = heading.lowercase().replace(Regex("""[\s_-]+"""), "")
}

/** A parsed game file: header metadata plus its rounds, not yet interpreted by any block. */
data class GameSpec(
    val title: String,
    val description: String?,
    val tags: List<String>,
    val cover: String?,
    /** Player range from the `players:` header, or null when the file doesn't say. */
    val players: IntRange?,
    /** Every header field as written (lowercased keys), for anything not modelled above. */
    val header: Map<String, String>,
    val rounds: List<RawRound>,
    val warnings: List<String>,
)

/** One `## <kind>` section: its fields and list items, as written. */
data class RawRound(
    /** Normalized block kind (`mostlikely`), see [MarkdownGame.normalizeKind]. */
    val kind: String,
    /** The heading as written, for messages. */
    val heading: String,
    val fields: Map<String, String>,
    val items: List<RawItem>,
) {
    val labels: List<String> get() = items.map { it.label }.filter { it.isNotEmpty() }
}

/** A `- item` line: its label and any trailing `(flag, flag)`, lowercased. */
data class RawItem(val label: String, val flags: List<String>)
