package build.didi.dijo.tv.core.game

import build.didi.dijo.tv.core.game.block.ChainItem
import build.didi.dijo.tv.core.game.block.PictionaryPlay
import build.didi.dijo.tv.core.game.block.TelestrationsBlock
import build.didi.dijo.tv.core.game.block.TelestrationsPhase
import build.didi.dijo.tv.core.game.block.TelestrationsPlay
import build.didi.dijo.tv.core.game.night.Night
import build.didi.dijo.tv.core.game.night.Outcome
import build.didi.dijo.tv.core.game.night.Refusal
import build.didi.dijo.tv.core.game.night.RoundState
import build.didi.dijo.tv.core.game.wire.PhoneView
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Wave 4 (D31) through the real night: Pictionary and Telestrations. */
class DrawingGamesTest {
    private var now = 0L
    private val night = Night(Random(11)) { now }
    private val s get() = night.session!!
    private fun json(text: String): JsonElement = Json.parseToJsonElement(text)
    private fun text(t: String) = json("""{"text":"$t"}""")
    private fun stroke(id: Int, vararg p: Int) = json("""{"draw":{"id":$id,"c":0,"w":0,"p":[${p.joinToString(",")}]}}""")
    private fun question(id: String) = PhoneView.of(night, id, now)["game"]!!.jsonObject["round"]!!.jsonObject["question"]!!.jsonObject
    private fun shipped(name: String) = GameLoader.load(name, File(System.getProperty("gamesDir") ?: "../../games", "$name.md").readText())

    private fun play(game: LoadedGame, names: List<String>) {
        assertTrue(game.playable, "unsupported: ${game.unsupported} ${game.warnings}")
        names.forEach { night.join(it, null).getOrThrow() }
        night.pickGame(game)
        names.forEach { night.optIn(it.lowercase(), true) }
        assertEquals(Outcome.Ok, night.start(names.first().lowercase()))
    }

    // ---- Pictionary ----

    private val four = listOf("Ama", "Kwesi", "Leo", "Maya")
    private val pic get() = s.play as PictionaryPlay

    /** Plays the Input round: each player writes two words to draw. */
    private fun writeWords() {
        mapOf("ama" to listOf("Teapot", "Kite"), "kwesi" to listOf("Bicycle", "Moon"), "leo" to listOf("Umbrella", "Crown"), "maya" to listOf("Banana", "Anchor"))
            .forEach { (who, w) -> night.answer(who, json("""{"texts":["${w[0]}","${w[1]}"]}""")) }
    }

    @Test fun `pictionary - the drawer picks 1 of 3 words, players' words mixed in, never their own`() {
        play(shipped("pictionary"), four)
        assertEquals(1, s.game.roundCount)
        writeWords()
        assertEquals("ama", pic.drawer)
        val options = pic.options
        assertEquals(3, options.size)
        assertTrue(options.any { it.byPlayer } && options.any { !it.byPlayer }, "$options")
        assertTrue(options.none { it.word in listOf("Teapot", "Kite") }) // never Ama's own
        // Only the drawer's phone gets the options; nobody else sees a word.
        assertEquals(3, question("ama")["options"]!!.jsonArray.size)
        assertNull(question("kwesi")["options"]); assertNull(question("kwesi")["word"])
        assertEquals(Outcome.Refused(Refusal.NOT_YOUR_TURN), night.answer("kwesi", text("teapot")))
        assertEquals(Outcome.Ok, night.answer("ama", json("""{"pick":1}""")))
        assertEquals(options[1].word, pic.word)
        assertEquals(options[1].word, question("ama")["word"]!!.jsonPrimitive.content)
        assertNull(question("kwesi")["word"])
        assertFalse(pic.questionView().containsKey("word")) // the TV's view: never the word
    }

    @Test fun `pictionary - the drawing grows stroke by stroke, and only the drawer draws`() {
        play(shipped("pictionary"), four)
        writeWords()
        night.answer("ama", json("""{"pick":0}"""))
        assertEquals(Outcome.Ok, night.answer("ama", stroke(1, 10, 10, 20, 20)))
        assertEquals(Outcome.Ok, night.answer("ama", stroke(1, 10, 10, 20, 20, 30, 30))) // the same stroke, grown
        assertEquals(Outcome.Ok, night.answer("ama", stroke(2, 50, 50, 60, 60)))
        assertEquals(listOf(6, 4), pic.sketch.strokes.map { it.points.size })
        assertEquals(Outcome.Refused(Refusal.INVALID_ANSWER), night.answer("ama", stroke(3, 999, 10, 20, 20))) // off the page
        assertEquals(Outcome.Ok, night.answer("ama", json("""{"undo":true}""")))
        assertEquals(1, pic.sketch.strokes.size)
        assertEquals(Outcome.Refused(Refusal.INVALID_ANSWER), night.answer("kwesi", stroke(9, 1, 1, 2, 2)))
        assertEquals(Outcome.Ok, night.answer("ama", json("""{"clear":true}""")))
        assertTrue(pic.sketch.strokes.isEmpty())
    }

