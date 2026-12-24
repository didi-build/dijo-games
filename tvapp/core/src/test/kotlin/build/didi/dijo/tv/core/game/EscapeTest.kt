package build.didi.dijo.tv.core.game

import build.didi.dijo.tv.core.game.escape.CodeContent
import build.didi.dijo.tv.core.game.escape.EscapeTrack
import build.didi.dijo.tv.core.game.escape.LockPlay
import build.didi.dijo.tv.core.game.escape.LockStep
import build.didi.dijo.tv.core.game.escape.LockType
import build.didi.dijo.tv.core.game.escape.RoomQuestion
import build.didi.dijo.tv.core.game.escape.RunContent
import build.didi.dijo.tv.core.game.escape.RunPlay
import build.didi.dijo.tv.core.game.escape.RunStep
import build.didi.dijo.tv.core.game.escape.ScrambleContent
import build.didi.dijo.tv.core.game.night.MemoryQuestionHistory
import build.didi.dijo.tv.core.game.night.Night
import build.didi.dijo.tv.core.game.night.Outcome
import build.didi.dijo.tv.core.game.night.Phase
import build.didi.dijo.tv.core.game.night.RoundState
import build.didi.dijo.tv.core.game.tv.TvState
import build.didi.dijo.tv.core.game.wire.PhoneView
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.File
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Trivia Escape (D36): rooms of questions, Locks after wrong answers, ghosts, and The Run. */
class EscapeTest {
    private var now = 1_000L
    private val night = Night(Random(7), MemoryQuestionHistory()) { now }
    private val s get() = night.session!!
    private val trivia = GameLoader.load("trivia", File(System.getProperty("gamesDir") ?: "../../games", "trivia.md").readText())
    private val who = listOf("ama", "kwesi", "leo", "maya")

    private fun start(players: List<String> = who) {
        players.forEach { night.join(it.replaceFirstChar(Char::uppercase), null).getOrThrow() }
        assertEquals(Outcome.Ok, night.pickGame(trivia))
        players.forEach { night.optIn(it, true) }
        assertEquals(Outcome.Ok, night.start(players.first()))
    }

    private val question get() = s.play!!.content as RoomQuestion
    private val lock get() = s.play as LockPlay
    private fun choice(i: Int) = buildJsonObject { put("choice", i) }
    private fun track() = TvState.of(night).game!!.escape!!

    /** Everyone answers the room question: the [wrong] ones pick a wrong answer. Then the reveal. */
    private fun ask(wrong: Set<String> = emptySet()) {
        val q = question.guess
        s.players.forEach { night.answer(it, choice(if (it in wrong) (q.correct + 1) % q.options.size else q.correct)) }
        assertEquals(Outcome.Ok, night.reveal(s.players.first()))
    }

    private fun next() { assertEquals(Outcome.Ok, night.next(s.players.first())); now += 1_000 }

    @Test fun `the game - five rooms, 48 codes, 48 words and 32 Run questions, all clean`() {
        assertTrue(trivia.playable, "${trivia.unsupported} ${trivia.warnings}")
        assertEquals(emptyList(), trivia.warnings)
        assertEquals("Trivia Escape", trivia.title)
        assertEquals(listOf("The Hall", "The Kitchen", "The Library", "The Attic", "The Cellar"), trivia.rooms)
        assertEquals(10, trivia.roundCount)
        assertEquals(48, trivia.rounds.count { it is CodeContent })
        assertEquals(48, trivia.rounds.count { it is ScrambleContent })
        assertEquals(32, trivia.rounds.count { it is RunContent })
        trivia.categories.forEach { c ->
            assertEquals(6, trivia.rounds.count { it is CodeContent && it.subject == c }, c)
            assertEquals(6, trivia.rounds.count { it is ScrambleContent && it.subject == c }, c)
            assertEquals(4, trivia.rounds.count { it is RunContent && it.subject == c }, c)
        }
        assertTrue(trivia.rounds.filterIsInstance<RunContent>().all { it.correct.size in 2..4 && it.options.size == 6 })
    }

    @Test fun `Locks and The Run only play in a game with rooms`() {
        val g = GameLoader.load("x", "# X\n\n## code\nprompt: How many?\nanswer: 3\n")
        assertFalse(g.playable)
        assertEquals(listOf("code"), g.unsupported)
    }

    @Test fun `each room asks two questions from a chosen category, each followed by its Lock, then The Run`() {
        who.forEach { night.join(it, null).getOrThrow() }
        night.pickGame(trivia)
        who.forEach { night.optIn(it, true) }
        night.chooseCategories("ama", listOf("Music", "Sport"))
        night.start("ama")
        val rooms = s.rounds.filterIsInstance<RoomQuestion>()
        assertEquals(10, rooms.size)
        assertEquals(trivia.rooms.flatMap { listOf(it, it) }, rooms.map { it.room.name })
        assertTrue(rooms.all { it.guess.subject in setOf("Music", "Sport") })
        assertTrue(rooms.chunked(2).all { it[0].guess.subject == it[1].guess.subject }, "both of a room's questions share its category")
        assertEquals(2, rooms.map { it.room.category }.distinct().size)
        s.rounds.take(20).chunked(2).forEach { (q, l) -> assertTrue(q is RoomQuestion && l is LockStep) }
        assertEquals(8, s.rounds.drop(20).count { it is RunStep })
        assertEquals(10, s.roundTotal - 8, "The Run's questions count as rounds after the ten")
    }

