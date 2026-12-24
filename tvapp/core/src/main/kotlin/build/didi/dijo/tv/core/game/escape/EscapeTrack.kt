package build.didi.dijo.tv.core.game.escape

import build.didi.dijo.tv.core.game.block.RoundPlay

/**
 * Everyone's place in the corridor out of the house (D36), worked out from the steps revealed so
 * far. Nothing here is stored: the same reveals always give the same corridor.
 *
 * - A right answer to a room question is a step forward (ghosts too).
 * - Failing a Lock makes you a ghost: you drop to one step behind the last living player, or one
 *   step back if you were last already.
 * - A ghost comes back to life by catching up with the last living player.
 * - In The Run each right tap is a step forward and each wrong tap a step back. A living player
 *   who reaches the exit escapes; ghosts can't leave.
 */
data class EscapeTrack(
    /** The step the exit door is at. */
    val exit: Int,
    /** Each player's step, from 0 at the front door of the first room. */
    val positions: Map<String, Int>,
    val ghosts: Set<String>,
    /** Who got out, first out first. */
    val escaped: List<String>,
    /** How far each player moved in the last revealed step (players who didn't move are absent). */
    val moves: Map<String, Int>,
    /** Who became a ghost in the last revealed step. */
    val newGhosts: Set<String>,
    /** Who came back to life in the last revealed step. */
    val revived: Set<String>,
) {
    val living: Set<String> get() = positions.keys - ghosts - escaped.toSet()

    fun positionOf(player: String): Int = positions[player] ?: 0

    /** Best first: who escaped (in order), then the living by how far they got, then the ghosts. */
    val standings: List<String> get() =
        escaped + positions.keys.filter { it !in escaped }
            .sortedWith(compareBy<String> { it in ghosts }.thenByDescending { positions.getValue(it) })

    companion object {
        /** Each room is three steps of the corridor. */
        const val STEPS_PER_ROOM = 3

        fun exitFor(rooms: Int) = rooms * STEPS_PER_ROOM

        fun of(players: List<String>, revealed: List<RoundPlay>, exit: Int): EscapeTrack {
            val pos = players.associateWith { 0 }.toMutableMap()
            val ghosts = mutableSetOf<String>()
            val escaped = mutableListOf<String>()
            val moves = mutableMapOf<String, Int>()
            val newGhosts = mutableSetOf<String>()
            val revived = mutableSetOf<String>()
            fun living() = pos.keys.filter { it !in ghosts && it !in escaped }
            fun lastLiving() = living().minOfOrNull { pos.getValue(it) }
            fun moveTo(player: String, to: Int) {
                val by = to - pos.getValue(player)
                if (by != 0) moves[player] = (moves[player] ?: 0) + by
                pos[player] = to
            }

            for (step in revealed) {
                moves.clear(); newGhosts.clear(); revived.clear()
                val lastBefore = lastLiving()
                when (step) {
                    is RoomQuestionPlay -> step.right().filter { it in pos }.forEach { moveTo(it, (pos.getValue(it) + 1).coerceAtMost(exit - 1)) }
                    is LockPlay -> {
                        val failed = step.failed().filter { it in pos && it !in ghosts }
                        ghosts += failed
                        newGhosts += failed
                        val last = lastLiving()
                        failed.forEach { f ->
                            val p = pos.getValue(f)
                            moveTo(f, (if (last == null) p - 1 else minOf(p - 1, last - 1)).coerceAtLeast(0))
                        }
                    }
                    is RunPlay -> {
                        val out = mutableListOf<Pair<String, Int>>()
                        step.steps().filter { it.key in pos && it.key !in escaped }.forEach { (who, by) ->
                            val to = pos.getValue(who) + by
                            if (who in ghosts) moveTo(who, to.coerceIn(0, exit - 1))
                            else {
                                moveTo(who, to.coerceIn(0, exit))
                                if (to >= exit) out += who to to
                            }
                        }
                        escaped += out.sortedByDescending { it.second }.map { it.first }
                    }
                }
                if (escaped.isNotEmpty()) continue
                val last = lastLiving()
                if (last == null) {
                    // Everyone is a ghost: the house lets them all go on.
                    revived += ghosts
                    ghosts.clear()
                } else {
                    val caughtUp = ghosts.filter { g ->
                        g !in newGhosts && pos.getValue(g) >= last && ((moves[g] ?: 0) > 0 || (lastBefore != null && last < lastBefore))
                    }
                    ghosts -= caughtUp.toSet()
                    revived += caughtUp
                }
            }
            return EscapeTrack(exit, pos.toMap(), ghosts.toSet(), escaped.toList(), moves.toMap(), newGhosts.toSet(), revived.toSet())
        }
    }
}
