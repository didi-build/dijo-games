package build.didi.dijo.tv.core.tutorial

import build.didi.dijo.tv.core.game.night.Character

/**
 * How a game explains itself (D33): a few beats, each a short caption on screen, a fuller
 * narration the lobby tutorial reads aloud, a line about the phones, and a scene the cast acts
 * out. Pure data: the TV app draws it. The scripts are written out in `docs/previews.md`.
 */
data class Tutorial(val gameId: String, val beats: List<Beat>) {
    /** How long the whole thing runs without a voice (the launcher's silent loop). */
    val silentMillis: Long get() = beats.sumOf { it.millis }
}

data class Beat(val caption: String, val phone: String, val scene: Scene, val narration: String = caption) {
    /** The house style's limits (docs/tutorials.md); a test holds every script to them. */
    object Limits {
        /** Two lines on the TV at the tutorial's caption size. */
        const val CAPTION_WORDS = 18
        /** One line under the caption. */
        const val PHONE_WORDS = 12
        /** About 11 seconds read aloud: one to three sentences. */
        const val NARRATION_WORDS = 30
    }

    /** On screen for at least this long: 4 s, more for a long caption (a voice needs ~2.7 words a second). */
    val millis: Long get() = maxOf(MIN_BEAT_MS, caption.split(' ').size * MS_PER_WORD + 900)

    companion object {
        const val MIN_BEAT_MS = 4_000L
        const val MS_PER_WORD = 330L
    }
}

/** The four characters who act every tutorial, always the same. */
enum class Cast(val label: String, val character: Character) {
    AMA("Ama", Character("iris", "cat", "happy")),
    KWESI("Kwesi", Character("sky", "square", "cool")),
    LEO("Leo", Character("mint", "ghost", "silly")),
    MAYA("Maya", Character("mango", "round", "pleading")),
}

/**
 * One beat's picture. [parts] appear one after another, [stepMillis] apart; the first [carried]
 * parts were already on screen in the previous beat, so they show at once instead of animating in.
 *
 * With a voice, a part can wait for a word: [cues] maps a part's index to a word (or phrase) of
 * the beat's narration, and the part appears as it's said; the parts after it follow on from
 * there. [poseCue] does the same for the [pose] (until then the cast stand as normal).
 */
data class Scene(
    val parts: List<Part>,
    val pose: Pose = Pose(),
    val carried: Int = 0,
    val stepMillis: Long = 450,
    val cues: Map<Int, String> = emptyMap(),
    val poseCue: String? = null,
) {
    init { require(carried in 0..parts.size) }

    /**
     * When part [i] starts to appear, from the start of the beat (carried parts: at once).
     * [cueAt] gives when a cue word is said, or null without a voice (then cues are ignored).
     */
    fun startOf(i: Int, cueAt: ((String) -> Long?)? = null): Long {
        if (i < carried) return 0
        cues[i]?.let { cue -> cueAt?.invoke(cue)?.let { return it } }
        return if (i == carried) 250 else startOf(i - 1, cueAt) + stepMillis
    }

    /** When the [pose] takes over (0: from the start). */
    fun poseStart(cueAt: ((String) -> Long?)? = null): Long = poseCue?.let { cueAt?.invoke(it) } ?: 0

    /** Gives cue words to parts, by index: `scene.cued(1 to "votes")`. */
    fun cued(vararg cue: Pair<Int, String>) = copy(cues = cues + cue)
}

/** How the cast stand: some dimmed, one in a spotlight or stepped forward, everyone bobbing. */
data class Pose(
    val dim: Set<Cast> = emptySet(),
    val spotlight: Cast? = null,
    val forward: Cast? = null,
    val bob: Boolean = false,
    val wobble: Cast? = null,
    val stretch: Cast? = null,
    val faces: Map<Cast, String> = emptyMap(),
) {
    fun dimAllBut(who: Cast) = copy(dim = Cast.entries.toSet() - who)
}