    @Test fun `pictionary - several get it, 3 then 2 then 1, and the drawer 1 per right guess`() {
        play(shipped("pictionary"), four)
        writeWords()
        night.answer("ama", json("""{"pick":0}"""))
        val word = pic.word!!
        night.answer("leo", text("something else"))
        assertEquals("something else", pic.wrong.single().text)
        night.answer("leo", text(word.uppercase() + "!"))
        assertEquals(Outcome.Refused(Refusal.INVALID_ANSWER), night.answer("leo", text("again"))) // got it already
        assertEquals(word, question("leo")["word"]!!.jsonPrimitive.content)
        assertEquals(3, question("leo")["points"]!!.jsonPrimitive.int)
        night.answer("kwesi", text(word))
        assertEquals("ama", pic.drawer) // Maya hasn't got it yet: the turn goes on
        night.answer("maya", text(word))
        // Everyone got it: Kwesi's turn, choosing.
        assertEquals("kwesi", pic.drawer)
        assertEquals(mapOf("leo" to 3, "kwesi" to 2, "maya" to 1, "ama" to 3), pic.turns.single().points)
        assertNotNull(question("leo")["lastTurn"])
    }

    @Test fun `pictionary - out of time choosing picks the first word, out of time drawing ends the turn, then the summary`() {
        play(shipped("pictionary"), four)
        writeWords()
        val first = pic.options.first().word
        now += 15_000; night.tick()
        assertEquals(first, pic.word)
        night.answer("kwesi", text(first))
        now += 60_000; night.tick()
        assertEquals("kwesi", pic.drawer)
        assertEquals(Outcome.Ok, night.answer("leo", json("""{"skip":true}"""))) // Kwesi isn't ready: skipped
        assertEquals("leo", pic.drawer)
        repeat(2) { night.answer(pic.drawer!!, json("""{"pick":0}""")); now += 60_000; night.tick() }
        assertEquals(RoundState.REVEAL, s.roundState)
        assertEquals(mapOf("kwesi" to 3, "ama" to 1), s.play!!.points())
    }

    @Test fun `pictionary - a word is never offered twice in a game`() {
        play(shipped("pictionary"), four)
        writeWords()
        val offered = mutableListOf<String>()
        repeat(4) { night.answer(pic.drawer!!, json("""{"pick":0}""")); offered += pic.word!!; now += 60_000; night.tick() }
        assertEquals(offered.distinct(), offered)
    }

    // ---- Telestrations ----

    private val tel get() = s.play as TelestrationsPlay

    /** Everyone does the current step: draws a line and is done, or guesses. */
    private fun everyoneDoes(ids: List<String>, guess: (String) -> String = { "guess by $it" }) {
        val drawing = tel.phase == TelestrationsPhase.DRAW
        ids.forEach { who ->
            if (drawing) { night.answer(who, stroke(1, 0, 0, 100, 100)); night.answer(who, json("""{"done":true}""")) } else night.answer(who, text(guess(who)))
        }
    }

    private fun writeAll(ids: List<String>) = ids.forEach { night.answer(it, text("start $it")) }

    @Test fun `telestrations - even group, you draw your own word first, every chain passes everyone and ends on a guess`() {
        val names = listOf("Ama", "Kwesi", "Leo", "Maya")
        val ids = names.map { it.lowercase() }
        play(shipped("telestrations"), names)
        writeAll(ids)
        assertEquals(TelestrationsPhase.DRAW, tel.phase)
        assertEquals(4, tel.steps)
        ids.forEach { assertEquals("start $it", question(it)["prompt"]!!.jsonPrimitive.content) } // your own
        repeat(4) { everyoneDoes(ids) }
        assertEquals(TelestrationsPhase.SHOW, tel.phase)
        tel.chains.forEach { chain ->
            assertEquals(5, chain.size)
            assertEquals(ids.toSet(), chain.drop(1).map(ChainItem::author).toSet()) // everyone, once each
            assertEquals(chain.first().author, chain[1].author) // you drew your own
            assertFalse(chain.last().isDrawing) // ends on a guess
        }
    }

