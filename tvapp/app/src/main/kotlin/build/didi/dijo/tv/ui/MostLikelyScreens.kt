package build.didi.dijo.tv.ui

import build.didi.dijo.tv.core.game.block.MostLikelyPlay
import build.didi.dijo.tv.core.game.night.Member

/** A cheeky line for the footer when someone voted for themselves. */
fun selfVoteLine(play: MostLikelyPlay, names: Map<String, Member>): String? =
    play.nominees.firstOrNull { play.voteOf(it) == it }?.let { id -> names[id]?.name?.let { "$it picked $it. Respect." } }
