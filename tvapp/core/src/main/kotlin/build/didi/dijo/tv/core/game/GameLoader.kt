package build.didi.dijo.tv.core.game

import build.didi.dijo.tv.core.game.block.Block
import build.didi.dijo.tv.core.game.block.FillBlock
import build.didi.dijo.tv.core.game.block.GuessBlock
import build.didi.dijo.tv.core.game.block.GuessContent
import build.didi.dijo.tv.core.game.block.HivemindBlock
import build.didi.dijo.tv.core.game.block.HeadsUpBlock
import build.didi.dijo.tv.core.game.block.ImposterBlock
import build.didi.dijo.tv.core.game.block.InputBlock
import build.didi.dijo.tv.core.game.block.PictionaryBlock
import build.didi.dijo.tv.core.game.block.TelestrationsBlock
import build.didi.dijo.tv.core.game.block.WavelengthBlock
import build.didi.dijo.tv.core.game.block.QuipBlock
import build.didi.dijo.tv.core.game.block.MostLikelyBlock
import build.didi.dijo.tv.core.game.block.PollBlock
import build.didi.dijo.tv.core.game.block.RoundContent
import build.didi.dijo.tv.core.game.escape.CodeBlock
import build.didi.dijo.tv.core.game.escape.EscapeBlocks
import build.didi.dijo.tv.core.game.escape.RunBlock
import build.didi.dijo.tv.core.game.escape.ScrambleBlock
import build.didi.dijo.tv.core.game.md.GameSpec
import build.didi.dijo.tv.core.game.md.MarkdownGame

/** The blocks this build can play. Adding a block is adding it here. */
val SupportedBlocks: List<Block> = listOf(
    GuessBlock, PollBlock, MostLikelyBlock, HivemindBlock, QuipBlock, FillBlock, InputBlock,
    WavelengthBlock, ImposterBlock, HeadsUpBlock, PictionaryBlock, TelestrationsBlock,
    CodeBlock, ScrambleBlock, RunBlock,
)

/**
 * A game file read and interpreted: its metadata, its rounds as block content, and every
 * problem found. A game with an unsupported block is not [playable]; the launcher hides it
 * (and the build reports it) rather than playing it with rounds missing.
 */
data class LoadedGame(
    val id: String,
    val spec: GameSpec,
    val rounds: List<RoundContent>,
    val unsupported: List<String>,
    val warnings: List<String>,
) {
    val title get() = spec.title
    /** Player range: the file's `players:` line, else 1 to [MarkdownGame.OPEN_MAX]. */
    val players: IntRange get() = spec.players ?: 1..MarkdownGame.OPEN_MAX
    val playable get() = unsupported.isEmpty() && rounds.isNotEmpty()

    /** `rounds: 10` (ours, D32): play this many rounds picked at random, not every round in order. */
    val pick: Int? get() = spec.header["rounds"]?.trim()?.toIntOrNull()?.takeIf { it > 0 }

    /** `rooms: The Hall, The Kitchen, ...` (ours, D36): an escape game through these rooms, in order. */
    val rooms: List<String> get() = spec.header["rooms"]?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()

    /** A game whose questions are a race out of a house (D36): it has [rooms]. */
    val isEscape: Boolean get() = rooms.isNotEmpty()

    /** The categories (`subject:`) its rounds come in, in file order; the driver picks from these (D32). */
    val categories: List<String> get() = rounds.mapNotNull { (it as? GuessContent)?.subject?.trim()?.ifEmpty { null } }.distinct()

    /** Rounds as players count them (see [roundCountOf]); for a game that picks, how many it plays. */
    val roundCount: Int get() = roundCountOf(rounds).let { all -> pick?.coerceAtMost(all) ?: all }

    /**
     * The rounds as groups, each round with the steps that follow it, and apart from them any
     * steps before round 1 (an Input round's writing).
     */
    fun groups(): Pair<List<RoundContent>, List<List<RoundContent>>> {
        val front = rounds.takeWhile { !startsRound(it) }
        val groups = mutableListOf<MutableList<RoundContent>>()
        rounds.drop(front.size).forEach { r -> if (startsRound(r) || groups.isEmpty()) groups += mutableListOf(r) else groups.last() += r }
        return front to groups
    }
}

/**
 * Rounds as players count them: a step that follows the round before shares its number, and
 * the Input round's writing isn't counted.
 */
fun roundCountOf(rounds: List<RoundContent>): Int = rounds.count(::startsRound)

/** The round number (from 1) that step [index] of [rounds] belongs to (1 for steps before round 1). */
fun roundNumberOf(rounds: List<RoundContent>, index: Int): Int = rounds.take(index + 1).count(::startsRound).coerceAtLeast(1)

internal fun startsRound(r: RoundContent) = !r.followsPrevious && r.countsAsRound

object GameLoader {
    fun load(id: String, markdown: String, blocks: List<Block> = SupportedBlocks): LoadedGame {
        val spec = MarkdownGame.parse(markdown)
        val byKind = blocks.associateBy { it.kind }
        val warnings = spec.warnings.toMutableList()
        val unsupported = mutableListOf<String>()
        val rounds = spec.rounds.flatMap { raw ->
            val steps = byKind[raw.kind]?.contents(raw, warnings).orEmpty()
            if (steps.isEmpty()) unsupported += raw.kind
            steps
        }
        // Locks and The Run only make sense in a game with rooms to escape from (D36).
        if (spec.header["rooms"].isNullOrBlank()) spec.rounds.map { it.kind }.filter { it in EscapeBlocks.KINDS }.distinct().forEach {
            unsupported += it
            warnings += "\"## $it\" only plays in an escape game (one with a rooms: line)."
        }
        if (unsupported.isNotEmpty()) warnings += "Not supported yet: ${unsupported.distinct().joinToString { "## $it" }}."
        return LoadedGame(id, spec, rounds, unsupported.distinct(), warnings)
    }
}
