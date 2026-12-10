package build.didi.dijo.tv.core.game.md

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The syntax layer, with the cases from Doot's own parser tests that apply to it. */
class MarkdownGameTest {
    private val sample = """
        # Movie Night
        theme: cyber

        ## guess
        subject: Round 1
        prompt: Who directed Inception?
        image: https://example.com/x.jpg
        timer: 25
        - Christopher Nolan (correct)
        - Steven Spielberg
        - Quentin Tarantino

        ## poll
        prompt: Best snack?
        - Popcorn
        - Candy

        ## draw
        prompt: Draw the villain
        timer: none
    """.trimIndent()

    @Test fun `reads the title and one round per heading, with no warnings`() {
        val game = MarkdownGame.parse(sample)
        assertEquals("Movie Night", game.title)
        assertEquals(listOf("guess", "poll", "draw"), game.rounds.map { it.kind })
        assertEquals(emptyList(), game.warnings)
    }

    @Test fun `reads a round's fields, items and the correct flag`() {
        val guess = MarkdownGame.parse(sample).rounds[0]
        assertEquals("Who directed Inception?", guess.fields["prompt"])
        assertEquals("25", guess.fields["timer"])
        assertEquals(listOf("Christopher Nolan", "Steven Spielberg", "Quentin Tarantino"), guess.labels)
        assertEquals(listOf("correct"), guess.items[0].flags)
        assertEquals(emptyList(), guess.items[1].flags)
    }

    @Test fun `reads game-level metadata from the header, including our players range`() {
        val game = MarkdownGame.parse(
            """
            # My Party
            theme: cyber
            description: A wild night.
            cover: https://img.example/c.jpg
            tags: trivia, party, mixed
            players: 3-8
            ## poll
            prompt: P
            - A
            - B
            """.trimIndent(),
        )
        assertEquals("A wild night.", game.description)
        assertEquals("https://img.example/c.jpg", game.cover)
        assertEquals(listOf("trivia", "party", "mixed"), game.tags)
        assertEquals(3..8, game.players)
        assertEquals("cyber", game.header["theme"])
    }

    @Test fun `players accepts ranges, open ranges and single numbers, and nothing else`() {
        assertEquals(3..8, MarkdownGame.parsePlayers("3–8"))
        assertEquals(2..12, MarkdownGame.parsePlayers("2 to 12"))
        assertEquals(2..MarkdownGame.OPEN_MAX, MarkdownGame.parsePlayers("2+"))
        assertEquals(4..4, MarkdownGame.parsePlayers("4"))
        assertNull(MarkdownGame.parsePlayers("lots"))
        assertNull(MarkdownGame.parsePlayers("8-3"))
        assertNull(MarkdownGame.parsePlayers("0"))
    }

    @Test fun `a game without a players line has no range`() {
        assertNull(MarkdownGame.parse(sample).players)
    }

    @Test fun `multi-word block headings normalise to one kind`() {
        val kinds = MarkdownGame.parse("## most likely\n## Most-Likely\n## most_likely\n## MostLikely").rounds.map { it.kind }
        assertEquals(listOf("mostlikely", "mostlikely", "mostlikely", "mostlikely"), kinds)
    }

    @Test fun `flags are split on commas and lowercased`() {
        val item = MarkdownGame.parse("## guess\n- Paris (Correct, Bonus )").rounds[0].items[0]
        assertEquals("Paris", item.label)
        assertEquals(listOf("correct", "bonus"), item.flags)
    }

    @Test fun `star bullets work like dashes`() {
        assertEquals(listOf("A", "B"), MarkdownGame.parse("## poll\n* A\n* B").rounds[0].labels)
    }

    @Test fun `a runaway prompt is clamped to the shared cap, with a warning`() {
        val game = MarkdownGame.parse("## poll\nprompt: ${"x".repeat(900)}\n- A\n- B")
        assertEquals(400, game.rounds[0].fields["prompt"]!!.length)
        assertTrue(game.warnings.joinToString().contains("shortened to 400 characters"))
    }

    @Test fun `the description is capped at 300 characters`() {
        assertEquals(300, MarkdownGame.parse("description: ${"y".repeat(500)}\n## poll").description!!.length)
    }

    @Test fun `windows line endings parse the same`() {
        assertEquals(MarkdownGame.parse(sample), MarkdownGame.parse(sample.replace("\n", "\r\n")))
    }

    @Test fun `an empty game warns that it has no rounds`() {
        assertTrue(MarkdownGame.parse("# Just a title").warnings.joinToString().contains("No rounds"))
    }

    @Test fun `content decks are reported, skipped, and their rows don't leak into rounds`() {
        val game = MarkdownGame.parse(
            """
            ## deck trivia
            question,answer
            Capital of France?,Paris
            ## guess
            draw: 5
            prompt: Q
            - A (correct)
            - B
            """.trimIndent(),
        )
        assertEquals(listOf("guess"), game.rounds.map { it.kind })
        assertNull(game.rounds[0].fields["draw"])
        assertEquals(listOf("A", "B"), game.rounds[0].labels)
        assertTrue(game.warnings.any { "deck \"trivia\"" in it })
        assertTrue(game.warnings.any { "draw" in it })
    }

    @Test fun `list items above the first round are ignored, header fields are not`() {
        val game = MarkdownGame.parse("# G\n- stray\ndescription: D\n## poll\n- A\n- B")
        assertEquals("D", game.description)
        assertEquals(listOf("A", "B"), game.rounds[0].labels)
    }
}
