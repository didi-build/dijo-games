package build.didi.dijo.tv.core.game

import build.didi.dijo.tv.core.game.block.FibVoteContent
import build.didi.dijo.tv.core.game.block.FibVotePlay
import build.didi.dijo.tv.core.game.block.FillWriteContent
import build.didi.dijo.tv.core.game.block.QuipVoteContent
import build.didi.dijo.tv.core.game.block.QuipVotePlay
import build.didi.dijo.tv.core.game.block.SplitVoteContent
import build.didi.dijo.tv.core.game.block.SplitVotePlay
import build.didi.dijo.tv.core.game.night.Night
import build.didi.dijo.tv.core.game.night.Outcome
import build.didi.dijo.tv.core.game.night.Refusal
import build.didi.dijo.tv.core.game.night.RoundState
import build.didi.dijo.tv.core.game.wire.PhoneView
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Wave 2b (D29) through the real night: Fib Finder, Mad Libs and Split the Room. */
class WriteThenJudgeTest {
    private var now = 0L
    private val night = Night { now }
    private val s get() = night.session!!
    private fun text(t: String): JsonElement = JsonObject(mapOf("text" to JsonPrimitive(t)))
    private fun choice(i: Int) = Json.parseToJsonElement("""{"choice":$i}""")
    private fun values(vararg kv: Pair<String, String>): JsonElement = JsonObject(mapOf("values" to JsonObject(kv.associate { it.first to JsonPrimitive(it.second) })))
    private fun yesNo(vararg kv: Pair<Int, Boolean>): JsonElement = JsonObject(mapOf("votes" to JsonObject(kv.associate { "${it.first}" to JsonPrimitive(if (it.second) "yes" else "no") })))
    private fun phone(id: String) = PhoneView.of(night, id, now)["game"]!!.jsonObject["round"]!!.jsonObject

    private fun play(md: String, vararg names: String = arrayOf("Ama", "Kwesi", "Leo")) {
        val game = GameLoader.load("g", md.trimIndent())
        assertTrue(game.playable, "unsupported: ${game.unsupported} ${game.warnings}")
        names.forEach { night.join(it, null).getOrThrow() }
        night.pickGame(game)
        names.forEach { night.optIn(it.lowercase(), true) }
        assertEquals(Outcome.Ok, night.start(names.first().lowercase()))
    }

    // Fib Finder

    private val fib = """
        # Fib
        players: 2-8
        ## quip
        prompt: In Switzerland, it's illegal to own just one...
        truth: Guinea pig
    """

    @Test fun `fib - writing the real answer is refused with a reason`() {
        play(fib)
        assertEquals(Outcome.Refused(Refusal.IS_THE_TRUTH), night.answer("ama", text("guinea pigs!".dropLast(2))))
        assertEquals(Outcome.Refused(Refusal.IS_THE_TRUTH), night.answer("ama", text("the Guinea Pig")))
        assertEquals(Outcome.Ok, night.answer("ama", text("goldfish")))
    }

    @Test fun `fib - the real answer hides among the fakes, and you can't pick your own`() {
        play(fib)
        night.answer("ama", text("Goldfish")); night.answer("kwesi", text("Sock")); night.answer("leo", text("Cactus"))
        assertTrue(s.play!!.content is FibVoteContent)
        val vote = s.play as FibVotePlay
        assertEquals(4, vote.entries.size)
        val round = phone("ama")
        assertEquals(setOf("Goldfish", "Sock", "Cactus", "Guinea pig"), round["question"]!!.jsonObject["options"]!!.jsonArray.map { it.jsonPrimitive.content }.toSet())
        assertFalse("truth" in round["question"].toString()) // which one is real stays hidden
        val goldfish = vote.entries.indexOfFirst { it.text == "Goldfish" }
        assertEquals(Outcome.Refused(Refusal.INVALID_ANSWER), night.answer("ama", choice(goldfish)))
    }

    @Test fun `fib - 2 points for finding the truth, 1 for each player your fake fools`() {
        play(fib)
        night.answer("ama", text("Goldfish")); night.answer("kwesi", text("Sock")); night.answer("leo", text("Cactus"))
        val vote = s.play as FibVotePlay
        val goldfish = vote.entries.indexOfFirst { it.text == "Goldfish" }
        night.answer("ama", choice(vote.truthIndex)); night.answer("kwesi", choice(goldfish)); night.answer("leo", choice(goldfish))
        assertEquals(RoundState.LOCKED, s.roundState)
        night.reveal("ama")
        assertEquals(mapOf("ama" to 4, "kwesi" to 0, "leo" to 0), s.scores) // found it (2) + fooled Kwesi and Leo (2)
        val reveal = phone("leo")["reveal"]!!.jsonObject
        assertEquals(vote.truthIndex, reveal["truth"]!!.jsonPrimitive.content.toInt())
        assertEquals("ama", reveal["entries"]!!.jsonArray[goldfish].jsonObject["author"]!!.jsonPrimitive.content)
    }

    // Mad Libs

    private val madLibs = """
        # Mad
        players: 2-8
        ## fill
        template: At my wedding, the {animal} ate all the {food}, so we had to {verb} until sunrise.
        - animal: An animal
        - food: A food (more than one)
    """

