package build.didi.dijo.tv.core.game

import build.didi.dijo.tv.core.game.block.Block
import build.didi.dijo.tv.core.game.block.GuessBlock
import build.didi.dijo.tv.core.game.block.MostLikelyBlock
import build.didi.dijo.tv.core.game.block.PollBlock
import build.didi.dijo.tv.core.game.block.RoundContent
import build.didi.dijo.tv.core.game.md.GameSpec
import build.didi.dijo.tv.core.game.md.MarkdownGame

/** The blocks this build can play. Adding a block is adding it here. */
val SupportedBlocks: List<Block> = listOf(GuessBlock, PollBlock, MostLikelyBlock)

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
}

object GameLoader {
    fun load(id: String, markdown: String, blocks: List<Block> = SupportedBlocks): LoadedGame {
        val spec = MarkdownGame.parse(markdown)
        val byKind = blocks.associateBy { it.kind }
        val warnings = spec.warnings.toMutableList()
        val unsupported = mutableListOf<String>()
        val rounds = spec.rounds.mapNotNull { raw ->
            val block = byKind[raw.kind]
            if (block == null) {
                unsupported += raw.kind
                null
            } else {
                block.content(raw, warnings)
            }
        }
        if (unsupported.isNotEmpty()) warnings += "Not supported yet: ${unsupported.distinct().joinToString { "## $it" }}."
        return LoadedGame(id, spec, rounds, unsupported.distinct(), warnings)
    }
}
