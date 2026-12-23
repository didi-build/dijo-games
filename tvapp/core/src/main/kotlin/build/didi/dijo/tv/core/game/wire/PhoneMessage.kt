package build.didi.dijo.tv.core.game.wire

import build.didi.dijo.tv.core.game.night.Character
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/**
 * What a phone can send, one JSON object per WebSocket text frame, tagged by `t`:
 * `join {name, character?}`, `optIn {playing}`, `start`, `answer {answer}`, `reveal`, `next`,
 * `end`, `react {emoji}`, `categories {categories}`. Anything else parses to null and is answered with an error.
 */
sealed interface PhoneMessage {
    data class Join(val name: String, val character: Character?) : PhoneMessage
    data class OptIn(val playing: Boolean) : PhoneMessage
    data class Answer(val answer: JsonElement) : PhoneMessage
    data class React(val emoji: String) : PhoneMessage
    /** The driver chooses a picking game's categories in the lobby (D32). */
    data class Categories(val chosen: List<String>) : PhoneMessage
    data object Start : PhoneMessage
    data object Reveal : PhoneMessage
    data object Next : PhoneMessage
    data object End : PhoneMessage

    companion object {
        fun parse(text: String): PhoneMessage? {
            val o = runCatching { Json.parseToJsonElement(text) }.getOrNull() as? JsonObject ?: return null
            fun str(key: String) = (o[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
            return when (str("t")) {
                "join" -> Join(str("name") ?: return null, (o["character"] as? JsonObject)?.let(::character))
                "optIn" -> OptIn((o["playing"] as? JsonPrimitive)?.booleanOrNull ?: return null)
                "answer" -> Answer(o["answer"] ?: return null)
                "react" -> React(str("emoji") ?: return null)
                "categories" -> Categories((o["categories"] as? kotlinx.serialization.json.JsonArray)?.map { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content ?: return null } ?: return null)
                "start" -> Start
                "reveal" -> Reveal
                "next" -> Next
                "end" -> End
                else -> null
            }
        }

        private fun character(o: JsonObject): Character? {
            fun s(k: String) = (o[k] as? JsonPrimitive)?.takeIf { it.isString }?.content
            return Character(s("color") ?: return null, s("shape") ?: return null, s("face") ?: return null).migrated()
        }
    }
}
