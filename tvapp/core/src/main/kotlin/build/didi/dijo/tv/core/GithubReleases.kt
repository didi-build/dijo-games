package build.didi.dijo.tv.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Finds the newest APK in a public GitHub repository's Releases: the app's update channel.
 *
 * Convention: a release is tagged `v<versionCode>` (e.g. `v2`) and has the APK attached as an
 * asset ending in `.apk`. GitHub's "latest release" skips drafts and pre-releases, so a
 * release can be staged as a draft and published when ready.
 *
 * The repository must be public: the app carries no token (anything in an APK can be
 * extracted). Anonymous API calls are limited to 60 an hour per IP, plenty for a check on
 * launch.
 */
class GithubReleases(
    private val repository: String,                  // e.g. "didi-build/dijo-games"
    private val api: String = "https://api.github.com",
) {
    data class ApkRelease(val tag: String, val versionCode: Int, val apkName: String, val apkUrl: String, val size: Long)

    /** The latest published release with an APK, or null if there is none (or no release). */
    fun latest(): ApkRelease? {
        val c = (URL("$api/repos/$repository/releases/latest").openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000; readTimeout = 15_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "dijo-tv-updater")   // GitHub rejects requests without one
        }
        try {
            return when (c.responseCode) {
                200 -> parse(c.inputStream.bufferedReader().readText())
                404 -> null                                         // no published release yet
                else -> throw IOException("GitHub releases: HTTP ${c.responseCode}")
            }
        } finally { c.disconnect() }
    }

    companion object {
        /** `v2` -> 2. Anything else is not one of our releases. */
        fun versionCodeOf(tag: String): Int? = Regex("^v(\\d{1,9})$").find(tag.trim())?.groupValues?.get(1)?.toInt()

        fun parse(json: String): ApkRelease? {
            val r = Json.parseToJsonElement(json).jsonObject
            if (r.flag("draft") || r.flag("prerelease")) return null
            val tag = r["tag_name"]?.jsonPrimitive?.content ?: return null
            val code = versionCodeOf(tag) ?: return null
            val apk = r["assets"]?.jsonArray?.map { it.jsonObject }
                ?.firstOrNull { it["name"]?.jsonPrimitive?.content?.endsWith(".apk") == true } ?: return null
            return ApkRelease(
                tag = tag,
                versionCode = code,
                apkName = apk["name"]!!.jsonPrimitive.content,
                apkUrl = apk["browser_download_url"]!!.jsonPrimitive.content,
                size = apk["size"]?.jsonPrimitive?.longOrNull ?: 0,
            )
        }

        private fun JsonObject.flag(name: String) = this[name]?.jsonPrimitive?.booleanOrNull == true
    }
}
