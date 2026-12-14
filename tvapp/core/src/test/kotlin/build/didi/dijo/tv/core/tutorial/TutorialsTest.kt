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
    fun `every line keeps to the house style's length`() {
        fun words(s: String) = s.split(' ').count { it.isNotBlank() }
        for (id in Tutorials.ids) for ((i, beat) in Tutorials.of(id)!!.beats.withIndex()) {
            val where = "$id beat ${i + 1}"
            assertTrue(words(beat.caption) <= Beat.Limits.CAPTION_WORDS, "$where: the caption is too long for two lines")
            assertTrue(words(beat.phone) <= Beat.Limits.PHONE_WORDS, "$where: the phone line is too long for one line")
            assertTrue(words(beat.narration) <= Beat.Limits.NARRATION_WORDS, "$where: the narration runs long (keep it to three sentences)")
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
                .map { row -> row.trim().trim('|').split('|').map { it.trim() } }
            val beats = Tutorials.of(game.id)!!.beats
            assertEquals(rows.map { it[1] to it[2] }, beats.map { it.caption to it.phone }, game.id)
            // A blank narration cell means the voice reads the caption.
            assertEquals(rows.map { it.getOrNull(4).orEmpty().ifEmpty { it[1] } }, beats.map { it.narration }, "${game.id} narration")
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

    @Test
    fun `every cue is a word of its beat's narration`() {
        for (id in Tutorials.ids) for ((i, beat) in Tutorials.of(id)!!.beats.withIndex()) {
            val times = CueTimes.estimate(beat.narration)
            (beat.scene.cues.values + listOfNotNull(beat.scene.poseCue)).forEach { cue ->
                assertNotNull(times.at(cue), "$id beat ${i + 1}: \"$cue\" isn't in \"${beat.narration}\"")
            }
            beat.scene.cues.keys.forEach { assertTrue(it in beat.scene.parts.indices, "$id beat ${i + 1}: cue for a missing part") }
        }
    }

    @Test
    fun `cued parts wait for their word, and the parts after follow on`() {
        val scene = Scene(listOf(Title("a"), Title("b"), Title("c")), stepMillis = 400).cued(1 to "votes")
        val times = CueTimes("Then everyone votes now", listOf(0 to 0L, 5 to 300L, 14 to 900L, 20 to 1_300L))
        assertEquals(listOf(250L, 900L, 1_300L), (0..2).map { scene.startOf(it, times::at) })
        // Without a voice the cues are ignored: an even stagger.
        assertEquals(listOf(250L, 650L, 1_050L), (0..2).map { scene.startOf(it) })
    }

    @Test
    fun `recorded clips say exactly what the script says`() {
        val dir = File(System.getProperty("voiceAssetsDir") ?: "../app/src/main/assets/voice")
        val manifest = File(dir, "manifest.json").takeIf { it.exists() }?.let { VoiceManifest.parse(it.readText()) } ?: return
        val expected = Tutorials.ids.flatMap { id -> Tutorials.of(id)!!.beats.mapIndexed { i, b -> VoiceManifest.clipName(id, i) to b.narration } }.toMap()
        manifest.clips.forEach { (name, clip) ->
            assertTrue(File(dir, name).exists(), "$name is in the manifest but missing")
            assertEquals(expected[name], clip.text, "$name says something the script no longer does: run tvapp/scripts/make-voice.py")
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
