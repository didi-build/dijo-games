package build.didi.dijo.tv.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** Heads Up's round headline names the best turn, or everyone who tied for it. */
class HeadsUpHeadlineTest {
    @Test fun `one best turn`() = assertEquals("Leo got 5!", headsUpHeadline(listOf("Leo" to 5, "Ama" to 1, "Kwesi" to 1)))

    @Test fun `a tie names everyone in it`() {
        assertEquals("Ama & Kwesi tie on 4!", headsUpHeadline(listOf("Ama" to 4, "Kwesi" to 4, "Leo" to 2)))
        assertEquals("Ama, Kwesi & Leo tie on 13!", headsUpHeadline(listOf("Ama" to 13, "Kwesi" to 13, "Leo" to 13)))
    }

    @Test fun `nobody got a word, or nobody played`() {
        assertEquals("No words got this round", headsUpHeadline(listOf("Ama" to 0, "Kwesi" to 0)))
        assertEquals("Nobody took a turn", headsUpHeadline(emptyList()))
    }
}
