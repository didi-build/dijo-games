package build.didi.dijo.tv.core.game.night

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.File

/**
 * When each question was last asked, so a game that picks its questions (`rounds:`) plays ones
 * nobody has had yet first. Keys are a question's category and text.
 */
interface QuestionHistory {
    /** When [key] was last asked (epoch ms), or null if never. */
    fun lastAsked(key: String): Long?
    fun record(keys: Collection<String>, at: Long)
}

/** History for one run only (tests, the dev server). */
class MemoryQuestionHistory : QuestionHistory {
    private val asked = mutableMapOf<String, Long>()
    override fun lastAsked(key: String) = asked[key]
    override fun record(keys: Collection<String>, at: Long) { keys.forEach { asked[it] = at } }
}

/**
 * History kept in [file] across nights (the TV's app storage). A missing or unreadable file
 * is an empty history. Writes go to a temporary file first, so a power cut never leaves half a file.
 */
class FileQuestionHistory(private val file: File) : QuestionHistory {
    private val asked: MutableMap<String, Long> = load()

    private fun load(): MutableMap<String, Long> = runCatching {
        (Json.parseToJsonElement(file.readText()) as JsonObject)
            .mapNotNull { (k, v) -> (v as? JsonPrimitive)?.longOrNull?.let { k to it } }.toMap(LinkedHashMap())
    }.getOrElse { linkedMapOf() }

    override fun lastAsked(key: String) = asked[key]

    override fun record(keys: Collection<String>, at: Long) {
        keys.forEach { asked[it] = at }
        // Keep the most recent ones; old enough questions count as new again.
        if (asked.size > MAX) asked.entries.sortedBy { it.value }.take(asked.size - MAX).forEach { asked.remove(it.key) }
        runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.path + ".tmp")
            tmp.writeText(JsonObject(asked.mapValues { JsonPrimitive(it.value) }).toString())
            if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
        }
    }

    companion object {
        const val MAX = 5000
    }
}
