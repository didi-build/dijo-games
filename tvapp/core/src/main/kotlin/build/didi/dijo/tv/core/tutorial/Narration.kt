package build.didi.dijo.tv.core.tutorial

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

/**
 * When each word of a narration is said: (character index where a word starts, ms from the
 * start of the line). From a recorded clip's alignment, or estimated for a voice we can't time.
 */
class CueTimes(private val narration: String, private val wordStarts: List<Pair<Int, Long>>) {
    /** When [cue] (a word or phrase of the narration, any case) starts being said; null if it isn't in it. */
    fun at(cue: String): Long? {
        val i = narration.indexOf(cue, ignoreCase = true).takeIf { it >= 0 } ?: return null
        return wordStarts.lastOrNull { it.first <= i }?.second ?: 0
    }

    companion object {
        /** About 2.6 words a second, as the TV's own voice reads (rate 0.95). */
        const val ESTIMATED_MS_PER_WORD = 385L

        fun estimate(narration: String): CueTimes = CueTimes(narration, wordStartsOf(narration).mapIndexed { k, i -> i to k * ESTIMATED_MS_PER_WORD })

        fun wordStartsOf(text: String): List<Int> = text.indices.filter { i -> !text[i].isWhitespace() && (i == 0 || text[i - 1].isWhitespace()) }
    }
}

/**
 * The recorded voice's manifest (`assets/voice/manifest.json`, written by
 * `tvapp/scripts/make-voice.py`): for each clip, the text it says and when each word starts.
 */
class VoiceManifest(val clips: Map<String, Clip>) {
    /** What a clip says, when each word starts, and how long it runs (null if not recorded). */
    data class Clip(val text: String, val wordStarts: List<Pair<Int, Long>>, val durationMs: Long? = null)

    /** The clip for a beat (counted from 0) if it says exactly [text]: a stale clip is never played. */
    fun clipFor(gameId: String, beat: Int, text: String): Clip? = clips[clipName(gameId, beat)]?.takeIf { it.text == text }

    companion object {
        fun clipName(gameId: String, beat: Int) = "$gameId-${beat + 1}.mp3"

        fun parse(json: String): VoiceManifest {
            val clips = Json.parseToJsonElement(json).jsonObject["clips"]?.jsonObject.orEmpty()
            return VoiceManifest(
                clips.mapValues { (_, v) ->
                    val o = v.jsonObject
                    Clip(
                        o.getValue("text").jsonPrimitive.content,
                        o["words"]?.jsonArray?.map { w -> w.jsonArray.let { it[0].jsonPrimitive.int to it[1].jsonPrimitive.long } }.orEmpty(),
                        o["durationMs"]?.jsonPrimitive?.long,
                    )
                },
            )
        }
    }
}
