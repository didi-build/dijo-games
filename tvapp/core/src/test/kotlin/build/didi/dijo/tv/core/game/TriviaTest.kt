package build.didi.dijo.tv.core.game

import build.didi.dijo.tv.core.game.block.GuessContent
import build.didi.dijo.tv.core.game.escape.RoomQuestion
import build.didi.dijo.tv.core.game.night.FileQuestionHistory
import build.didi.dijo.tv.core.game.night.MemoryQuestionHistory
import build.didi.dijo.tv.core.game.night.Night
import build.didi.dijo.tv.core.game.night.Outcome
import build.didi.dijo.tv.core.game.night.Phase
import build.didi.dijo.tv.core.game.night.QuestionHistory
import build.didi.dijo.tv.core.game.night.Refusal
import build.didi.dijo.tv.core.game.wire.PhoneView
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.nio.file.Files
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Trivia (D32): the driver picks categories, each game draws 10, and the TV remembers what it asked. */
class TriviaTest {
    private var now = 1_000L
    private val history = MemoryQuestionHistory()
    private val night = Night(Random(5), history) { now }
    private val s get() = night.session!!
    private val trivia = GameLoader.load("trivia", File(System.getProperty("gamesDir") ?: "../../games", "trivia.md").readText())
    private val all = listOf(
        "General knowledge", "Geography", "Science & nature", "History", "Film & TV", "Music", "Sport", "Food & drink",
    )

    private fun lobby() {
        if (night.everyone.isEmpty()) listOf("Ama", "Kojo").forEach { night.join(it, null).getOrThrow() }
        assertEquals(Outcome.Ok, night.pickGame(trivia))
        listOf("ama", "kojo").forEach { night.optIn(it, true) }
    }

    /** Plays a whole game (nobody answering) and returns its questions. */
    private fun playGame(): List<GuessContent> {
        assertEquals(Outcome.Ok, night.start("ama"))
        val asked = mutableListOf<GuessContent>()
        while (s.phase == Phase.ROUND) {
            when (val c = s.play!!.content) {
                is RoomQuestion -> asked += c.guess
                is GuessContent -> asked += c
            }
            night.reveal("ama")
            night.next("ama")
            now += 1_000
        }
        return asked
    }

    @Test fun `the bank - 8 categories of 40 questions, 10 a game`() {
        assertTrue(trivia.playable, "${trivia.unsupported} ${trivia.warnings}")
        assertEquals(all, trivia.categories)
        assertEquals(10, trivia.pick)
        assertEquals(10, trivia.roundCount)
        all.forEach { c -> assertEquals(40, trivia.rounds.filterIsInstance<GuessContent>().count { it.subject == c }, c) }
        assertEquals(320, trivia.rounds.filterIsInstance<GuessContent>().map { it.prompt.lowercase() }.distinct().size)
        assertTrue(1 in trivia.players && 16 in trivia.players)
    }

    @Test fun `only the driver chooses categories, in the lobby, at least one of the game's own`() {
        lobby()
        assertEquals(Outcome.Refused(Refusal.NOT_THE_DRIVER), night.chooseCategories("kojo", listOf("Music")))
        assertEquals(Outcome.Refused(Refusal.INVALID), night.chooseCategories("ama", emptyList()))
        assertEquals(Outcome.Refused(Refusal.INVALID), night.chooseCategories("ama", listOf("Cooking")))
        assertEquals(Outcome.Ok, night.chooseCategories("ama", listOf("Music", "Sport")))
        // Every phone sees the categories and the choice.
        val game = PhoneView.of(night, "kojo", now)["game"]!!.jsonObject
        assertEquals(all, game["categories"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertEquals(listOf("Music", "Sport"), game["chosen"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertEquals(10, game["rounds"]!!.jsonPrimitive.int)
        night.start("ama")
        assertEquals(Outcome.Refused(Refusal.WRONG_PHASE), night.chooseCategories("ama", listOf("Music")))
    }

    @Test fun `a game plays 10 questions from the chosen categories, the rooms taking turns between them`() {
        lobby()
        night.chooseCategories("ama", listOf("Music", "Sport"))
        val asked = playGame()
        assertEquals(10, asked.size)
        // Five rooms of two questions, the rooms taking the categories in turn (D36).
        assertEquals(listOf(4, 6), asked.groupingBy { it.subject }.eachCount().values.sorted())
        assertTrue(asked.chunked(2).zipWithNext().all { (a, b) -> a[0].subject != b[0].subject })
        assertEquals(10, asked.distinct().size)
        assertEquals(Phase.RESULTS, s.phase)
    }

    @Test fun `the next game brings new questions, until a category runs dry, then the oldest come back`() {
        val games = (1..5).map { lobby(); night.chooseCategories("ama", listOf("Geography")); playGame().map { it.prompt } }
        assertEquals(40, games.take(4).flatten().distinct().size) // four games: all 40, no repeats
        assertEquals(games[0].toSet(), games[4].toSet()) // the fifth: the ones asked longest ago
    }

    @Test fun `what was asked is remembered across nights`() {
        val file = Files.createTempDirectory("dijo").resolve("question-history.json").toFile()
        val first: QuestionHistory = FileQuestionHistory(file)
        first.record(listOf("Music|who is the king of pop"), 42L)
        assertEquals(42L, FileQuestionHistory(file).lastAsked("Music|who is the king of pop"))
        file.writeText("not json")
        assertEquals(null, FileQuestionHistory(file).lastAsked("anything")) // a broken file is an empty history
    }

    @Test fun `a game that doesn't pick plays every round in order, as before`() {
        val plain = GameLoader.load("q", "# Quiz\n## guess\nsubject: A\nprompt: One\n- x (correct)\n- y\n## guess\nsubject: B\nprompt: Two\n- x (correct)\n- y")
        listOf("Ama", "Kojo").forEach { night.join(it, null).getOrThrow() }
        night.pickGame(plain)
        listOf("ama", "kojo").forEach { night.optIn(it, true) }
        assertEquals(listOf("One", "Two"), playGame().map { it.prompt })
        assertTrue(PhoneView.of(night, "ama", now)["game"]!!.jsonObject["categories"] == null)
    }
}
