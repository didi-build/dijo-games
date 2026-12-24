package build.didi.dijo.tv.core.game.escape

import build.didi.dijo.tv.core.game.LoadedGame
import build.didi.dijo.tv.core.game.RoundPicker
import build.didi.dijo.tv.core.game.block.GuessContent
import build.didi.dijo.tv.core.game.block.GuessPlay
import build.didi.dijo.tv.core.game.block.PlayContext
import build.didi.dijo.tv.core.game.block.RoundContent
import build.didi.dijo.tv.core.game.block.RoundPlay
import build.didi.dijo.tv.core.game.night.QuestionHistory
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.put
import kotlin.random.Random

/**
 * An escape game (D36): the questions are a race out of a house, room by room. Each room asks a
 * few questions from one of the chosen categories; anyone who gets one wrong faces a Lock straight
 * after it; then The Run, a sprint to the exit on questions with several right answers.
 */
object Escape {
    /** The Run's questions at most; it usually ends sooner, when someone escapes. */
    const val RUN_MAX = 8

    /** The steps a game plays: per room, each question followed by its Lock; then The Run. */
    fun plan(game: LoadedGame, categories: Set<String>, history: QuestionHistory, random: Random): List<RoundContent> {
        val names = game.rooms
        val exit = EscapeTrack.exitFor(names.size)
        val perRoom = ((game.pick ?: (2 * names.size)) / names.size).coerceAtLeast(1)
        val chosen = game.categories.filter { it in categories }.ifEmpty { game.categories }
        val questions = game.rounds.filterIsInstance<GuessContent>()
        val queues = chosen.associateWith { c ->
            ArrayDeque(questions.filter { it.subject.trim() == c }.shuffled(random).sortedBy { history.lastAsked(keyOf(it)) ?: Long.MIN_VALUE })
        }
        val order = chosen.shuffled(random)
        val codes = game.rounds.filterIsInstance<CodeContent>()
        val scrambles = game.rounds.filterIsInstance<ScrambleContent>()
        val steps = mutableListOf<RoundContent>()
        names.forEachIndexed { i, name ->
            // Each room takes the next category in turn; one that has run dry hands over to the next.
            val category = (0 until order.size).map { order[(i + it) % order.size] }.firstOrNull { queues.getValue(it).size >= perRoom }
                ?: order.maxBy { queues.getValue(it).size }
            val room = Room(i, name, category, names.size)
            repeat(perRoom) { n ->
                val q = queues.getValue(category).removeFirstOrNull() ?: return@repeat
                steps += RoomQuestion(q, room, n, perRoom)
                steps += LockStep(room, codes, scrambles, exit)
            }
        }
        val runs = game.rounds.filterIsInstance<RunContent>()
        val runPool = runs.filter { it.subject in chosen }.shuffled(random) + runs.filter { it.subject !in chosen }.shuffled(random)
        runPool.take(RUN_MAX).forEach { steps += RunStep(shuffled(it, random), exit) }
        return steps
    }

    /** [run] with its options in a fresh order (authors tend to write the right ones first). */
    internal fun shuffled(run: RunContent, random: Random): RunContent {
        val order = run.options.indices.shuffled(random)
        return run.copy(options = order.map { run.options[it] }, correct = order.indices.filter { order[it] in run.correct }.toSet())
    }

    /** The questions a planned game asks, as the question history remembers them. */
    fun askedKeys(steps: List<RoundContent>): List<String> = steps.filterIsInstance<RoomQuestion>().map { keyOf(it.guess) }

    private fun keyOf(q: GuessContent) = RoundPicker.keyOf(listOf(q))
}

/** One room of the house: its place in the corridor and the category its questions come from. */
data class Room(val index: Int, val name: String, val category: String, val of: Int)

/** A trivia question asked in a room. Plays and shows as an ordinary `guess`, with the room added. */
data class RoomQuestion(val guess: GuessContent, val room: Room, val number: Int, val inRoom: Int) : RoundContent by guess {
    override fun play(players: List<String>, previous: RoundPlay?): RoundPlay = RoomQuestionPlay(guess.play(players, previous), this)
    override fun play(context: PlayContext): RoundPlay = play(context.players, context.previous)
}

class RoomQuestionPlay internal constructor(private val guess: GuessPlay, override val content: RoomQuestion) : RoundPlay by guess {
    /** Who got it right. */
    fun right(): List<String> = guess.pickedBy()[content.guess.correct]

    /** Who picked each answer (public only once it's revealed). */
    fun pickedBy(): List<List<String>> = guess.pickedBy()

    override fun questionView(): JsonObject = withRoom(guess.questionView())
    override fun questionViewFor(member: String?, isPlayer: Boolean): JsonObject = questionView()

    private fun withRoom(view: JsonObject) = JsonObject(view + kotlinx.serialization.json.buildJsonObject {
        put("room", content.room.name)
        put("roomIndex", content.room.index)
        put("rooms", content.room.of)
    })
}

/** The Run: one question with several right answers. */
data class RunStep(val run: RunContent, val exit: Int) : RoundContent by run {
    override fun play(players: List<String>, previous: RoundPlay?): RoundPlay = RunPlay(run, players, exit)
    override fun play(context: PlayContext): RoundPlay = play(context.players, context.previous)
}
