package build.didi.dijo.tv.core.game

import build.didi.dijo.tv.core.game.block.MostLikelyContent
import build.didi.dijo.tv.core.game.block.MostLikelyPlay
import build.didi.dijo.tv.core.game.night.Night
import build.didi.dijo.tv.core.game.night.Outcome
import build.didi.dijo.tv.core.game.night.Phase
import build.didi.dijo.tv.core.game.night.Refusal
import build.didi.dijo.tv.core.game.tv.TvState
import build.didi.dijo.tv.core.game.wire.PhoneView
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The `mostlikely` block (Wave 1, D25) through the real night: the options are the game's
 * players, self-votes count, votes stay hidden until the reveal, ties crown everyone tied, and
 * no points are scored.
 */
class MostLikelyTest {
    private var now = 0L
    private val night = Night { now }
    private val s get() = night.session!!
    private fun vote(id: String) = Json.parseToJsonElement("""{"choice":"$id"}""")

    private val game = GameLoader.load(
        "ml",
        """
        # Most Likely To
        players: 2-8
        ## mostlikely
        prompt: Most likely to cry at a TV advert
        ## most-likely
        prompt: Who's most likely to start a podcast?
        timer: none
        """.trimIndent(),
    )

    /** Ama, Kwesi and Leo play; Sam watches. Ama drives. */
    private fun startGame() {
        listOf("Ama", "Kwesi", "Leo", "Sam").forEach { night.join(it, null).getOrThrow() }
        night.pickGame(game)
        night.optIn("ama", true); night.optIn("kwesi", true); night.optIn("leo", true); night.optIn("sam", false)
        assertEquals(Outcome.Ok, night.start("ama"))
    }

    private val play get() = s.play as MostLikelyPlay

    @Test fun `parses Doot's heading either way, with Doot's defaults`() {
        assertTrue(game.unsupported.isEmpty(), "unsupported: ${game.unsupported}")
        val (first, second) = game.rounds.map { it as MostLikelyContent }
        assertEquals("Most likely to cry at a TV advert", first.prompt)
        assertEquals(20, first.timerSeconds)
        assertNull(second.timerSeconds)
        val bare = GameLoader.load("x", "# X\n## mostlikely\n").rounds.single() as MostLikelyContent
        assertEquals("Most likely to...", bare.prompt)
    }

    @Test fun `the prompt reads after 'Who's most likely to…'`() {
        assertEquals("cry at a TV advert", MostLikelyContent("Most likely to cry at a TV advert", 20).rest)
        assertEquals("start a podcast?", MostLikelyContent("Who's most likely to start a podcast?", 20).rest)
        assertEquals("Biggest flirt", MostLikelyContent("Biggest flirt", 20).rest)
    }

    @Test fun `the options are the game's players, not its watchers`() {
        startGame()
        assertEquals(listOf("ama", "kwesi", "leo"), play.nominees)
        assertEquals(Outcome.Refused(Refusal.INVALID_ANSWER), night.answer("ama", vote("sam")))
        assertEquals(Outcome.Refused(Refusal.INVALID_ANSWER), night.answer("ama", Json.parseToJsonElement("""{"choice":0}""")))
        assertEquals(Outcome.Refused(Refusal.NOT_A_PLAYER), night.answer("sam", vote("ama")))
    }

    @Test fun `you can pick yourself, and change your mind until it locks`() {
        startGame()
        assertEquals(Outcome.Ok, night.answer("kwesi", vote("kwesi")))
        night.answer("ama", vote("leo"))
        night.answer("ama", vote("kwesi"))
        assertEquals("kwesi", play.voteOf("ama"))
    }

    @Test fun `phones see nobody's vote but their own until the reveal, then who picked whom`() {
        startGame()
        night.answer("ama", vote("leo")); night.answer("kwesi", vote("leo"))
        val open = PhoneView.of(night, "kwesi", now)["game"]!!.jsonObject["round"]!!.jsonObject
        assertEquals(listOf("ama", "kwesi", "leo"), open["question"]!!.jsonObject["options"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertEquals("leo", open["yourAnswer"]!!.jsonObject["choice"]!!.jsonPrimitive.content)
        assertEquals(JsonNull, open["reveal"])

        night.answer("leo", vote("ama"))
        night.reveal("ama")
        val reveal = PhoneView.of(night, "sam", now)["game"]!!.jsonObject["round"]!!.jsonObject["reveal"]!!.jsonObject
        assertEquals(listOf("ama", "kwesi"), reveal["votes"]!!.jsonObject["leo"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertEquals(listOf("leo"), reveal["winners"]!!.jsonArray.map { it.jsonPrimitive.content })
    }

    @Test fun `a tie crowns everyone tied, and no votes crowns nobody`() {
        startGame()
        night.answer("ama", vote("leo")); night.answer("leo", vote("kwesi"))
        night.reveal("ama")
        assertEquals(listOf("leo", "kwesi").sorted(), play.winners().sorted())
        night.next("ama")
        night.reveal("ama")
        assertEquals(emptyList(), play.winners())
    }

    @Test fun `no points - the scores stay at zero`() {
        startGame()
        night.answer("ama", vote("leo")); night.answer("kwesi", vote("leo")); night.answer("leo", vote("leo"))
        night.reveal("ama")
        assertTrue(s.scores.values.all { it == 0 }, "scores: ${s.scores}")
    }

    @Test fun `the results carry each verdict and who got called out most`() {
        startGame()
        night.answer("ama", vote("leo")); night.answer("kwesi", vote("leo")); night.answer("leo", vote("ama"))
        night.reveal("ama"); night.next("ama")
        night.answer("ama", vote("leo")); night.answer("kwesi", vote("ama"))
        night.reveal("ama"); night.next("ama")
        assertEquals(Phase.RESULTS, s.phase)

        val summary = TvState.of(night).game!!.mostLikely!!
        assertEquals(listOf(listOf("leo"), listOf("ama", "leo")), summary.verdicts.map { it.second }) // round 2 is a tie
        assertEquals("leo" to 3, summary.calledOut.first())

        val phone = PhoneView.of(night, "ama", now)["game"]!!.jsonObject
        val verdicts = phone["verdicts"]!!.jsonArray.map { it.jsonObject }
        assertEquals("Most likely to cry at a TV advert", verdicts[0]["prompt"]!!.jsonPrimitive.content)
        assertEquals("leo", (phone["calledOut"]!!.jsonArray[0] as JsonObject)["id"]!!.jsonPrimitive.content)
    }

    @Test fun `every block describes its fields for the game builder`() {
        SupportedBlocks.forEach { b ->
            val names = b.fields.map { it.name }
            // The builder's form leads with the round's main content: a line of text, or a list (words to draw).
            val lead = b.fields.first().type
            assertTrue(lead == build.didi.dijo.tv.core.game.block.FieldType.TEXT || lead == build.didi.dijo.tv.core.game.block.FieldType.CHOICES, "${b.kind} doesn't lead with its main content")
            assertEquals(names.distinct(), names, "${b.kind} repeats a field")
            assertTrue(b.fields.all { it.label.isNotBlank() && it.help.isNotBlank() }, "${b.kind} has a field without words")
        }
    }
}
