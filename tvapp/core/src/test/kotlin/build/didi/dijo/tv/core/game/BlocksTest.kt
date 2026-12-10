package build.didi.dijo.tv.core.game

import build.didi.dijo.tv.core.game.block.GuessContent
import build.didi.dijo.tv.core.game.block.GuessPlay
import build.didi.dijo.tv.core.game.block.PollContent
import build.didi.dijo.tv.core.game.block.PollPlay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** guess and poll: Doot's defaults, answer validation, scoring, and what phones may see when. */
class BlocksTest {
    private fun json(s: String): JsonElement = Json.parseToJsonElement(s)

    private val game = GameLoader.load(
        "movie-night",
        """
        # Movie Night
        players: 2-8
        ## guess
        subject: Round 1
        prompt: Who directed Inception?
        timer: 25
        - Christopher Nolan
        - Steven Spielberg (correct)
        - Quentin Tarantino
        ## poll
        prompt: Best snack?
        - Popcorn
        - Candy
        - Nachos
        """.trimIndent(),
    )

    @Test fun `a game of supported blocks loads as playable`() {
        assertTrue(game.playable)
        assertEquals(listOf("guess", "poll"), game.rounds.map { it.kind })
        assertEquals(2..8, game.players)
        assertEquals(emptyList(), game.warnings)
    }

    @Test fun `guess reads its fields, the correct option and the timer`() {
        val g = game.rounds[0] as GuessContent
        assertEquals("Round 1", g.subject)
        assertEquals(listOf("Christopher Nolan", "Steven Spielberg", "Quentin Tarantino"), g.options)
        assertEquals(1, g.correct)
        assertEquals(25, g.timerSeconds)
    }

    @Test fun `guess defaults match Doot - 20 s, placeholder options, first option right (with a warning)`() {
        val loaded = GameLoader.load("g", "## guess\nprompt: Q")
        val g = loaded.rounds[0] as GuessContent
        assertEquals(20, g.timerSeconds)
        assertEquals(listOf("Option A", "Option B"), g.options)
        assertEquals(0, g.correct)
        assertTrue(loaded.warnings.any { "(correct)" in it })
    }

    @Test fun `poll is untimed by default and timer none means untimed anywhere`() {
        assertNull((game.rounds[1] as PollContent).timerSeconds)
        assertNull((GameLoader.load("g", "## guess\ntimer: none\n- A (correct)\n- B").rounds[0] as GuessContent).timerSeconds)
    }

    @Test fun `a right guess scores one point, a wrong one nothing`() {
        val play = game.rounds[0].play() as GuessPlay
        assertTrue(play.answer("ama", json("""{"choice":1}""")))
        assertTrue(play.answer("leo", json("""{"choice":0}""")))
        assertEquals(mapOf("ama" to 1), play.points())
    }

    @Test fun `changing your answer replaces it`() {
        val play = game.rounds[0].play() as GuessPlay
        play.answer("ama", json("""{"choice":0}"""))
        play.answer("ama", json("""{"choice":1}"""))
        assertEquals(1, play.choiceOf("ama"))
        assertEquals(mapOf("ama" to 1), play.points())
    }

    @Test fun `invalid answers are refused, never coerced`() {
        val play = game.rounds[0].play()
        for (bad in listOf("""{"choice":3}""", """{"choice":-1}""", """{"choice":"1"}""", """{}""", "[1]", "1")) {
            assertFalse(play.answer("ama", json(bad)), bad)
        }
        assertFalse(play.hasAnswered("ama"))
    }

    @Test fun `phones never see the right answer before the reveal`() {
        val play = game.rounds[0].play()
        play.answer("ama", json("""{"choice":1}"""))
        val question = play.questionView().toString()
        assertFalse("correct" in question, question)
        assertFalse("pickedBy" in question, question)
        assertEquals("""{"choice":1}""", play.ownAnswerView("ama").toString())
        assertEquals("""{"kind":"guess","correct":1,"pickedBy":[[],["ama"],[]]}""", play.revealView().toString())
    }

    @Test fun `a poll scores nothing and reveals the split`() {
        val play = game.rounds[1].play() as PollPlay
        play.answer("ama", json("""{"choice":0}"""))
        play.answer("leo", json("""{"choice":0}"""))
        play.answer("kwesi", json("""{"choice":2}"""))
        assertEquals(emptyMap(), play.points())
        assertEquals(listOf(listOf("ama", "leo"), emptyList(), listOf("kwesi")), play.pickedBy())
    }

    @Test fun `each play of a round starts empty`() {
        val content = game.rounds[1]
        content.play().answer("ama", json("""{"choice":0}"""))
        assertFalse(content.play().hasAnswered("ama"))
    }

    @Test fun `a game with an unsupported block is not playable and says which`() {
        val loaded = GameLoader.load("g", "## guess\n- A (correct)\n- B\n## draw\nprompt: Draw a cat")
        assertFalse(loaded.playable)
        assertEquals(listOf("draw"), loaded.unsupported)
        assertTrue(loaded.warnings.any { "## draw" in it })
    }

    @Test fun `a game with no players line is open to any count`() {
        assertEquals(1..16, GameLoader.load("g", "## poll\n- A\n- B").players)
    }
}
