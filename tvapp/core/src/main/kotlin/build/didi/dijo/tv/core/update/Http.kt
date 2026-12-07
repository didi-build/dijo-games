package build.didi.dijo.tv.core.update

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.MalformedURLException
import java.net.URL

/** The result of one GET. Never thrown: every failure is a [Failed] with a reason. */
sealed interface FetchResult {
    data class Ok(val body: String) : FetchResult

    /** [httpCode] is set when the server answered with an error status, null for network failures. */
    data class Failed(val reason: String, val httpCode: Int? = null) : FetchResult
}

/** Small text downloads (`update.json`). An interface so callers are tested with fakes. */
fun interface HttpFetcher {
    suspend fun get(url: String): FetchResult
}

/** Large downloads (the update APK) streamed to a file. An interface so callers are tested with fakes. */
fun interface FileDownloader {
    /**
     * Downloads [url] into [into], replacing it, and reports progress 0..1 when the size is known.
     * Returns null on success, else why it failed; a failed download leaves no file behind.
     */
    suspend fun download(url: String, into: File, onProgress: (Float) -> Unit): String?
}

/**
 * Plain HttpURLConnection (no extra HTTP library, same on the JVM and Android). Redirects are
 * followed: `releases/latest/download/...` answers with redirects to the real file.
 */
class UrlFetcher(private val connectTimeoutMs: Int = 5_000, private val readTimeoutMs: Int = 10_000) : HttpFetcher {
    override suspend fun get(url: String): FetchResult = withContext(Dispatchers.IO) {
        val c = try {
            open(url, connectTimeoutMs, readTimeoutMs)
        } catch (e: MalformedURLException) {
            return@withContext FetchResult.Failed("Bad URL: $url")
        }
        try {
            val code = c.responseCode
            if (code in 200..299) FetchResult.Ok(c.inputStream.bufferedReader().readText())
            else FetchResult.Failed("HTTP $code", code)
        } catch (e: IOException) {
            FetchResult.Failed(e.javaClass.simpleName + (e.message?.let { ": $it" } ?: ""))
        } finally {
            c.disconnect()
        }
    }
}

/** No overall time limit (an APK takes a while on slow Wi-Fi), but a stalled connection fails. */
class UrlFileDownloader(private val connectTimeoutMs: Int = 10_000, private val readTimeoutMs: Int = 30_000) : FileDownloader {
    override suspend fun download(url: String, into: File, onProgress: (Float) -> Unit): String? = withContext(Dispatchers.IO) {
        val c = try {
            open(url, connectTimeoutMs, readTimeoutMs)
        } catch (e: MalformedURLException) {
            return@withContext "Bad URL: $url"
        }
        try {
            val code = c.responseCode
            if (code !in 200..299) return@withContext "HTTP $code"
            val total = c.contentLengthLong
            into.parentFile?.mkdirs()
            c.inputStream.use { input ->
                into.outputStream().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        done += n
                        if (total > 0) onProgress((done.toFloat() / total).coerceAtMost(1f))
                    }
                    if (total > 0 && done != total) throw IOException("Connection closed after $done of $total bytes")
                }
            }
            null
        } catch (e: IOException) {
            into.delete()
            e.javaClass.simpleName + (e.message?.let { ": $it" } ?: "")
        } catch (e: CancellationException) {
            into.delete()
            throw e
        } finally {
            c.disconnect()
        }
    }
}

private fun open(url: String, connectTimeoutMs: Int, readTimeoutMs: Int): HttpURLConnection =
    (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = connectTimeoutMs
        readTimeout = readTimeoutMs
        instanceFollowRedirects = true
        setRequestProperty("User-Agent", "dijo-games-updater")
    }
