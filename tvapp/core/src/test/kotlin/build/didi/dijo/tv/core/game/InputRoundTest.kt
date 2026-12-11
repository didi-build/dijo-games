package build.didi.dijo.tv.core.game

import build.didi.dijo.tv.core.game.block.MostLikelyContent
import build.didi.dijo.tv.core.game.block.QuipVoteContent
import build.didi.dijo.tv.core.game.block.QuipWriteContent
import build.didi.dijo.tv.core.game.night.Night
import build.didi.dijo.tv.core.game.night.Outcome
import build.didi.dijo.tv.core.game.night.Refusal
import build.didi.dijo.tv.core.game.night.RoundState
import build.didi.dijo.tv.core.game.wire.PhoneView
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The Input round (D31) through the real night: players write the prompts the game then plays. */
class InputRoundTest {
    private var now = 0L
    private val night = Night { now }
    private val s get() = night.session!!
    private fun texts(vararg t: String): JsonElement = JsonObject(mapOf("texts" to JsonArray(t.map(::JsonPrimitive))))
    private fun phone(id: String) = PhoneView.of(night, id, now)["game"]!!.jsonObject["round"]!!.jsonObject
    private fun shipped(name: String) = GameLoader.load(name, File(System.getProperty("gamesDir") ?: "../../games", "$name.md").readText())

    private fun play(game: LoadedGame, vararg names: String = arrayOf("Ama", "Kwesi", "Leo")) {
        assertTrue(game.playable, "unsupported: ${game.unsupported} ${game.warnings}")
        names.forEach { night.join(it, null).getOrThrow() }
        night.pickGame(game)
        names.forEach { night.optIn(it.lowercase(), true) }
        assertEquals(Outcome.Ok, night.start(names.first().lowercase()))
    }

    /** Plays the current round to its reveal and returns its prompt (votes for the first player). */
    private fun nextPrompt(): String {
        if (s.roundState == RoundState.REVEAL) night.next("ama")
        val prompt = s.play!!.content.prompt
        night.reveal("ama")
        return prompt
    }

    @Test fun `the writing isn't counted as a round, so Most Likely To has 8`() {
        play(shipped("most-likely-to"))
        assertEquals(8, s.game.roundCount)
        val round = phone("ama")
        assertEquals("input", round["question"]!!.jsonObject["kind"]!!.jsonPrimitive.content)
        assertEquals(2, round["question"]!!.jsonObject["count"]!!.jsonPrimitive.int)
        assertEquals(0, round["index"]!!.jsonPrimitive.int)
        assertEquals(8, round["count"]!!.jsonPrimitive.int)
    }

    @Test fun `you must write exactly the number of prompts asked for, none empty`() {
        play(shipped("most-likely-to"))
        assertEquals(Outcome.Refused(Refusal.INVALID_ANSWER), night.answer("ama", texts("cry at adverts")))
        assertEquals(Outcome.Refused(Refusal.INVALID_ANSWER), night.answer("ama", texts("cry at adverts", "  ")))
        assertEquals(Outcome.Refused(Refusal.INVALID_ANSWER), night.answer("ama", texts("a", "b", "c")))
        assertEquals(Outcome.Ok, night.answer("ama", texts("cry at adverts", "eat cold pizza")))
        assertEquals("""{"texts":["cry at adverts","eat cold pizza"]}""", phone("ama")["yourAnswer"].toString())
    }

    @Test fun `players' prompts are played first, then the file's own, and nobody is credited`() {
        play(shipped("most-likely-to"))
        night.answer("ama", texts("cry at adverts", "Most likely to eat cold pizza"))
        night.answer("kwesi", texts("lose their keys", "join a cult"))
        night.answer("leo", texts("adopt ten cats", "become a DJ"))
        // Everyone wrote: round 1 opened by itself.
        assertTrue(s.play!!.content is MostLikelyContent)
        assertEquals(RoundState.OPEN, s.roundState)
        assertFalse("author" in PhoneView.of(night, "leo", now).toString()) // who wrote what is never sent

        val prompts = (1..8).map { nextPrompt() }
        assertEquals(
            setOf("Most likely to cry at adverts", "Most likely to eat cold pizza", "Most likely to lose their keys",
                "Most likely to join a cult", "Most likely to adopt ten cats", "Most likely to become a DJ"),
            prompts.take(6).toSet(),
        )
        // Then the file's: the rounds that weren't given a player's prompt keep their own.
        val file = shipped("most-likely-to").rounds.filterIsInstance<MostLikelyContent>().map { it.prompt }
        assertEquals(file.takeLast(2), prompts.takeLast(2))
    }

    @Test fun `if nobody writes in time, the file's prompts are played`() {
        play(shipped("most-likely-to"))
        now += 91_000
        night.tick()
        val file = shipped("most-likely-to").rounds.filterIsInstance<MostLikelyContent>().map { it.prompt }
        assertEquals(file, (1..8).map { nextPrompt() })
    }

    @Test fun `the same prompt written twice is played once`() {
        play(shipped("most-likely-to"))
        night.answer("ama", texts("cry at adverts", "Cry at adverts!"))
        night.answer("kwesi", texts("cry at adverts", "join a cult"))
        night.answer("leo", texts("join a cult", "become a DJ"))
        val played = (1..8).map { nextPrompt() }
        assertEquals(1, played.count { it == "Most likely to cry at adverts" })
        assertEquals(3, played.take(3).distinct().size)
    }

    @Test fun `in Quip Clash a player's prompt carries from the writing to its vote`() {
        play(shipped("quip-clash"))
        assertEquals(5, s.game.roundCount)
        night.answer("ama", texts("A bad name for a boat"))
        night.answer("kwesi", texts("A bad name for a boat")) // played once
        night.answer("leo", texts("The worst pizza topping"))
        val first = s.play!!.content as QuipWriteContent
        assertTrue(first.prompt in setOf("A bad name for a boat", "The worst pizza topping"))
        night.answer("ama", Json.parseToJsonElement("""{"text":"Titanic II"}"""))
        night.answer("kwesi", Json.parseToJsonElement("""{"text":"Leaky"}"""))
        night.answer("leo", Json.parseToJsonElement("""{"text":"Boaty"}"""))
        val vote = s.play!!.content as QuipVoteContent
        assertEquals(first.prompt, vote.prompt)
        assertEquals(0, phone("ama")["index"]!!.jsonPrimitive.int) // the vote is still round 1
    }
}