enum class Tone { PLAIN, GOOD, BAD, GOLD }

/** Simple line drawings that draw themselves stroke by stroke (on a 400 x 300 page). */
enum class Doodle { LIGHTHOUSE, CAT_SKATEBOARD, CAT_SURFING, GIRAFFE }

/** Something in a scene. Parts with a [Cast] sit above that character's head; the rest sit centre stage. */
sealed interface Part

/** A part above a character's head. A later one above the same head takes its place. */
sealed interface OverHead : Part { val who: Cast }

data class Bubble(override val who: Cast, val text: String, val wobbly: Boolean = false, val struck: Boolean = false) : OverHead
data class Badge(override val who: Cast, val text: String, val tone: Tone = Tone.GOOD) : OverHead
/** A card held up: [note] in small type under [text]; [Tone.BAD] is the imposter's red card. */
data class Card(override val who: Cast, val text: String, val note: String? = null, val tone: Tone = Tone.PLAIN) : OverHead
/** A phone only this character can see, showing [text]. */
data class Peek(override val who: Cast, val text: String) : OverHead
data class Typing(override val who: Cast) : OverHead
data class Tick(override val who: Cast) : OverHead
data class Crown(override val who: Cast) : OverHead
data class Trophy(override val who: Cast, val label: String) : OverHead
/** A score bar rising from the character's head, [points] tall. */
data class Bar(override val who: Cast, val points: Int) : OverHead
/** Three word cards fanned out over the drawer; [chosen] lifts, the others fade. */
data class Picks(override val who: Cast, val words: List<String>, val chosen: Int) : OverHead
/** A small sketch held over a character's head. */
data class HeldSketch(override val who: Cast, val doodle: Doodle) : OverHead
/** A paper slip that flies from a character into the centre [Bowl]. */
data class Slip(val who: Cast) : Part

/** A pill at the top of the stage. */
data class Title(val text: String) : Part
/** A bowl (or a ballot box) centre stage that slips fly into. */
data class Bowl(val ballot: Boolean = false) : Part
/** A big card centre stage. */
data class Prompt(val text: String) : Part
/** A row of chips; those in [off] grey out once they're all in. */
data class Chips(val labels: List<String>, val off: Set<Int> = emptySet()) : Part
/** A question and four colour-and-shape answers; [right] glows once it's in. */
data class Question(val text: String, val answers: List<String>, val right: Int? = null) : Part
/** A ring that runs down over the rest of the beat. */
data class Timer(val seconds: Int) : Part
/** A counter that ticks up to [upTo]. */
data class Counter(val label: String, val upTo: Int) : Part
/** Arcs from each of [from] to [to] (votes, or a hand-off). */
data class Arrows(val to: Cast, val from: List<Cast>) : Part
/** A scale across the stage, [left] to [right]. Pins and targets go on it. */
data class Scale(val left: String, val right: String) : Part
/** The target band at [at] (0 to 1) on the [Scale]; with [seenBy], only on that character's phone. */
data class Target(val at: Float, val seenBy: Cast? = null) : Part
/** A character's pin, sliding to [at] on the [Scale]. */
data class Pin(val who: Cast, val at: Float) : Part
/** Cards in a row; with [authors], each shows who wrote it. */
data class Answers(val texts: List<String>, val authors: List<Cast>? = null) : Part
/** A coloured dot from [who] landing on item [on] of the [Answers] or [Chain]. */
data class Vote(val who: Cast, val on: Int) : Part
/** A paper sheet centre stage with a drawing appearing on it. */
data class Sketch(val doodle: Doodle) : Part
/** A telestrations chain laid out in a row: words and drawings in turn. */
data class Chain(val links: List<Link>) : Part
data class Link(val who: Cast, val text: String? = null, val doodle: Doodle? = null)
/** A rubber stamp slammed on, tilted, over [over] (or centre stage). */
data class Stamp(val text: String, val over: Cast? = null) : Part
