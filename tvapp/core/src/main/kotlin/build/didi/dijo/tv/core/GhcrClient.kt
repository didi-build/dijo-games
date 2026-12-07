package build.didi.dijo.tv.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Reads the TV app's own APK from a container registry, where CI pushes it as an OCI artifact:
 *
 *   oras push ghcr.io/didi-build/dijo-tv-apk:latest \
 *     --artifact-type application/vnd.didi.dijo.tv-apk \
 *     --annotation build.didi.dijo.versionCode=42 --annotation org.opencontainers.image.version=0.4.2 \
 *     app-release.apk:application/vnd.android.package-archive
 *
 * The package is meant to be PUBLIC: then the registry hands out an anonymous pull token and
 * the APK carries no secret. (A private package would need a GitHub token baked into the APK,
 * and anything in an APK can be extracted by whoever has the file.)
 *
 * Plain HttpURLConnection + kotlinx-serialization's JSON tree: works the same on a JVM and
 * on Android without extra HTTP libraries.
 */
class GhcrClient(
    private val repository: String,                 // e.g. "didi-build/dijo-tv-apk"
    private val registry: String = "ghcr.io",
    private val staticToken: String? = null,        // only for a private package; avoid
) {
    data class ApkRelease(
        val tag: String,
        val versionCode: Long,
        val versionName: String?,
        val digest: String,
        val size: Long,
    )

    /** Anonymous pull token (GHCR issues these for public packages). */
    fun token(): String = staticToken ?: run {
        val body = get("https://$registry/token?scope=repository:$repository:pull&service=$registry", auth = null)
        Json.parseToJsonElement(body).jsonObject["token"]!!.jsonPrimitive.content
    }

    fun manifest(ref: String, token: String = token()): JsonObject = Json.parseToJsonElement(
        get(
            "https://$registry/v2/$repository/manifests/$ref", auth = token,
            accept = "application/vnd.oci.image.manifest.v1+json, application/vnd.docker.distribution.manifest.v2+json",
        ),
    ).jsonObject

    /** The newest APK under [tag], or null if the tag's manifest holds no APK layer. */
    fun latest(tag: String = "latest"): ApkRelease? {
        val m = manifest(tag)
        val layer = m["layers"]?.jsonArray?.map { it.jsonObject }
            ?.firstOrNull { it["mediaType"]?.jsonPrimitive?.content == APK_MEDIA_TYPE } ?: return null
        val ann = m["annotations"]?.jsonObject ?: return null
        return ApkRelease(
            tag = tag,
            versionCode = ann[VERSION_CODE]?.jsonPrimitive?.content?.toLongOrNull() ?: return null,
            versionName = ann["org.opencontainers.image.version"]?.jsonPrimitive?.content,
            digest = layer["digest"]!!.jsonPrimitive.content,
            size = layer["size"]!!.jsonPrimitive.long,
        )
    }

    /**
     * Download a blob to [dest] and check its sha256 against the digest. GHCR answers a blob
     * request with a 307 to a signed URL on pkg-containers.githubusercontent.com; we follow it
     * by hand so the registry token is not sent to that other host.
     */
    fun download(digest: String, dest: File, onProgress: (Long) -> Unit = {}) {
        val conn = open("https://$registry/v2/$repository/blobs/$digest", token(), accept = null)
        conn.instanceFollowRedirects = false
        val target = if (conn.responseCode in 300..399) {
            val loc = conn.getHeaderField("Location") ?: throw IOException("redirect without Location")
            conn.disconnect()
            open(loc, auth = null, accept = null)
        } else conn
        if (target.responseCode != 200) throw IOException("blob HTTP ${target.responseCode}")
        val sha = MessageDigest.getInstance("SHA-256")
        var total = 0L
        target.inputStream.use { input ->
            dest.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buf); if (n < 0) break
                    out.write(buf, 0, n); sha.update(buf, 0, n); total += n; onProgress(total)
                }
            }
        }
        val got = "sha256:" + sha.digest().joinToString("") { "%02x".format(it) }
        if (got != digest) { dest.delete(); throw IOException("digest mismatch: $got != $digest") }
    }

    private fun open(url: String, auth: String?, accept: String?): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000; readTimeout = 30_000
            auth?.let { setRequestProperty("Authorization", "Bearer $it") }
            accept?.let { setRequestProperty("Accept", it) }
        }

    private fun get(url: String, auth: String?, accept: String? = null): String {
        val c = open(url, auth, accept)
        try {
            if (c.responseCode != 200) throw IOException("GET $url -> HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader().readText()
        } finally { c.disconnect() }
    }

    companion object {
        const val APK_MEDIA_TYPE = "application/vnd.android.package-archive"
        const val VERSION_CODE = "build.didi.dijo.versionCode"
    }
}
