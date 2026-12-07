package build.didi.dijo.tv.core.update

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull

/**
 * `update.json` on the latest GitHub release: the same format as dijo-tv. The release build writes
 * it (`:app:writeUpdateManifest`); the app only reads it. [sha256] is lower-case hex.
 */
data class UpdateManifest(
    val versionCode: Long,
    val versionName: String,
    val apkUrl: String,
    val sha256: String,
    val notes: String = "",
) {
    companion object {
        /** The manifest, or null when the file is not one the app can trust. */
        fun parse(body: String): UpdateManifest? {
            val o: JsonObject = try {
                Json.parseToJsonElement(body).jsonObject
            } catch (e: SerializationException) {
                return null
            } catch (e: IllegalArgumentException) {
                return null
            }
            val code = (o["versionCode"] as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull ?: return null
            val name = o.string("versionName") ?: return null
            val url = o.string("apkUrl") ?: return null
            val sha = o.string("sha256")?.lowercase() ?: return null
            return when {
                code <= 0 -> null
                name.isBlank() -> null
                !url.startsWith("https://") -> null
                !SHA256_HEX.matches(sha) -> null
                else -> UpdateManifest(code, name, url, sha, o.string("notes").orEmpty())
            }
        }

        private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

        private val SHA256_HEX = Regex("[0-9a-f]{64}")
    }
}