    @Test fun `a right answer is a step forward, and when everyone is right there is no Lock`() {
        start()
        ask()
        assertEquals(who.associateWith { 1 }, track().positions)
        assertEquals(who.associateWith { 1 }, track().moves)
        next()
        assertTrue(s.play!!.content is RoomQuestion, "the Lock with nobody in it was skipped")
        assertEquals(1, s.rounds.indexOf(question) / 2)
    }

    @Test fun `a wrong answer locks you in, and the Locks take turns - door, code, word`() {
        start()
        val types = mutableListOf<LockType>()
        // Maya fails the door (no pick), Kwesi the code (no number); Leo faces the third.
        listOf("maya", "kwesi", "leo").forEach { victim ->
            ask(wrong = setOf(victim))
            next()
            assertEquals(setOf(victim), lock.locked)
            types += lock.type
            night.reveal("ama")
            next()
        }
        assertEquals(listOf(LockType.DOOR, LockType.CODE, LockType.SCRAMBLE), types)
    }

    @Test fun `the trap vote decides the trapped door, and picking it fails the Lock`() {
        start()
        ask(wrong = setOf("maya")); next()
        val l = lock
        assertEquals(LockType.DOOR, l.type)
        // Maya's phone may not see where the trap is; the voters' phones are asked to set it.
        val mayasView = PhoneView.of(night, "maya", now)["game"]!!.jsonObject["round"]!!.jsonObject["question"]!!.jsonObject
        assertEquals("locked", mayasView["role"]!!.jsonPrimitive.content)
        assertFalse("trapped" in mayasView.toString())
        assertEquals("trap", PhoneView.of(night, "ama", now)["game"]!!.jsonObject["round"]!!.jsonObject["question"]!!.jsonObject["role"]!!.jsonPrimitive.content)
        // Two vote door 2, one votes door 0: door 2 is trapped. Maya can't vote, the others can't pick.
        assertEquals(Outcome.Ok, night.answer("ama", buildJsonObject { put("trap", 2) }))
        assertEquals(Outcome.Ok, night.answer("kwesi", buildJsonObject { put("trap", 2) }))
        assertTrue(night.answer("maya", buildJsonObject { put("trap", 0) }) is Outcome.Refused)
        assertTrue(night.answer("leo", buildJsonObject { put("door", 0) }) is Outcome.Refused)
        night.answer("leo", buildJsonObject { put("trap", 0) })
        assertEquals(RoundState.OPEN, s.roundState, "still waiting for Maya")
        night.answer("maya", buildJsonObject { put("door", 2) })
        assertEquals(RoundState.LOCKED, s.roundState)
        night.reveal("ama")
        assertEquals(2, l.trapped())
        assertEquals(listOf("maya"), l.failed())
        val t = track()
        assertEquals(setOf("maya"), t.ghosts)
        assertEquals(setOf("maya"), t.newGhosts)
        // Everyone else is on step 1, so Maya drops to one step behind them: step 0.
        assertEquals(0, t.positionOf("maya"))
        assertEquals(listOf("maya"), (s.play!!.revealView()["failed"] as JsonArray).map { it.jsonPrimitive.content })
    }

    @Test fun `a ghost keeps answering, and comes back to life by catching up with the last living player`() {
        start()
        ask(wrong = setOf("maya")); next()
        listOf("ama", "kwesi", "leo").forEach { night.answer(it, buildJsonObject { put("trap", 1) }) }
        night.answer("maya", buildJsonObject { put("door", 1) })
        night.reveal("ama"); next()
        assertEquals(setOf("maya"), track().ghosts)
        // Next question: Maya (a ghost) is right, Leo is wrong. Ghosts face no Lock.
        ask(wrong = setOf("leo"))
        assertEquals(1, track().positionOf("maya"))
        assertEquals(setOf("maya"), track().revived, "Maya reached Leo, the last living player")
        assertEquals(emptySet(), track().ghosts)
        next()
        assertEquals(setOf("leo"), lock.locked)
    }

