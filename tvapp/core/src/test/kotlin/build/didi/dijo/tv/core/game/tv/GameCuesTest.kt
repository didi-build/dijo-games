package build.didi.dijo.tv.core.game.tv

import build.didi.dijo.tv.core.game.GameLoader
import build.didi.dijo.tv.core.game.escape.RoomQuestion
import build.didi.dijo.tv.core.game.night.MemoryQuestionHistory
import build.didi.dijo.tv.core.game.night.Night
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals

/** The game's sounds (D38): what each change of the TV's state sounds like. */
class GameCuesTest {
    private var now = 1_000L
    private val night = Night(Random(3), MemoryQuestionHistory()) { now }
    private val trivia = GameLoader.load("trivia", File(System.getProperty("gamesDir") ?: "../../games", "trivia.md").readText())
    private var last = TvState.of(night)

    /** Does [change], and returns what the TV would play for it. */
    private fun heard(change: () -> Unit): List<GameCue> {
        change()
        val next = TvState.of(night)
        return cuesBetween(last, next).also { last = next }
    }

    private fun q() = night.session!!.play!!.content as RoomQuestion
    private fun choice(i: Int) = buildJsonObject { put("choice", i) }

    @Test fun `a game, heard - start, answers, reveals, a buzz for a lock, reactions, the winner`() {
        heard {
            listOf("Ama", "Kojo", "Sam").forEach { night.join(it, null).getOrThrow() }
            night.pickGame(trivia)
            listOf("ama", "kojo").forEach { night.optIn(it, true) }
        }
        assertEquals(emptyList(), heard { }, "nothing changed, nothing plays")
        assertEquals(listOf(GameCue.START), heard { night.start("ama") })
        assertEquals(listOf(GameCue.ANSWER_IN), heard { night.answer("ama", choice(q().guess.correct)) })
        // Kojo is wrong: locked in. A buzz, not a ding.
        assertEquals(listOf(GameCue.BUSTED), heard { night.answer("kojo", choice((q().guess.correct + 1) % 4)); night.reveal("ama") })
        assertEquals(listOf(GameCue.ROUND_IN), heard { night.next("ama") }, "the Lock slides in")
        assertEquals(listOf(GameCue.BUSTED), heard { night.reveal("ama") }, "Kojo didn't pick a door: a ghost")
        assertEquals(listOf(GameCue.ROUND_IN), heard { night.next("ama") })
        // Both right: a ding.
        assertEquals(listOf(GameCue.REVEAL), heard { listOf("ama", "kojo").forEach { night.answer(it, choice(q().guess.correct)) }; night.reveal("ama") })
        assertEquals(listOf(GameCue.REACTION), heard { night.react("sam", "🎉") })
        assertEquals(listOf(GameCue.WINNER), heard { night.end("ama") })
    }
}
