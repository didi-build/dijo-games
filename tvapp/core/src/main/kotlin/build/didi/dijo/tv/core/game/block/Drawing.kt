package build.didi.dijo.tv.core.game.block

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

/**
 * One pen stroke on a [Drawing.WIDTH] × [Drawing.HEIGHT] page: a colour from
 * [Drawing.COLORS], thin or thick, and its points as x, y pairs. [id] is the phone's own
 * number for the stroke, so a stroke can be sent while it's still being drawn and replaced
 * as it grows.
 */
data class Stroke(val id: Int, val color: Int, val thick: Boolean, val points: List<Int>)

/** Drawings (D31: Telestrations and Pictionary), as phones send them and screens draw them. */
object Drawing {
    const val WIDTH = 400
    const val HEIGHT = 300
    /** Ink, red, blue, green, yellow: the phone's palette, in order. */
    val COLORS: List<Long> = listOf(0xFF1B1B1F, 0xFFFF5A5F, 0xFF3D8BFD, 0xFF2FBF71, 0xFFFFC233)
    /** Line widths on the page, thin and thick. */
    const val THIN = 5f
    const val THICK = 14f
    /** Most numbers (x and y each count) in one stroke; a phone starts a new stroke past this. */
    const val MAX_STROKE = 600
    /** Most strokes in one drawing. */
    const val MAX_STROKES = 400

    /** A stroke from `{"id": 3, "c": 0, "w": 1, "p": [x, y, ...]}`, or null if it isn't a valid one. */
    fun parse(json: JsonElement?): Stroke? {
        val o = json as? JsonObject ?: return null
        val id = (o["id"] as? JsonPrimitive)?.intOrNull ?: return null
        val c = (o["c"] as? JsonPrimitive)?.intOrNull?.takeIf { it in COLORS.indices } ?: return null
        val w = (o["w"] as? JsonPrimitive)?.intOrNull?.takeIf { it == 0 || it == 1 } ?: return null
        val raw = o["p"] as? JsonArray ?: return null
        if (raw.size < 2 || raw.size % 2 != 0 || raw.size > MAX_STROKE) return null
        val points = raw.mapIndexed { i, e ->
            val v = (e as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull ?: return null
            if (v < 0 || v > (if (i % 2 == 0) WIDTH else HEIGHT)) return null
            v
        }
        return Stroke(id, c, w == 1, points)
    }

    fun json(strokes: List<Stroke>) = JsonArray(strokes.map { s ->
        buildJsonObject { put("c", s.color); put("w", if (s.thick) 1 else 0); put("p", JsonArray(s.points.map(::JsonPrimitive))) }
    })
}

/**
 * A drawing being made. Changes replace [strokes] with a new list, so screens on another
 * thread always see a whole drawing, never one half-changed.
 */
class Sketch {
    @Volatile var strokes: List<Stroke> = emptyList(); private set

    /**
     * Applies a drawing answer: `{"draw": stroke}` adds a stroke or grows the last one (same
     * id), `{"undo": true}` takes the last one back, `{"clear": true}` starts again. Null if
     * [json] isn't a drawing answer; false if it is one but isn't valid.
     */
    fun apply(json: JsonObject): Boolean? {
        fun flag(name: String) = (json[name] as? JsonPrimitive)?.booleanOrNull == true
        return when {
            json.containsKey("draw") -> {
                val s = Drawing.parse(json["draw"]) ?: return false
                val last = strokes.lastOrNull()
                strokes = when {
                    last != null && last.id == s.id -> strokes.dropLast(1) + s
                    strokes.size >= Drawing.MAX_STROKES -> return false
                    else -> strokes + s
                }
                true
            }
            flag("undo") -> { strokes = strokes.dropLast(1); true }
            flag("clear") -> { strokes = emptyList(); true }
            else -> null
        }
    }
}
