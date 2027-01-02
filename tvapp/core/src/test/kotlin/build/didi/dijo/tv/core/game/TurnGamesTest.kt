package build.didi.dijo.tv.core.game

import build.didi.dijo.tv.core.game.block.HeadsUpPlay
import build.didi.dijo.tv.core.game.block.ImposterCluePlay
import build.didi.dijo.tv.core.game.block.ImposterStealPlay
import build.didi.dijo.tv.core.game.block.ImposterVotePlay
import build.didi.dijo.tv.core.game.block.WavelengthCluePlay
import build.didi.dijo.tv.core.game.block.WavelengthGuessPlay
import build.didi.dijo.tv.core.game.night.Night
import build.didi.dijo.tv.core.game.night.Outcome
import build.didi.dijo.tv.core.game.night.Refusal
import build.didi.dijo.tv.core.game.night.RoundState
import build.didi.dijo.tv.core.game.wire.PhoneView
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Wave 3 (D31) through the real night: Wavelength, Imposter and Heads Up. */
class TurnGamesTest {
    private var now = 0L
    private val night = Night(Random(7)) { now }
    private val s get() = night.session!!
    private val names = listOf("Ama", "Kwesi", "Leo", "Maya")
    private val ids = names.map { it.lowercase() }
    private fun json(text: String): JsonElement = Json.parseToJsonElement(text)
    private fun text(t: String) = json("""{"text":"$t"}""")
    private fun question(id: String) = PhoneView.of(night, id, now)["game"]!!.jsonObject["round"]!!.jsonObject["question"]!!.jsonObject
    private fun shipped(name: String) = GameLoader.load(name, File(System.getProperty("gamesDir") ?: "../../games", "$name.md").readText())

    private fun play(game: LoadedGame, watcher: String? = null) {
        assertTrue(game.playable, "unsupported: ${game.unsupported} ${game.warnings}")
        names.forEach { night.join(it, null).getOrThrow() }
        watcher?.let { night.join(it, null).getOrThrow() }
        night.pickGame(game)
        ids.forEach { night.optIn(it, true) }
        watcher?.let { night.optIn(it.lowercase(), false) }
        assertEquals(Outcome.Ok, night.start("ama"))
    }

    // ---- Wavelength ----

    @Test fun `wavelength - the clue-giver takes turns, in opt-in order`() {
        play(shipped("wavelength"))
        assertEquals(6, s.game.roundCount)
        val givers = (1..4).map {
            val giver = (s.play as WavelengthCluePlay).giver!!
            night.answer(giver, text("lukewarm"))
            ids.filter { it != giver }.forEach { night.answer(it, json("""{"dial":50}""")) }
            night.reveal("ama")
            night.next("ama")
            giver
        }
        assertEquals(ids, givers)
    }

    @Test fun `wavelength - only the clue-giver sees the target, and only they give the clue`() {
        play(shipped("wavelength"))
        val clue = s.play as WavelengthCluePlay
        assertEquals(clue.target, question("ama")["target"]!!.jsonPrimitive.int)
        assertNull(question("kwesi")["target"])
        assertEquals(Outcome.Refused(Refusal.INVALID_ANSWER), night.answer("kwesi", text("hot")))
        assertEquals(Outcome.Ok, night.answer("ama", text("A cup of tea")))
        // The clue is in: the dials open for everyone else.
        val guess = s.play as WavelengthGuessPlay
        assertEquals("A cup of tea", question("kwesi")["clue"]!!.jsonPrimitive.content)
        assertNull(question("kwesi")["target"])
        assertEquals(Outcome.Refused(Refusal.INVALID_ANSWER), night.answer("ama", json("""{"dial":40}""")))
        assertEquals(Outcome.Refused(Refusal.INVALID_ANSWER), night.answer("kwesi", json("""{"dial":101}""")))
        assertEquals(clue.target, guess.target)
    }

