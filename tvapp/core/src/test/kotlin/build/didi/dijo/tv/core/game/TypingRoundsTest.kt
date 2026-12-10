package build.didi.dijo.tv.core.game

import build.didi.dijo.tv.core.game.block.HivemindPlay
import build.didi.dijo.tv.core.game.block.QuipVoteContent
import build.didi.dijo.tv.core.game.block.QuipVotePlay
import build.didi.dijo.tv.core.game.block.QuipWriteContent
import build.didi.dijo.tv.core.game.block.matchKey
import build.didi.dijo.tv.core.game.night.Night
import build.didi.dijo.tv.core.game.night.Outcome
import build.didi.dijo.tv.core.game.night.Phase
import build.didi.dijo.tv.core.game.night.Refusal
import build.didi.dijo.tv.core.game.night.RoundState
import build.didi.dijo.tv.core.game.wire.PhoneView
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Wave 2a (D28) through the real night: Hivemind (match the room) and Quip Clash (write,
 * then vote: anonymous, not for your own, 1 point per vote).
 */
class TypingRoundsTest {
    private var now = 0L
    private val night = Night { now }
    private val s get() = night.session!!
    private fun text(t: String) = Json.parseToJsonElement("""{"text":${Json.encodeToString(kotlinx.serialization.json.JsonPrimitive(t))}}""")
    private fun choice(i: Int) = Json.parseToJsonElement("""{"choice":$i}""")
    private fun phone(id: String) = PhoneView.of(night, id, now)["game"]!!.jsonObject

    private val game = GameLoader.load(
        "typing",
        """
        # Typing
        players: 2-8
        ## hivemind
        prompt: Name something you'd find in a junk drawer
        ## quip
        prompt: The worst thing to say on a first date
        maxlength: 40
        votetimer: 20
        """.trimIndent(),
    )

    /** Ama, Kwesi, Leo play; Sam watches. Ama drives. */
    private fun start() {
        listOf("Ama", "Kwesi", "Leo", "Sam").forEach { night.join(it, null).getOrThrow() }
        night.pickGame(game)
        night.optIn("ama", true); night.optIn("kwesi", true); night.optIn("leo", true); night.optIn("sam", false)
        assertEquals(Outcome.Ok, night.start("ama"))
    }

    @Test fun `a quip round is a writing step then a vote, counted as one round`() {
        assertTrue(game.playable, "unsupported: ${game.unsupported}")
        assertEquals(3, game.rounds.size)
        assertTrue(game.rounds[1] is QuipWriteContent && game.rounds[2] is QuipVoteContent)
        assertEquals(2, game.roundCount)
        assertEquals(listOf(1, 2, 2), game.rounds.indices.map(game::roundNumber))
        assertEquals(20, game.rounds[2].timerSeconds)
    }

    @Test fun `Fib Finder (quip with truth) is reported, not played as something else`() {
        val fib = GameLoader.load("f", "# F\n## quip\nprompt: Q\ntruth: Paris\n")
        assertFalse(fib.playable)
        assertTrue(fib.warnings.any { "Fib Finder" in it })
    }

    @Test fun `matching ignores capitals, accents, punctuation and a leading the or a`() {
        assertEquals(matchKey("Batteries"), matchKey("  the batteries!! "))
        assertEquals(matchKey("Beyoncé"), matchKey("beyonce"))
        assertTrue(matchKey("Rubber bands") != matchKey("Batteries"))
    }

    @Test fun `hivemind - matching answers score 1 per other match, lone answers nothing`() {
        start()
        night.answer("ama", text("Batteries")); night.answer("kwesi", text("the batteries!")); night.answer("leo", text("Rubber bands"))
        val open = phone("leo")["round"]!!.jsonObject
        assertEquals(JsonNull, open["reveal"]) // nobody sees anyone's answer yet
        assertEquals("Rubber bands", open["yourAnswer"]!!.jsonObject["text"]!!.jsonPrimitive.content)
        night.reveal("ama")
        val play = s.revealed.last() as HivemindPlay
        assertEquals(listOf("Batteries" to listOf("ama", "kwesi"), "Rubber bands" to listOf("leo")), play.clusters().map { it.label to it.players })
        assertEquals(mapOf("ama" to 1, "kwesi" to 1, "leo" to 0), s.scores)
    }

