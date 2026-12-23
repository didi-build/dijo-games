package build.didi.dijo.tv.core.game.night

/**
 * How characters are drawn (D23, D35): SVG path data on a 100x100 canvas, the same as the phone's
 * `avatar.js` (CharacterArtTest keeps the phone in step). Body in the character's colour; a face
 * is a list of parts (ink, lines, a pink tongue, white shines, white eyes with an ink rim), each
 * with the way it moves when the character is alive ([CharacterMotion]).
 */
object CharacterArt {
    val COLORS: Map<String, Long> = linkedMapOf(
        "iris" to 0xFF8E8CFF, "sky" to 0xFF4DA3FF, "mint" to 0xFF5EEAD4,
        "mango" to 0xFFFFB86B, "bubblegum" to 0xFFFF8FC7, "lime" to 0xFFC6F36B,
    )

    val BODIES: Map<String, String> = linkedMapOf(
        "round" to "M50 4A46 46 0 1 1 49.99 4Z",
        "square" to "M30 6H70A24 24 0 0 1 94 30V70A24 24 0 0 1 70 94H30A24 24 0 0 1 6 70V30A24 24 0 0 1 30 6Z",
        "ghost" to "M12 94V48A38 38 0 0 1 88 48V94L75 84L62 94L50 84L38 94L25 84Z",
        "cat" to "M12 46L16 6L40 24Q50 20 60 24L84 6L88 46Q92 95 50 95Q8 95 12 46Z",
        "drop" to "M50 4Q92 50 90 64A40 32 0 0 1 10 64Q8 50 50 4Z",
    )

    /** How a part is painted: ink fill, ink line, pink tongue, white shine, white with an ink rim. */
    enum class Paint { INK, LINE, TONGUE, SHINE, WHITE }

    /** How a part moves (see [CharacterMotion.part]). */
    enum class Move { NONE, BLINK, GRIN, WINK, SMIRK, OH, YAWN, WAVE, TONGUE, SQUINT, PUCKER, ARCH, SIDE_EYE, HMM, BROW_LIFT, LIP, GAZE, SHINE }

    /** How the whole character moves (see [CharacterMotion.body]). */
    enum class Body { SWAY, NOD, SLOW, WOBBLE, LEAN, TILT }

    /** A little extra some faces have: a glint across sunglasses, floating z's, a heart. */
    enum class Extra { GLINT, ZZ, HEART }

    class Part(val d: String, val paint: Paint, val move: Move = Move.NONE)

    class Face(val parts: List<Part>, val body: Body = Body.SWAY, val extra: Extra? = null) {
        private fun joined(p: Paint) = parts.filter { it.paint == p }.joinToString("") { it.d }
        val fill get() = joined(Paint.INK)
        val stroke get() = joined(Paint.LINE)
        val tongue get() = joined(Paint.TONGUE)
        val shine get() = joined(Paint.SHINE)
        val whites get() = joined(Paint.WHITE)
    }

    /** A filled circle as path data, written exactly as the phone's `dot()` writes it. */
    fun dot(x: Int, y: Int, r: Int) = "M${x - r} ${y}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0Z"

    private val eyes = dot(36, 52, 6) + dot(64, 52, 6)
    private const val SMILE = "M38 67Q50 79 62 67"
    /** The sunglasses' lenses, also the glint's clip. */
    const val SHADES = "M25 45H47V52A8 8 0 0 1 39 60H33A8 8 0 0 1 25 52ZM53 45H75V52A8 8 0 0 1 67 60H61A8 8 0 0 1 53 52Z"

    private fun ink(d: String, m: Move = Move.NONE) = Part(d, Paint.INK, m)
    private fun line(d: String, m: Move = Move.NONE) = Part(d, Paint.LINE, m)