    @Test fun `Crack the code - close enough opens it, and the phones never see the answer early`() {
        start()
        ask(wrong = setOf("maya")); next()
        night.reveal("ama"); next()                    // the door Lock: Maya didn't pick, so she failed
        assertEquals(setOf("maya"), track().ghosts)
        ask(wrong = setOf("kwesi")); next()
        assertEquals(LockType.CODE, lock.type)
        val code = lock.item as CodeContent
        val views = who.map { PhoneView.of(night, it, now).toString() }
        assertTrue(views.none { "\"answer\":${code.answer}" in it })
        assertEquals(Outcome.Ok, night.answer("kwesi", buildJsonObject { put("number", code.answer + code.within) }))
        night.reveal("ama")
        assertEquals(emptyList(), lock.failed())
    }

    @Test fun `Unscramble - a wrong order is refused and you try again, the right one opens it, time running out fails it`() {
        start()
        listOf("maya", "kwesi").forEach { ask(wrong = setOf(it)); next(); night.reveal("ama"); next() }
        ask(wrong = setOf("ama", "leo")); next()
        assertEquals(setOf("ama", "leo"), lock.locked)
        assertEquals(LockType.SCRAMBLE, lock.type)
        val word = (lock.item as ScrambleContent).word
        assertTrue(lock.letters != word && lock.letters.toList().sorted() == word.toList().sorted())
        assertTrue(who.none { word in PhoneView.of(night, it, now).toString() })
        assertTrue(night.answer("ama", buildJsonObject { put("text", lock.letters) }) is Outcome.Refused)
        assertEquals(Outcome.Ok, night.answer("ama", buildJsonObject { put("text", word.lowercase()) }))
        now += 21_000
        night.tick()
        assertEquals(RoundState.LOCKED, s.roundState, "Leo ran out of time")
        night.reveal("ama")
        assertEquals(listOf("leo"), lock.failed())
    }

    @Test fun `The Run - right taps step forward, wrong taps step back, and the first living player out ends the game`() {
        start(listOf("ama", "kwesi"))
        while (s.play!!.content !is RunContent) {
            if (s.play is LockPlay) { night.reveal("ama"); next(); continue }
            ask(wrong = setOf("kwesi"))
            next()
        }
        assertTrue(track().positionOf("ama") >= 9)
        var guard = 0
        while (s.phase == Phase.ROUND && guard++ < 20) {
            val run = s.play as RunPlay
            val right = run.content.correct.toList()
            val wrong = run.content.options.indices.filter { it !in run.content.correct }
            night.answer("ama", buildJsonObject { put("picks", JsonArray(right.map(::JsonPrimitive))) })
            night.answer("kwesi", buildJsonObject { put("picks", JsonArray(listOf(right.first(), wrong.first()).map(::JsonPrimitive))) })
            night.reveal("ama")
            next()
        }
        assertEquals(Phase.RESULTS, s.phase)
        val t = track()
        assertEquals(listOf("ama"), t.escaped)
        assertEquals(t.exit, t.positionOf("ama"))
        assertEquals(listOf("ama", "kwesi"), TvState.of(night).game!!.standings.map { it.first.id })
    }

    @Test fun `a ghost can't leave by the exit, and the standings put the living ahead of ghosts`() {
        val t = EscapeTrack(15, mapOf("a" to 10, "b" to 14, "c" to 12), ghosts = setOf("b"), escaped = emptyList(), moves = emptyMap(), newGhosts = emptySet(), revived = emptySet())
        assertEquals(listOf("c", "a", "b"), t.standings)
    }

    @Test fun `The Run's options come in a fresh order each game, the right ones still right`() {
        val run = trivia.rounds.filterIsInstance<RunContent>().first()
        val orders = (1..20).map { build.didi.dijo.tv.core.game.escape.Escape.shuffled(run, Random(it)) }
        orders.forEach { r -> assertEquals(run.correct.map { run.options[it] }.toSet(), r.correct.map { r.options[it] }.toSet()) }
        assertTrue(orders.map { it.correct }.distinct().size > 1, "the right answers move about")
    }

    @Test fun `answers to a Run question are some of its options, each once`() {
        start(listOf("ama"))
        while (s.play!!.content !is RunContent) { if (s.play is LockPlay) { night.reveal("ama"); next() } else { ask(); next() } }
        assertTrue(night.answer("ama", buildJsonObject { put("picks", JsonArray(emptyList())) }) is Outcome.Refused)
        assertTrue(night.answer("ama", buildJsonObject { put("picks", JsonArray(listOf(0, 0).map(::JsonPrimitive))) }) is Outcome.Refused)
        assertTrue(night.answer("ama", buildJsonObject { put("picks", JsonArray(listOf(9).map(::JsonPrimitive))) }) is Outcome.Refused)
        assertEquals(Outcome.Ok, night.answer("ama", buildJsonObject { put("picks", JsonArray(listOf(0, 2).map(::JsonPrimitive))) }))
        val phone = PhoneView.of(night, "ama", now)["game"]!!.jsonObject
        assertEquals(10, phone["escape"]!!.jsonObject["positions"]!!.jsonObject["ama"]!!.jsonPrimitive.content.toInt())
        assertEquals(5, phone["escape"]!!.jsonObject["rooms"]!!.jsonArray.size)
    }
}
