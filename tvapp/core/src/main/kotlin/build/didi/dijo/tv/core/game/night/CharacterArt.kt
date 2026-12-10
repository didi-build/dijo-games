package build.didi.dijo.tv.core.game.night

/**
 * How characters are drawn (D23): SVG path data on a 100x100 canvas, the same as the phone's
 * `avatar.js` and the design canvas (CharacterArtTest keeps the phone in step). Body in the
 * character's colour; face parts in ink, plus a pink tongue and white eye shines.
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

    class Face(val fill: String = "", val stroke: String = "", val tongue: String = "", val shine: String = "")

    /** A filled circle as path data, written exactly as the phone's `dot()` writes it. */
    fun dot(x: Int, y: Int, r: Int) = "M${x - r} ${y}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0Z"

    private val eyes = dot(36, 52, 6) + dot(64, 52, 6)
    private const val SMILE = "M38 67Q50 79 62 67"

    val FACES: Map<String, Face> = linkedMapOf(
        "happy" to Face(fill = eyes, stroke = SMILE),
        "wink" to Face(fill = dot(36, 52, 6), stroke = "M58 53Q64 47 70 53$SMILE"),
        "wow" to Face(fill = eyes + dot(50, 73, 7)),
        "cool" to Face(fill = "M25 45H47V52A8 8 0 0 1 39 60H33A8 8 0 0 1 25 52ZM53 45H75V52A8 8 0 0 1 67 60H61A8 8 0 0 1 53 52Z", stroke = "M47 48H53M42 72Q53 77 61 69"),
        "sleepy" to Face(stroke = "M30 54Q36 59 42 54M58 54Q64 59 70 54M45 71H55"),
        "woozy" to Face(fill = dot(35, 50, 7), stroke = "M58 51Q64 56 70 49M36 72Q41 66 46 72T56 72T66 69"),
        "silly" to Face(fill = "M34 64H66Q66 81 50 81Q34 81 34 64Z", tongue = "M43 72Q43 86 50 86Q57 86 57 72Z", stroke = "M31 45L41 51L31 57M69 45L59 51L69 57"),
        "kiss" to Face(fill = eyes, stroke = "M49 64Q57 67 50 70Q57 73 49 76"),
        "weary" to Face(fill = "M37 77Q50 62 63 77Q50 71 37 77Z", stroke = "M30 48L41 53M70 48L59 53M28 40L38 44M72 40L62 44"),
        "tired" to Face(fill = "M29 51H43Q36 58 29 51ZM57 51H71Q64 58 57 51Z", stroke = "M30 61Q36 65 42 61M58 61Q64 65 70 61M44 74H56"),
        "pleading" to Face(fill = dot(36, 52, 9) + dot(64, 52, 9), shine = dot(39, 48, 3) + dot(67, 48, 3), stroke = "M27 37Q33 33 40 36M60 36Q67 33 73 37M44 74Q50 69 56 74"),
    )

    fun color(id: String) = COLORS[id] ?: COLORS.getValue("iris")
    fun body(id: String) = BODIES[id] ?: BODIES.getValue("round")
    fun face(id: String) = FACES[id] ?: FACES.getValue("happy")

    /** Answer options: colour plus shape, matching the phone, so nobody relies on colour alone. */
    val OPTION_COLORS = listOf(0xFF8E8CFFL, 0xFF4DA3FFL, 0xFF5EEAD4L, 0xFFFFB86BL, 0xFFFF8FC7L, 0xFFC6F36BL)
    /** 24x24 path data: circle, triangle, square, diamond, star, half-moon. */
    val OPTION_SHAPES = listOf(
        "M12 3a9 9 0 1 0 0 18a9 9 0 1 0 0-18z", "M12 3l10 18H2z", "M4 4h16v16H4z", "M12 2l10 10-10 10L2 12z",
        "M12 2l3 7h7l-5.5 4.5 2 7.5-6.5-4.5-6.5 4.5 2-7.5L2 9h7z", "M3 12a9 9 0 0 1 18 0z",
    )
}
