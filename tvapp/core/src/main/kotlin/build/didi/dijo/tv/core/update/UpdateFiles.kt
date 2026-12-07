package build.didi.dijo.tv.core.update

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.File
import java.security.MessageDigest
import java.time.Duration
import java.time.Instant

/** What survives a restart: when the last check succeeded, and a verified APK waiting to be installed. */
data class UpdateRecord(val lastChecked: Instant?, val ready: ReadyApk?)

/** A downloaded APK whose SHA-256 matched its manifest. */
data class ReadyApk(val versionCode: Long, val versionName: String, val sha256: String)

/**
 * The update folder in the app's private storage: `state.json`, `dijo-games.apk` (verified) and
 * `dijo-games.apk.part` (downloading). The APK only takes its final name after its checksum matched.
 */
class UpdateFiles(private val dir: File) {
    companion object {
        /** Longer than any install takes, including a confirmation dialog left open for a while. */
        val INSTALL_WINDOW: Duration = Duration.ofMinutes(15)
    }

    val apk: File get() = File(dir, "dijo-games.apk")
    val partial: File get() = File(dir, "dijo-games.apk.part")
    private val state get() = File(dir, "state.json")
    private val installing get() = File(dir, "installing")

    fun read(): UpdateRecord {
        if (!state.exists()) return UpdateRecord(null, null)
        return try {
            val o = Json.parseToJsonElement(state.readText()).jsonObject
            fun long(k: String) = (o[k] as? JsonPrimitive)?.longOrNull
            fun str(k: String) = (o[k] as? JsonPrimitive)?.takeIf { it.isString }?.content
            val code = long("readyVersionCode"); val name = str("readyVersionName"); val sha = str("readySha256")
            UpdateRecord(
                lastChecked = long("lastCheckedEpochMs")?.let(Instant::ofEpochMilli),
                ready = if (code != null && name != null && sha != null) ReadyApk(code, name, sha) else null,
            )
        } catch (e: SerializationException) {
            UpdateRecord(null, null) // Unreadable (or from another version): check again from scratch.
        } catch (e: IllegalArgumentException) {
            UpdateRecord(null, null)
        }
    }

    fun write(record: UpdateRecord) {
        dir.mkdirs()
        val json = buildJsonObject {
            record.lastChecked?.let { put("lastCheckedEpochMs", it.toEpochMilli()) }
            record.ready?.let { put("readyVersionCode", it.versionCode); put("readyVersionName", it.versionName); put("readySha256", it.sha256) }
        }
        val tmp = File(dir, "state.json.tmp")
        tmp.writeText(json.toString())
        check(tmp.renameTo(state)) { "Could not replace state.json" }
    }

    /** Moves a verified download into place. */
    fun promotePartial() {
        apk.delete()
        check(partial.renameTo(apk)) { "Could not move the downloaded APK into place" }
    }

    /** Set just before Install hands the APK to Android, so the new version knows to reopen itself. */
    fun markInstalling(now: Instant) {
        dir.mkdirs()
        installing.writeText(now.toEpochMilli().toString())
    }

    /**
     * In the new version, right after an update: true when this app started it in the last
     * [INSTALL_WINDOW] (not, say, a manual install days after a cancelled one). Clears the mark.
     */
    fun takeInstalling(now: Instant): Boolean {
        val started = installing.takeIf { it.exists() }?.readText()?.trim()?.toLongOrNull()
        installing.delete()
        return started != null && now.toEpochMilli() - started in 0..INSTALL_WINDOW.toMillis()
    }

    fun deleteApks() {
        partial.delete()
        apk.delete()
    }
}

/** Lower-case hex SHA-256 of the file's bytes. */
fun File.sha256Hex(): String {
    val digest = MessageDigest.getInstance("SHA-256")
    inputStream().use { input ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            digest.update(buffer, 0, n)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(java.util.Locale.ROOT, it) }
}