    @Test fun `mad libs - blanks come from the template, filled blind, then a story vote`() {
        play(madLibs)
        val write = s.play!!.content as FillWriteContent
        assertEquals(listOf("animal" to "An animal", "food" to "A food (more than one)", "verb" to "Verb"), write.blanks.map { it.id to it.label })
        val q = phone("ama")["question"]!!.jsonObject
        assertFalse("template" in q, "the story must stay secret while filling")
        assertEquals(Outcome.Refused(Refusal.INVALID_ANSWER), night.answer("ama", values("animal" to "goose")))
        night.answer("ama", values("animal" to "goose", "food" to "fish fingers", "verb" to "moonwalk"))
        night.answer("kwesi", values("animal" to "grandma", "food" to "candles", "verb" to "yodel"))
        night.answer("leo", values("animal" to "DJ", "food" to "rings", "verb" to "crawl"))
        assertTrue(s.play!!.content is QuipVoteContent)
        assertEquals("At my wedding…", s.play!!.content.prompt)
        val vote = s.play as QuipVotePlay
        val goose = vote.entries.indexOfFirst { it.author == "ama" }
        assertEquals("At my wedding, the goose ate all the fish fingers, so we had to moonwalk until sunrise.", vote.entries[goose].text)
        val story = phone("kwesi")["question"]!!.jsonObject["stories"]!!.jsonArray[goose].jsonArray.map { it.jsonObject }
        assertEquals(listOf("goose", "fish fingers", "moonwalk"), story.filter { it["f"]!!.jsonPrimitive.content == "true" }.map { it["t"]!!.jsonPrimitive.content })
        night.answer("kwesi", choice(goose)); night.answer("leo", choice(goose))
        night.reveal("ama")
        assertEquals(2, s.scores["ama"])
    }

    // Split the Room

    private val split = """
        # Split
        players: 2-8
        ## fill
        split: true
        template: Would you {x} for a million dollars?
    """

    @Test fun `split - everyone sees the dilemma, then votes on every one but their own`() {
        play(split, "Ama", "Kwesi", "Leo", "Maya")
        val q = phone("ama")["question"]!!.jsonObject
        assertEquals("Would you ___ for a million dollars?", q["prompt"]!!.jsonPrimitive.content)
        assertEquals("Would you {x} for a million dollars?", q["template"]!!.jsonPrimitive.content)
        night.answer("ama", values("x" to "shave your head")); night.answer("kwesi", values("x" to "eat a live spider"))
        night.answer("leo", values("x" to "move to Antarctica")); night.answer("maya", values("x" to "never use your phone"))
        assertTrue(s.play!!.content is SplitVoteContent)
        val vote = s.play as SplitVotePlay
        fun i(who: String) = vote.entries.indexOfFirst { it.author == who }
        assertEquals(Outcome.Refused(Refusal.INVALID_ANSWER), night.answer("ama", yesNo(i("ama") to true)))
        night.answer("ama", yesNo(i("kwesi") to false, i("leo") to true))
        assertFalse(vote.hasAnswered("ama")) // Maya's still to do
        night.answer("ama", yesNo(i("kwesi") to false, i("leo") to true, i("maya") to true))
        assertTrue(vote.hasAnswered("ama"))
        assertNull(s.deadline.takeIf { s.roundState != RoundState.OPEN })
    }

    @Test fun `split - up to 3 points, more the closer the room lands to 50-50`() {
        play(split, "Ama", "Kwesi", "Leo", "Maya")
        night.answer("ama", values("x" to "shave your head")); night.answer("kwesi", values("x" to "eat a live spider"))
        night.answer("leo", values("x" to "move to Antarctica")); night.answer("maya", values("x" to "never use your phone"))
        val vote = s.play as SplitVotePlay
        fun i(who: String) = vote.entries.indexOfFirst { it.author == who }
        // Ama's head: 2 yes 1 no (2 pts). Kwesi's spider: 3 no (0). Leo's Antarctica: 1 yes 1 no... set below.
        night.answer("kwesi", yesNo(i("ama") to true, i("leo") to true, i("maya") to false))
        night.answer("leo", yesNo(i("ama") to true, i("kwesi") to false, i("maya") to true))
        night.answer("maya", yesNo(i("ama") to false, i("kwesi") to false, i("leo") to false))
        night.answer("ama", yesNo(i("kwesi") to false, i("leo") to true, i("maya") to true))
        assertEquals(RoundState.LOCKED, s.roundState)
        night.reveal("ama")
        assertEquals(2, vote.pointsFor(i("ama")))   // 2 yes, 1 no
        assertEquals(0, vote.pointsFor(i("kwesi"))) // 0 yes, 3 no
        assertEquals(2, vote.pointsFor(i("leo")))   // 2 yes, 1 no
        assertEquals(mapOf("ama" to 2, "kwesi" to 0, "leo" to 2, "maya" to 2), s.scores)
        val reveal = phone("ama")["reveal"]!!.jsonObject["entries"]!!.jsonArray[i("kwesi")].jsonObject
        assertEquals(3, reveal["no"]!!.jsonArray.size)
    }
}
