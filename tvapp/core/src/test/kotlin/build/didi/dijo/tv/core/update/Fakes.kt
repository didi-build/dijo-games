package build.didi.dijo.tv.core.update

import java.io.File
import java.security.MessageDigest

internal class ScriptedFetcher(var answer: FetchResult = FetchResult.Failed("HTTP 404", 404)) : HttpFetcher {
    var calls = 0
    override suspend fun get(url: String): FetchResult {
        calls++
        return answer
    }
}

/** Serves [bytes] for any URL, in two halves, unless [error] is set. */
internal class FakeDownloader(var bytes: ByteArray = ApkBytes, var error: String? = null) : FileDownloader {
    var calls = 0
    val progress = mutableListOf<Float>()
    override suspend fun download(url: String, into: File, onProgress: (Float) -> Unit): String? {
        calls++
        error?.let { return it }
        into.parentFile?.mkdirs()
        into.writeBytes(bytes)
        listOf(0.5f, 1f).forEach { progress += it; onProgress(it) }
        return null
    }
}

internal class RecordingInstaller : ApkInstaller {
    val installed = mutableListOf<ByteArray>()
    override fun install(apk: File) {
        installed += apk.readBytes()
    }
}

internal val ApkBytes = "pretend this is dijo games v3".toByteArray()

internal fun sha256(bytes: ByteArray) =
    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

internal fun manifest(versionCode: Long = 3, versionName: String = "v3", sha: String = sha256(ApkBytes)) = FetchResult.Ok(
    """{"versionCode": $versionCode, "versionName": "$versionName", "apkUrl": "https://example.com/a.apk", "sha256": "$sha"}""",
)