    @Test fun `wavelength - bullseye 3, close 2, nearby 1, and the clue-giver gets the average`() {
        play(shipped("wavelength"))
        val target = (s.play as WavelengthCluePlay).target
        night.answer("ama", text("A cup of tea"))
        fun dial(who: String, off: Int) = night.answer(who, json("""{"dial":${(target + off).coerceIn(0, 100)}}"""))
        val sign = if (target > 50) -1 else 1
        dial("kwesi", 0); dial("leo", 10 * sign); dial("maya", 40 * sign)
        assertEquals(RoundState.LOCKED, s.roundState)
        night.reveal("ama")
        val pts = s.play!!.points()
        assertEquals(3, pts["kwesi"]); assertEquals(2, pts["leo"]); assertEquals(0, pts["maya"])
        assertEquals(2, pts["ama"]) // (3 + 2 + 0) / 3, rounded
    }

    // ---- Imposter (D41: everyone writes at once, two rounds) ----

    private val clue get() = s.play as ImposterCluePlay
    private val word get() = clue.content.case.word

    /** Everyone sends a clue; the round closes by itself once the last one is in. */
    private fun clueRound(say: (String) -> String = { "fork" }) {
        val p = clue
        p.imposterCase.order.forEach { assertEquals(Outcome.Ok, night.answer(it, text(say(it)))) }
    }

    private fun toVote(): ImposterCluePlay {
        val first = clue
        repeat(2) {
            clueRound()
            assertEquals(RoundState.REVEAL, s.roundState) // talk it over
            night.next("ama")
        }
        assertTrue(s.play is ImposterVotePlay)
        return first
    }

    @Test fun `imposter - three cases of two clue rounds, 90 seconds each, the hint in round 1 only`() {
        play(shipped("imposter"), watcher = "Sam")
        assertEquals(3, s.game.roundCount)
        assertEquals(3 * 4, s.rounds.size) // each case: 2 clue rounds, the vote, the steal
        assertEquals(now + 90_000, s.deadline)
        val imp = clue.imposterCase.imposter!!
        val hint = question(imp)["hint"]!!.jsonPrimitive.content
        assertNotEquals(word, hint)
        assertNull(question(imp)["word"])
        ids.filter { it != imp }.forEach { assertEquals(word, question(it)["word"]!!.jsonPrimitive.content) }
        assertNull(question("sam")["word"]) // watchers see what the TV sees
        // Nobody is named as the imposter anywhere but on their own phone.
        (ids.filter { it != imp } + "sam").forEach { assertFalse("imposter" in question(it).toString()) }
        clueRound(); night.next("ama")
        assertEquals(2, clue.content.turn)
        assertNull(question(imp)["hint"])
    }

    @Test fun `imposter - everyone writes at once, clues stay hidden until the last one is in`() {
        play(shipped("imposter"))
        val order = clue.imposterCase.order
        order.dropLast(1).forEachIndexed { i, who -> assertEquals(Outcome.Ok, night.answer(who, text("clue$i"))) }
        assertEquals(RoundState.OPEN, s.roundState)
        assertEquals(order.dropLast(1).toSet(), clue.done)
        // Nobody can read a clue before the round closes: not the TV's data, not any phone.
        assertTrue(clue.imposterCase.clues.isEmpty())
        ids.forEach { assertFalse("clue0" in question(it).toString()) }
        night.answer(order.last(), text("last"))
        assertEquals(RoundState.REVEAL, s.roundState)
        assertEquals(order.associateWith { listOf(if (it == order.last()) "last" else "clue${order.indexOf(it)}") }, clue.imposterCase.clues.mapValues { it.value.toList() })
    }

    @Test fun `imposter - a clue can't give the word away, except the imposter's`() {
        play(shipped("imposter"))
        val imp = clue.imposterCase.imposter!!
        val other = ids.first { it != imp }
        assertEquals(Outcome.Refused(Refusal.GIVES_IT_AWAY), night.answer(other, text("the $word!")))
        assertEquals(Outcome.Ok, night.answer(other, text("sent, then changed")))
        assertEquals(Outcome.Ok, night.answer(other, text("changed")))
        // Refusing the imposter would tell them the word.
        assertEquals(Outcome.Ok, night.answer(imp, text(word)))
    }

