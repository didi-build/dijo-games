package build.didi.dijo.tv.core.game

import build.didi.dijo.tv.core.game.block.GuessContent
import build.didi.dijo.tv.core.game.block.RoundContent
import build.didi.dijo.tv.core.game.block.matchKey
import build.didi.dijo.tv.core.game.night.QuestionHistory
import kotlin.random.Random

/**
 * Picks the rounds a game with `rounds: N` plays (D32): N rounds from the chosen categories,
 * taking turns between the categories so they mix, and within each category the questions
 * nobody has had yet first, then the ones asked longest ago.
 */
object RoundPicker {
    /** The rounds to play: all of them, in order, for a game that doesn't pick. */
    fun pick(game: LoadedGame, categories: Set<String>, history: QuestionHistory, random: Random): List<RoundContent> {
        val n = game.pick ?: return game.rounds
        val (front, groups) = game.groups()
        val byCategory = groups.filter { game.categories.isEmpty() || categoryOf(it) in categories }.groupBy(::categoryOf)
        val queues = byCategory.mapValues { (_, gs) ->
            ArrayDeque(gs.shuffled(random).sortedBy { history.lastAsked(keyOf(it)) ?: Long.MIN_VALUE })
        }
        val order = queues.keys.shuffled(random)
        val picked = mutableListOf<List<RoundContent>>()
        while (picked.size < n && queues.values.any { it.isNotEmpty() }) {
            for (c in order) if (picked.size < n) queues.getValue(c).removeFirstOrNull()?.let(picked::add)
        }
        return front + picked.flatten()
    }

    /** A round's category: its `subject:` (empty for rounds without one). */
    fun categoryOf(group: List<RoundContent>): String = (group.first() as? GuessContent)?.subject.orEmpty()

    /** How a round is remembered in the history: its category and question (or its own [RoundContent.memoryKey]). */
    fun keyOf(group: List<RoundContent>): String = categoryOf(group) + "|" + matchKey(group.first().memoryKey)
}
