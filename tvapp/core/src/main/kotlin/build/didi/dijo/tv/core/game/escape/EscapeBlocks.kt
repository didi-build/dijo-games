package build.didi.dijo.tv.core.game.escape

import build.didi.dijo.tv.core.game.block.Block
import build.didi.dijo.tv.core.game.block.Field
import build.didi.dijo.tv.core.game.block.FieldType
import build.didi.dijo.tv.core.game.block.RoundContent
import build.didi.dijo.tv.core.game.block.RoundPlay
import build.didi.dijo.tv.core.game.block.optionsOf
import build.didi.dijo.tv.core.game.block.timerOf
import build.didi.dijo.tv.core.game.md.RawRound

/** The round types only an escape game plays (D36): two kinds of Lock, and The Run's questions. */
object EscapeBlocks {
    val KINDS = setOf("code", "scramble", "run")
}

/** A number to land close to (Crack the code Lock). */
object CodeBlock : Block {
    override val kind = "code"
    override val fields = listOf(
        Field("subject", "Category", "The category it belongs to, e.g. Science & nature.", FieldType.TEXT),
        Field("prompt", "Question", "A question with a whole-number answer.", FieldType.TEXT),
        Field("answer", "Answer", "The number.", FieldType.NUMBER),
        Field("within", "Close enough", "How far off still opens the lock.", FieldType.NUMBER, "0"),
    )

    override fun content(round: RawRound, warnings: MutableList<String>): CodeContent {
        val answer = round.fields["answer"]?.replace(",", "")?.trim()?.toLongOrNull()
        if (answer == null) warnings += "\"## ${round.heading}\" (${round.fields["prompt"]}) has no whole-number answer:; it counts as 0."
        return CodeContent(
            subject = round.fields["subject"].orEmpty().trim(),
            prompt = round.fields["prompt"] ?: "Pick a number",
            answer = answer ?: 0,
            within = round.fields["within"]?.replace(",", "")?.trim()?.toLongOrNull()?.coerceAtLeast(0) ?: 0,
        )
    }
}

data class CodeContent(override val subject: String, override val prompt: String, val answer: Long, val within: Long) : LockItem {
    override val kind = CodeBlock.kind
}

/** A word to put back in order (Unscramble Lock). */
object ScrambleBlock : Block {
    override val kind = "scramble"
    override val fields = listOf(
        Field("subject", "Category", "The category it belongs to, e.g. Food & drink.", FieldType.TEXT),
        Field("word", "Word", "One word, 4 to 8 letters.", FieldType.TEXT),
        Field("hint", "Hint", "Optional, e.g. a vegetable.", FieldType.TEXT),
    )

    override fun content(round: RawRound, warnings: MutableList<String>): ScrambleContent {
        val word = round.fields["word"].orEmpty().trim().uppercase()
        if (!word.matches(Regex("[A-Z]{4,8}"))) warnings += "\"## ${round.heading}\" word \"$word\" should be one word of 4 to 8 letters."
        return ScrambleContent(subject = round.fields["subject"].orEmpty().trim(), word = word, hint = round.fields["hint"].orEmpty().trim())
    }
}

data class ScrambleContent(override val subject: String, val word: String, val hint: String) : LockItem {
    override val kind = ScrambleBlock.kind
    override val prompt get() = hint.ifEmpty { "Something from $subject" }
}

/**
 * Lock content: it never plays as a round of its own, only inside a [LockStep]. Nothing to answer
 * on its own, so it isn't counted as a round.
 */
sealed interface LockItem : RoundContent {
    val subject: String
    override val timerSeconds: Int? get() = null
    override val countsAsRound get() = false
    override fun play(players: List<String>, previous: RoundPlay?): RoundPlay = error("A Lock's content plays only inside a Lock")
}

/** A question with several right answers: The Run's (tap every right one). */
object RunBlock : Block {
    override val kind = "run"
    override val fields = listOf(
        Field("subject", "Category", "The category it belongs to.", FieldType.TEXT),
        Field("prompt", "Question", "Tap every ... (several answers are right).", FieldType.TEXT),
        Field(Field.OPTIONS, "Answers", "Mark every right one (correct).", FieldType.CHOICES_WITH_ANSWER),
        Field("timer", "Time to answer", "Seconds to answer.", FieldType.SECONDS, "20"),
    )

    override fun content(round: RawRound, warnings: MutableList<String>): RunContent {
        val correct = round.items.withIndex().filter { "correct" in it.value.flags }.map { it.index }.toSet()
        if (correct.isEmpty()) warnings += "\"## ${round.heading}\" (${round.fields["prompt"]}) marks no option (correct)."
        return RunContent(
            subject = round.fields["subject"].orEmpty().trim(),
            prompt = round.fields["prompt"] ?: "Tap every right answer",
            timerSeconds = timerOf(round.fields["timer"], 20),
            options = optionsOf(round),
            correct = correct,
        )
    }
}

data class RunContent(
    val subject: String,
    override val prompt: String,
    override val timerSeconds: Int?,
    val options: List<String>,
    /** The right options. Never sent to phones before the reveal. */
    val correct: Set<Int>,
) : RoundContent {
    override val kind = RunBlock.kind
    /** Plays only as one of The Run's steps ([RunStep]), which knows where the exit is. */
    override fun play(players: List<String>, previous: RoundPlay?): RoundPlay = error("The Run's questions play only inside an escape game")
}
