package build.didi.dijo.tv.core.tutorial

import build.didi.dijo.tv.core.game.GameLoader
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The tutorials (D33): one per catalog game, the length the owner asked for, and the words in docs/previews.md. */
class TutorialsTest {
    private val gamesDir = File(System.getProperty("gamesDir") ?: "../../games")
    private val catalog = gamesDir.listFiles { f -> f.extension == "md" }!!.map { GameLoader.load(it.nameWithoutExtension, it.readText()) }

    @Test
    fun `every catalog game has a tutorial and nothing else does`() {
        assertEquals(catalog.map { it.id }.toSet(), Tutorials.ids)
        assertNull(Tutorials.of("trivia-night"))
    }

    @Test
    fun `each runs 15 to 30 seconds in 5 or 6 beats`() {
        for (id in Tutorials.ids) {
            val t = Tutorials.of(id)!!
            assertTrue(t.beats.size in 5..6, "$id has ${t.beats.size} beats")
            assertTrue(t.silentMillis in 15_000..30_000, "$id runs ${t.silentMillis} ms")
        }
    }

    @Test
    fun `a long caption stays up longer than a short one`() {
        val short = Beat("Most votes wins.", "", Scene(emptyList()))
        val long = Beat("The quicker you get it, the more you score. The drawer scores for everyone who gets it.", "", Scene(emptyList()))
        assertEquals(Beat.MIN_BEAT_MS, short.millis)
        assertTrue(long.millis > 5_000)
    }

    @Test
    fun `captions and phone lines match docs previews md`() {
        val doc = File(System.getProperty("docsDir") ?: "../../docs", "previews.md").readText()
        for (game in catalog) {
            val section = doc.substringAfter("\n## ${game.title}\n", "").substringBefore("\n## ")
            assertTrue(section.isNotEmpty(), "no section for ${game.title}")
            val rows = section.lines().filter { Regex("""^\| \d+ \|""").containsMatchIn(it) }
                .map { row -> row.trim('|').split(" | ").map { it.trim() } }
            val beats = Tutorials.of(game.id)!!.beats
            assertEquals(rows.map { it[1] to it[2] }, beats.map { it.caption to it.phone }, game.id)
        }
    }

    @Test
    fun `scenes hang together`() {
        for (id in Tutorials.ids) for ((i, beat) in Tutorials.of(id)!!.beats.withIndex()) {
            val parts = beat.scene.parts
            val where = "$id beat ${i + 1}"
            if (parts.any { it is Slip }) assertTrue(parts.any { it is Bowl }, "$where: slips need a bowl")
            if (parts.any { it is Pin || it is Target }) assertTrue(parts.any { it is Scale }, "$where: pins need a scale")
            val listed = parts.filterIsInstance<Answers>().firstOrNull()?.texts?.size ?: parts.filterIsInstance<Chain>().firstOrNull()?.links?.size
            parts.filterIsInstance<Vote>().forEach { v -> assertTrue(listed != null && v.on < listed, "$where: vote on a missing card") }
            // Carried parts were on screen in the beat before (a question may go on to show its answer, cards their authors).
            if (beat.scene.carried > 0) {
                val before = Tutorials.of(id)!!.beats[i - 1].scene.parts.map(::unrevealed)
                parts.take(beat.scene.carried).forEach { assertTrue(unrevealed(it) in before, "$where: $it wasn't in the beat before") }
            }
            parts.filterIsInstance<Answers>().forEach { a -> a.authors?.let { assertEquals(a.texts.size, it.size, where) } }
        }
    }

    private fun unrevealed(p: Part) = when (p) {
        is Question -> p.copy(right = null)
        is Answers -> p.copy(authors = null)
        else -> p
    }

    @Test
    fun `the cast are valid characters and every doodle draws`() {
        Cast.entries.forEach { assertTrue(it.character.isValid, it.label) }
        Doodle.entries.forEach { assertNotNull(Doodles.strokes(it).takeIf { s -> s.isNotEmpty() }, it.name) }
    }
}
