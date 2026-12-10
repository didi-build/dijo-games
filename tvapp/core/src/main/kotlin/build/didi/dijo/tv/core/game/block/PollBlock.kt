package build.didi.dijo.tv.core.game.block

import build.didi.dijo.tv.core.game.md.RawRound
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** An opinion question with no right answer (Doot `poll`). Scores nothing; the reveal is the split. */
object PollBlock : Block {
    override val kind = "poll"

    override fun content(round: RawRound, warnings: MutableList<String>) = PollContent(
        prompt = round.fields["prompt"] ?: "What do you think?",
        image = round.fields["image"].orEmpty(),
        timerSeconds = timerOf(round.fields["timer"], null),
        options = optionsOf(round),
    )
}

data class PollContent(
    override val prompt: String,
    val image: String,
    override val timerSeconds: Int?,
    val options: List<String>,
) : RoundContent {
    override val kind = PollBlock.kind
    override fun play() = PollPlay(this)
}

class PollPlay internal constructor(override val content: PollContent) : ChoicePlay(content.options) {
    override fun points(): Map<String, Int> = emptyMap()

    override fun questionView(): JsonObject = buildJsonObject {
        put("kind", content.kind)
        put("prompt", content.prompt)
        put("options", optionsJson())
    }

    override fun revealView(): JsonObject = buildJsonObject {
        put("kind", content.kind)
        put("pickedBy", pickedByJson())
    }
}