    @Test fun `telestrations - odd group, your word goes straight to the next person, still ending on a guess`() {
        val names = listOf("Ama", "Kwesi", "Leo", "Maya", "Sam")
        val ids = names.map { it.lowercase() }
        play(shipped("telestrations"), names)
        writeAll(ids)
        assertEquals(4, tel.steps)
        assertEquals("start ama", question("kwesi")["prompt"]!!.jsonPrimitive.content)
        repeat(4) { everyoneDoes(ids) }
        tel.chains.forEach { chain ->
            assertEquals(5, chain.size)
            assertEquals(ids.toSet(), chain.map(ChainItem::author).toSet()) // the writer plus everyone else, once each
            assertFalse(chain.last().isDrawing)
        }
    }

    @Test fun `telestrations - the next player gets the drawing to guess, unfinished work is passed on`() {
        val names = listOf("Ama", "Kwesi", "Leo", "Maya")
        val ids = names.map { it.lowercase() }
        play(shipped("telestrations"), names)
        night.answer("ama", text("A cat on a skateboard"))
        now += 45_000; night.tick() // the others didn't write: they get suggestions
        assertTrue(tel.chains.all { it.single().text!!.isNotBlank() })
        night.answer("ama", stroke(1, 0, 0, 200, 150))
        now += 60_000; night.tick() // nobody pressed Done: drawings go on as they stand
        assertEquals(TelestrationsPhase.GUESS, tel.phase)
        val toGuess = ids.first { tel.taskOf(it)?.author == "ama" }
        assertEquals(1, question(toGuess)["strokes"]!!.jsonArray.size)
        now += 20_000; night.tick()
        assertTrue(tel.chains.all { it.last().text == TelestrationsBlock.NO_GUESS })
    }

    @Test fun `telestrations - the driver steps through each chain, everyone votes for its funniest moment`() {
        val names = listOf("Ama", "Kwesi", "Leo", "Maya")
        val ids = names.map { it.lowercase() }
        play(shipped("telestrations"), names)
        writeAll(ids)
        repeat(4) { everyoneDoes(ids) }
        assertEquals(Outcome.Refused(Refusal.NOT_THE_DRIVER), night.answer("kwesi", json("""{"next":true}""")))
        repeat(5) { night.answer("ama", json("""{"next":true}""")) }
        assertEquals(5, tel.shown)
        assertEquals(TelestrationsPhase.VOTE, tel.phase)
        val chain = tel.chains[0]
        val own = chain.indexOfFirst { it.author == "kwesi" }
        assertEquals(Outcome.Refused(Refusal.INVALID_ANSWER), night.answer("kwesi", json("""{"vote":$own}""")))
        val funny = chain.indexOfLast { it.author == "leo" }
        ids.filter { it != "leo" }.forEach { night.answer(it, json("""{"vote":$funny}""")) }
        night.answer("leo", json("""{"vote":0}"""))
        assertEquals(TelestrationsPhase.RESULT, tel.phase)
        assertEquals(listOf(funny), tel.winners(0))
        // The other three chains, nobody voting in time.
        night.answer("ama", json("""{"next":true}"""))
        repeat(3) {
            repeat(5) { night.answer("ama", json("""{"next":true}""")) }
            now += 30_000; night.tick()
            night.answer("ama", json("""{"next":true}"""))
        }
        assertEquals(RoundState.REVEAL, s.roundState)
        assertEquals(mapOf("leo" to 3, "ama" to 1), s.play!!.points())
    }

    // ---- Two players (Wavelength, Heads Up and Pictionary are 2–16) ----

    @Test fun `two players - pictionary, each draws once and the turn ends when the other gets it`() {
        play(shipped("pictionary"), listOf("Ama", "Kwesi"))
        night.answer("ama", json("""{"texts":["Teapot","Kite"]}""")); night.answer("kwesi", json("""{"texts":["Moon","Bicycle"]}"""))
        assertTrue(pic.options.none { it.word in listOf("Teapot", "Kite") })
        assertTrue(pic.options.any { it.byPlayer }) // Kwesi's words are offered to Ama
        night.answer("ama", json("""{"pick":0}"""))
        night.answer("kwesi", text(pic.word!!))
        assertEquals("kwesi", pic.drawer) // the only guesser got it: straight on
        night.answer("kwesi", json("""{"pick":0}"""))
        night.answer("ama", text(pic.word!!))
        assertEquals(RoundState.REVEAL, s.roundState)
        assertEquals(mapOf("kwesi" to 4, "ama" to 4), s.play!!.points()) // 3 for guessing, 1 for drawing, each
    }
}
