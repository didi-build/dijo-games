package build.didi.dijo.tv.core.game.tv

import build.didi.dijo.tv.core.game.GameLoader
import build.didi.dijo.tv.core.game.block.ChoicePlay
import build.didi.dijo.tv.core.game.night.Night
import build.didi.dijo.tv.core.game.night.Phase
import build.didi.dijo.tv.core.game.night.RoundState
import build.didi.dijo.tv.core.game.night.WatchReason
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TvStateTest {
    private var now = 0L
    private val night = Night { now }
    private val quiz = GameLoader.load("quiz", "# Quiz\nplayers: 2-4\n## guess\nprompt: Q\n- A\n- B (correct)")

    private fun pick(i: Int) = Json.parseToJsonElement("""{"choice":$i}""")

    @Test fun `on the launcher there is no game, just who is here`() {
        night.join("Ama", null)
        val tv = TvState.of(night)
        assertEquals(listOf("Ama"), tv.here.map { it.name })
        assertNull(tv.game)
    }

    @Test fun `the lobby shows players, watchers, the undecided and the driver`() {
        listOf("Ama", "Leo", "Sam", "Kwesi").forEach { night.join(it, null) }
        night.pickGame(quiz)
        night.optIn("leo", true); night.optIn("ama", true); night.optIn("sam", false)
        val g = TvState.of(night).game!!
        assertEquals(Phase.LOBBY, g.phase)
        assertEquals(listOf("Leo", "Ama"), g.players.map { it.name })
        assertEquals(listOf("Sam"), g.watchers.map { it.name })
        assertEquals(listOf("Kwesi"), g.undecided.map { it.name })
        assertEquals("Leo", g.driver?.name)
        assertEquals(WatchReason.CHOSE, g.watchReasons["sam"])
    }

    @Test fun `while answering the TV knows who answered but not what, then the reveal opens up`() {
        night.join("Ama", null); night.join("Leo", null)
        night.pickGame(quiz)
        night.optIn("ama", true); night.optIn("leo", true)
        night.start("ama")
        night.answer("ama", pick(1))
        val open = TvState.of(night).game!!.round!!
        assertEquals(RoundState.OPEN, open.state)
        assertEquals(setOf("ama"), open.answered)
        assertNull(open.revealed)

        night.answer("leo", pick(0))
        night.reveal("ama")
        val g = TvState.of(night).game!!
        val revealed = g.round!!.revealed as ChoicePlay
        assertEquals(listOf(listOf("leo"), listOf("ama")), revealed.pickedBy())
        assertEquals(listOf("Ama" to 1, "Leo" to 0), g.standings.map { it.first.name to it.second })
    }
}