    @Test fun `imposter - when time runs out, what you typed counts, and an empty box is no clue`() {
        play(shipped("imposter"))
        val imp = clue.imposterCase.imposter!!
        val (a, b, c) = ids.filter { it != imp }
        night.answer(a, text("sent"))
        night.answer(b, json("""{"draft":"half a thou"}"""))
        night.answer(c, json("""{"draft":"my $word"}""")) // a draft that gives it away is dropped
        night.answer(imp, json("""{"draft":"  "}"""))
        assertEquals(setOf(a), clue.done) // a draft isn't a sent clue
        repeat(90_000 / 250 + 4) { now += 250; night.tick() }
        assertEquals(RoundState.REVEAL, s.roundState)
        val clues = clue.imposterCase.clues.mapValues { it.value.single() }
        assertEquals(mapOf(a to "sent", b to "half a thou", c to null, imp to null), clues)
    }

    @Test fun `imposter - caught, then a right guess steals the case`() {
        play(shipped("imposter"))
        val secret = word
        val imp = toVote().imposterCase.imposter!!
        assertEquals(Outcome.Refused(Refusal.INVALID_ANSWER), night.answer(imp, json("""{"choice":"$imp"}""")))
        ids.forEach { who -> night.answer(who, json("""{"choice":"${if (who == imp) ids.first { it != imp } else imp}"}""")) }
        val steal = s.play as ImposterStealPlay
        assertTrue(steal.caught)
        assertEquals(imp, question(ids.first { it != imp })["imposter"]!!.jsonPrimitive.content)
        assertEquals(Outcome.Ok, night.answer(imp, text("a ${secret.lowercase()}")))
        night.reveal("ama")
        assertEquals(mapOf(imp to 2), s.play!!.points())
    }

    @Test fun `imposter - caught with a wrong guess, each catcher scores`() {
        play(shipped("imposter"))
        val imp = toVote().imposterCase.imposter!!
        val others = ids.filter { it != imp }
        others.dropLast(1).forEach { night.answer(it, json("""{"choice":"$imp"}""")) }
        night.answer(others.last(), json("""{"choice":"${others.first()}"}"""))
        night.answer(imp, json("""{"choice":"${others.first()}"}"""))
        night.answer(imp, text("not even close"))
        night.reveal("ama")
        assertEquals(others.dropLast(1).associateWith { 1 }, s.play!!.points())
    }

    @Test fun `imposter - escaped, 1 point plus 1 per player fooled, and no guess is asked for`() {
        play(shipped("imposter"))
        val imp = toVote().imposterCase.imposter!!
        val others = ids.filter { it != imp }
        val scapegoat = others.first()
        others.forEach { who -> night.answer(who, json("""{"choice":"${if (who == scapegoat) others.last() else scapegoat}"}""")) }
        night.answer(imp, json("""{"choice":"$scapegoat"}"""))
        assertEquals(RoundState.LOCKED, s.roundState) // nothing to guess: straight to the reveal
        assertFalse("imposter" in question(scapegoat).toString())
        night.reveal("ama")
        assertEquals(mapOf(imp to 4), s.play!!.points()) // 1 + all three fooled
    }

    @Test fun `imposter - every case has a hint that isn't its word, and words don't repeat`() {
        val cases = shipped("imposter").rounds.filterIsInstance<build.didi.dijo.tv.core.game.block.ImposterClueContent>().filter { it.turn == 1 }.map { it.case }
        assertTrue(cases.size >= 30, "${cases.size} cases")
        cases.forEach { assertTrue(it.hint.isNotBlank() && !it.hint.equals(it.word, ignoreCase = true), "$it") }
        assertEquals(cases.size, cases.map { it.word.lowercase() }.distinct().size)
    }

    @Test fun `imposter - the tutorial's word is never dealt in a real game`() {
        val word = build.didi.dijo.tv.core.tutorial.Tutorials.TUTORIAL_WORD
        val cases = shipped("imposter").rounds.filterIsInstance<build.didi.dijo.tv.core.game.block.ImposterClueContent>().map { it.case }
        assertTrue(cases.none { it.word.equals(word, ignoreCase = true) }, "$word is a game word")
        // And the tutorial really shows that word (so this test guards the right thing).
        assertTrue(word in build.didi.dijo.tv.core.tutorial.Tutorials.of("imposter")!!.beats.first().scene.parts.toString())
    }

    // ---- Heads Up ----

    private fun word(id: String) = question(id)["word"]?.jsonPrimitive?.content

