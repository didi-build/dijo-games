package build.didi.dijo.tv.ui

import build.didi.dijo.tv.core.game.block.InputContent
import org.junit.Assert.assertEquals
import org.junit.Test

/** The banner while everyone writes says what they're writing, in the game's own words. */
class WritingHeadlineTest {
    private fun input(prompt: String, count: Int = 2) = InputContent(prompt, count, "", 80, null)

    @Test fun `the instruction's first sentence, said of everyone`() {
        assertEquals("Everyone writes two things for the others to draw", writingHeadline(input("Write two things for the others to draw. Simple nouns and short phrases work best.")))
        assertEquals("Everyone writes two \"most likely to…\" about the group", writingHeadline(input("Write two \"most likely to…\" about the group. Nobody will know they're yours.")))
    }

    @Test fun `without the example after like`() =
        assertEquals("Everyone writes a prompt for the others to answer", writingHeadline(input("Write a prompt for the others to answer, like \"A terrible name for a pet goldfish\".", 1)))

    @Test fun `an instruction that isn't a Write falls back to the count`() {
        assertEquals("Everyone writes 2 secret prompts", writingHeadline(input("Two prompts, please.")))
        assertEquals("Everyone writes a secret prompt", writingHeadline(input("Your prompt.", 1)))
    }
}