    @Test fun `hivemind refuses empty and too-long answers`() {
        start()
        assertEquals(Outcome.Refused(Refusal.INVALID_ANSWER), night.answer("ama", text("   ")))
        assertEquals(Outcome.Refused(Refusal.INVALID_ANSWER), night.answer("ama", text("x".repeat(41))))
        assertEquals(Outcome.Refused(Refusal.INVALID_ANSWER), night.answer("ama", text("!!!")))
    }

    private fun toQuip() {
        start()
        night.reveal("ama"); night.next("ama")
        assertTrue(s.play!!.content is QuipWriteContent)
    }

    @Test fun `when everyone has written, the vote opens by itself, without authors`() {
        toQuip()
        night.answer("ama", text("Do you mind if my mum joins?"))
        night.answer("kwesi", text("I've already named our kids"))
        assertTrue(s.play!!.content is QuipWriteContent) // Leo still writing
        night.answer("leo", text("Is that your real face?"))
        assertTrue(s.play!!.content is QuipVoteContent)
        assertEquals(RoundState.OPEN, s.roundState)
        assertEquals(20_000L, s.deadline)

        val round = phone("ama")["round"]!!.jsonObject
        assertEquals(1, round["index"]!!.jsonPrimitive.content.toInt()) // still "round 2 of 2"
        val question = round["question"]!!.jsonObject.toString()
        assertTrue("kwesi" !in question && "leo" !in question, "authors leaked: $question")
        val own = round["yourAnswer"]!!.jsonObject["own"]!!.jsonPrimitive.content.toInt()
        assertEquals("Do you mind if my mum joins?", round["question"]!!.jsonObject["options"]!!.jsonArray[own].jsonPrimitive.content)
    }

    @Test fun `the writing time running out opens the vote too`() {
        toQuip()
        night.answer("ama", text("Do you mind if my mum joins?")); night.answer("kwesi", text("Named our kids"))
        now += 60_000
        night.tick()
        assertTrue(s.play!!.content is QuipVoteContent)
        assertEquals(2, (s.play as QuipVotePlay).entries.size) // no answer, no entry
    }

    @Test fun `you can't vote for your own answer, and each vote is a point for its author`() {
        toQuip()
        night.answer("ama", text("Mum joins")); night.answer("kwesi", text("Named our kids")); night.answer("leo", text("Real face"))
        val vote = s.play as QuipVotePlay
        val kids = vote.entries.indexOfFirst { it.text == "Named our kids" }
        val mum = vote.entries.indexOfFirst { it.text == "Mum joins" }
        assertEquals(Outcome.Refused(Refusal.INVALID_ANSWER), night.answer("kwesi", choice(kids)))
        assertEquals(Outcome.Refused(Refusal.NOT_A_PLAYER), night.answer("sam", choice(kids))) // watchers don't vote (v1)
        night.answer("ama", choice(kids)); night.answer("leo", choice(kids)); night.answer("kwesi", choice(mum))
        assertEquals(RoundState.LOCKED, s.roundState) // everyone voted
        night.reveal("ama")
        assertEquals(mapOf("ama" to 1, "kwesi" to 2, "leo" to 0), s.scores)
        val reveal = phone("sam")["round"]!!.jsonObject["reveal"]!!.jsonObject
        val kidsEntry = reveal["entries"]!!.jsonArray[kids].jsonObject
        assertEquals("kwesi", kidsEntry["author"]!!.jsonPrimitive.content)
        assertEquals(listOf("ama", "leo"), kidsEntry["voters"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertEquals(listOf("kwesi"), reveal["winners"]!!.jsonArray.map { it.jsonPrimitive.content })
        night.next("ama")
        assertEquals(Phase.RESULTS, s.phase)
    }

    @Test fun `if nobody writes anything, the vote closes at once`() {
        toQuip()
        now += 60_000
        night.tick()
        assertTrue(s.play!!.content is QuipVoteContent)
        assertEquals(RoundState.LOCKED, s.roundState)
    }

    @Test fun `revealing during writing just closes it and opens the vote`() {
        toQuip()
        night.answer("ama", text("Mum joins")); night.answer("kwesi", text("Kids"))
        assertEquals(Outcome.Ok, night.reveal("ama"))
        assertTrue(s.play!!.content is QuipVoteContent)
        assertEquals(RoundState.OPEN, s.roundState)
    }
}