    val FACES: Map<String, Face> = linkedMapOf(
        "happy" to Face(listOf(ink(eyes, Move.BLINK), line(SMILE, Move.GRIN))),
        "wink" to Face(listOf(ink(dot(36, 52, 6), Move.BLINK), line("M58 53Q64 47 70 53", Move.WINK), line(SMILE, Move.SMIRK))),
        "wow" to Face(listOf(ink(eyes, Move.BLINK), ink(dot(50, 73, 7), Move.OH))),
        "cool" to Face(listOf(ink(SHADES), line("M47 48H53"), line("M42 72Q53 77 61 69", Move.SMIRK)), Body.NOD, Extra.GLINT),
        "sleepy" to Face(listOf(line("M30 54Q36 59 42 54M58 54Q64 59 70 54"), line("M44 74H56", Move.YAWN)), Body.SLOW, Extra.ZZ),
        "woozy" to Face(listOf(ink(dot(35, 50, 7), Move.BLINK), line("M58 51Q64 56 70 49"), line("M36 72Q41 66 46 72T56 72T66 69", Move.WAVE)), Body.WOBBLE),
        "silly" to Face(listOf(line("M31 45L41 51L31 57M69 45L59 51L69 57", Move.SQUINT), ink("M34 64H66Q66 81 50 81Q34 81 34 64Z"), Part("M43 72Q43 86 50 86Q57 86 57 72Z", Paint.TONGUE, Move.TONGUE))),
        "kiss" to Face(listOf(ink(eyes, Move.BLINK), line("M49 64Q57 67 50 70Q57 73 49 76", Move.PUCKER)), extra = Extra.HEART),
        "suspicious" to Face(
            listOf(line("M25 30Q33 22 43 31", Move.ARCH), line("M58 41H74"), ink(dot(35, 51, 6) + dot(65, 52, 5), Move.SIDE_EYE), line("M40 75L60 72", Move.HMM)),
            Body.TILT,
        ),
        "pleading" to Face(
            listOf(
                Part(dot(34, 54, 14) + dot(66, 54, 14), Paint.WHITE),
                ink(dot(35, 55, 10) + dot(65, 55, 10), Move.GAZE),
                Part(dot(38, 50, 4) + dot(68, 50, 4), Paint.SHINE, Move.SHINE),
                Part(dot(31, 59, 2) + dot(61, 59, 2), Paint.SHINE, Move.SHINE),
                line("M24 38Q32 36 40 29M60 29Q68 36 76 38", Move.BROW_LIFT),
                line("M44 79Q50 75 56 79", Move.LIP),
            ),
            Body.LEAN,
        ),
    )

    /** The floating "z" and the kiss's heart, drawn above the head. */
    const val ZZ = "M66 18H76L66 28H76"
    const val HEART = "M80 30c-3-4-9-1-6 4l6 6 6-6c3-5-3-8-6-4z"

    fun color(id: String) = COLORS[id] ?: COLORS.getValue("iris")
    fun body(id: String) = BODIES[id] ?: BODIES.getValue("round")
    fun face(id: String) = FACES[Character.RETIRED_FACES[id] ?: id] ?: FACES.getValue("happy")

    /** Answer options: colour plus shape, matching the phone, so nobody relies on colour alone. */
    val OPTION_COLORS = listOf(0xFF8E8CFFL, 0xFF4DA3FFL, 0xFF5EEAD4L, 0xFFFFB86BL, 0xFFFF8FC7L, 0xFFC6F36BL)
    /** 24x24 path data: circle, triangle, square, diamond, star, half-moon. */
    val OPTION_SHAPES = listOf(
        "M12 3a9 9 0 1 0 0 18a9 9 0 1 0 0-18z", "M12 3l10 18H2z", "M4 4h16v16H4z", "M12 2l10 10-10 10L2 12z",
        "M12 2l3 7h7l-5.5 4.5 2 7.5-6.5-4.5-6.5 4.5 2-7.5L2 9h7z", "M3 12a9 9 0 0 1 18 0z",
    )
}
