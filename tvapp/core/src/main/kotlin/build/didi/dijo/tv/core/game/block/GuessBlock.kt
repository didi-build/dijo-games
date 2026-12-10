package build.didi.dijo.tv.core.game.block

import build.didi.dijo.tv.core.game.md.RawRound
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Multiple choice with one right answer (Doot `guess`). Each correct answer scores a point. */
object GuessBlock : Block {
    override val kind = "guess"
    override val fields = listOf(
        Field("subject", "Category", "Optional label shown on the big screen, e.g. Space.", FieldType.TEXT),
        Field("prompt", "Question", "What everyone answers.", FieldType.TEXT, "Who is this?"),
        Field(Field.OPTIONS, "Answers", "At least two. Mark the right one.", FieldType.CHOICES_WITH_ANSWER),
        Field("timer", "Time to answer", "Seconds to answer. Turn off for an untimed round.", FieldType.SECONDS, "20"),
    )

    override fun content(round: RawRound, warnings: MutableList<String>): GuessContent {
        val correct = round.items.indexOfFirst { "correct" in it.flags }
        if (correct < 0) warnings += "\"## ${round.heading}\" marks no option (correct); the first option counts as right."
        return GuessContent(
            subject = round.fields["subject"].orEmpty(),
            prompt = round.fields["prompt"] ?: "Who is this?",
            image = round.fields["image"].orEmpty(),
            timerSeconds = timerOf(round.fields["timer"], 20),
            options = optionsOf(round),
            correct = correct.coerceAtLeast(0),
        )
    }
}

data class GuessContent(
    val subject: String,
    override val prompt: String,
    val image: String,
    override val timerSeconds: Int?,
    val options: List<String>,
    /** Index of the right option. Never sent to phones before the reveal. */
    val correct: Int,
) : RoundContent {
    override val kind = GuessBlock.kind
    override fun play(players: List<String>, previous: RoundPlay?) = GuessPlay(this)
}

class GuessPlay internal constructor(override val content: GuessContent) : ChoicePlay(content.options) {
    override fun points() = pickedBy()[content.correct].associateWith { 1 }

    override fun questionView(): JsonObject = buildJsonObject {
        put("kind", content.kind)
        put("subject", content.subject)
        put("prompt", content.prompt)
        put("options", optionsJson())
    }

    override fun revealView(): JsonObject = buildJsonObject {
        put("kind", content.kind)
        put("correct", content.correct)
        put("pickedBy", pickedByJson())
    }
}