    @Test fun `heads up - the hot seat starts their turn, the word is on everyone else's phone, never theirs or the TV's`() {
        play(shipped("heads-up"), watcher = "Sam")
        assertEquals(2, s.game.roundCount)
        val p = s.play as HeadsUpPlay
        assertEquals("ama", p.hotSeat)
        assertEquals(Outcome.Refused(Refusal.NOT_YOUR_TURN), night.answer("kwesi", json("""{"start":true}""")))
        assertEquals(Outcome.Ok, night.answer("ama", json("""{"start":true}""")))
        assertNull(word("ama"))
        assertEquals(p.word, word("kwesi"))
        assertEquals(p.word, word("sam"))
        assertFalse(p.questionView().containsKey("word"))
        assertEquals(60_000L, PhoneView.of(night, "kwesi", now)["game"]!!.jsonObject["round"]!!.jsonObject["deadline"]!!.jsonPrimitive.content.toLong())
    }

    @Test fun `heads up - got it and pass, the turn ends on time, everyone takes one turn`() {
        play(shipped("heads-up"))
        val p = s.play as HeadsUpPlay
        night.answer("ama", json("""{"start":true}"""))
        val first = p.word!!
        night.answer("ama", json("""{"got":true}"""))
        night.answer("ama", json("""{"pass":true}"""))
        night.answer("ama", json("""{"got":true}"""))
        assertEquals(2, p.gotSoFar)
        now += 60_000
        night.tick()
        assertEquals("kwesi", p.hotSeat)
        assertEquals(first, p.turns.single().got.first())
        // Kwesi starts; Leo left the room, so someone skips him; Maya plays.
        night.answer("kwesi", json("""{"start":true}""")); night.answer("kwesi", json("""{"got":true}"""))
        now += 60_000; night.tick()
        assertEquals(Outcome.Refused(Refusal.INVALID_ANSWER), night.answer("leo", json("""{"skip":true}""")))
        assertEquals(Outcome.Ok, night.answer("maya", json("""{"skip":true}""")))
        night.answer("maya", json("""{"start":true}"""))
        now += 60_000; night.tick()
        // Everyone has had a turn: the round's summary shows at once.
        assertEquals(RoundState.REVEAL, s.roundState)
        assertEquals(mapOf("ama" to 2, "kwesi" to 1), p.points())
        night.next("ama")
        assertEquals("At a party", (s.play as HeadsUpPlay).content.category)
    }

    // ---- Two players (Wavelength, Heads Up and Pictionary are 2–16) ----

    private fun playTwo(game: LoadedGame) {
        assertTrue(game.playable && 2 in game.players, "${game.id}: ${game.players}")
        listOf("Ama", "Kwesi").forEach { night.join(it, null).getOrThrow() }
        night.pickGame(game)
        listOf("ama", "kwesi").forEach { night.optIn(it, true) }
        assertEquals(Outcome.Ok, night.start("ama"))
    }

    @Test fun `two players - wavelength, you take turns giving the clue and guessing`() {
        playTwo(shipped("wavelength"))
        repeat(2) { round ->
            val giver = (s.play as WavelengthCluePlay).giver!!
            assertEquals(listOf("ama", "kwesi")[round], giver)
            val guesser = if (giver == "ama") "kwesi" else "ama"
            night.answer(giver, text("lukewarm"))
            val target = (s.play as WavelengthGuessPlay).target
            night.answer(guesser, json("""{"dial":$target}"""))
            assertEquals(RoundState.LOCKED, s.roundState) // the only guess closes the dials
            night.reveal("ama")
            assertEquals(mapOf(guesser to 3, giver to 3), s.play!!.points())
            night.next("ama")
        }
    }

    @Test fun `two players - heads up, one guesses while the other describes, then swap`() {
        playTwo(shipped("heads-up"))
        val p = s.play as HeadsUpPlay
        night.answer("ama", json("""{"start":true}"""))
        assertNull(question("ama")["word"])
        assertEquals(p.word, question("kwesi")["word"]!!.jsonPrimitive.content)
        night.answer("ama", json("""{"got":true}"""))
        now += 60_000; night.tick()
        night.answer("kwesi", json("""{"start":true}"""))
        night.answer("kwesi", json("""{"got":true}""")); night.answer("kwesi", json("""{"got":true}"""))
        now += 60_000; night.tick()
        assertEquals(RoundState.REVEAL, s.roundState)
        assertEquals(mapOf("ama" to 1, "kwesi" to 2), p.points())
    }
}
