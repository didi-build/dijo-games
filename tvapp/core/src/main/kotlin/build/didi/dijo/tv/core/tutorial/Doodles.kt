package build.didi.dijo.tv.core.tutorial

/** The [Doodle]s as SVG path strokes on a 400 x 300 page, in drawing order. */
object Doodles {
    private fun circle(cx: Int, cy: Int, r: Int) = "M${cx - r} ${cy}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0"

    private val cat = listOf(
        "M150 222Q148 162 210 165Q250 168 252 222",                  // body
        circle(268, 150, 28),                                        // head
        "M248 134L250 110L264 126M274 126L288 110L290 134",          // ears
        "M151 200Q118 182 130 148",                                  // tail
        "M260 146V152M277 146V152M264 162Q268 166 273 162",          // face
    )

    fun strokes(d: Doodle): List<String> = when (d) {
        Doodle.LIGHTHOUSE -> listOf(
            "M168 262L186 112H214L232 262Z",
            "M176 196H224M181 152H219",
            "M182 112V86H218V112",
            "M176 86L200 64L224 86",
            "M232 94L304 74M232 102L304 120M168 94L96 74M168 102L96 120",
            "M60 272Q80 256 100 272T140 272M260 272Q280 256 300 272T340 272",
        )
        Doodle.CAT_SKATEBOARD -> cat + listOf(
            "M108 230H292Q302 230 296 240H104Q98 230 108 230",
            circle(140, 254, 11) + circle(260, 254, 11),
        )
        Doodle.CAT_SURFING -> cat + listOf(
            "M96 236Q200 214 304 236Q200 252 96 236",
            "M40 276Q70 256 100 276T160 276T220 276T280 276T340 276",
        )
        Doodle.GIRAFFE -> listOf(
            "M140 200Q140 170 180 170H250Q276 170 276 200Q276 216 250 216H170Q140 216 140 200",
            "M162 216V276M186 216V276M240 216V276M262 216V276",
            "M250 176L284 70M268 178L302 76",
            "M280 70Q284 50 310 55Q332 62 322 76Q304 82 284 76",
            "M293 56L290 42M304 56L305 42",
            circle(190, 188, 8) + circle(226, 196, 7) + circle(282, 120, 6),
        )
    }
}
