package build.didi.dijo.tv.core.update

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import java.io.File
import java.net.InetSocketAddress
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The real fetcher and downloader against a local HTTP server (the JDK's own). */
class HttpTest {
    private val apk = ByteArray(300_000) { (it % 251).toByte() }
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/update.json") { ex ->
            val body = """{"versionCode":3}""".toByteArray()
            ex.sendResponseHeaders(200, body.size.toLong()); ex.responseBody.use { it.write(body) }
        }
        createContext("/latest/update.json") { ex ->   // like releases/latest/download/...
            ex.responseHeaders.add("Location", "/update.json"); ex.sendResponseHeaders(302, -1); ex.close()
        }
        createContext("/missing") { ex -> ex.sendResponseHeaders(404, -1); ex.close() }
        createContext("/app.apk") { ex ->
            ex.sendResponseHeaders(200, apk.size.toLong()); ex.responseBody.use { it.write(apk) }
        }
        createContext("/truncated.apk") { ex ->
            ex.sendResponseHeaders(200, apk.size.toLong())   // promises the whole file...
            ex.responseBody.write(apk, 0, 1000)              // ...sends 1000 bytes and hangs up
            ex.close()
        }
        start()
    }
    private val base = "http://127.0.0.1:${server.address.port}"
    private val dir: File = Files.createTempDirectory("dl").toFile()

    @AfterTest fun stop() { server.stop(0); dir.deleteRecursively() }

    @Test fun `fetcher follows redirects and reports 404 with its code`() = runBlocking {
        assertEquals(FetchResult.Ok("""{"versionCode":3}"""), UrlFetcher().get("$base/latest/update.json"))
        assertEquals(404, (UrlFetcher().get("$base/missing") as FetchResult.Failed).httpCode)
        val down = UrlFetcher(connectTimeoutMs = 500).get("http://127.0.0.1:1/update.json") as FetchResult.Failed
        assertNull(down.httpCode, "network failure has no HTTP code")
    }

    @Test fun `downloader streams the file and reports progress up to 1`() = runBlocking {
        val into = File(dir, "a.apk.part")
        val progress = mutableListOf<Float>()
        assertNull(UrlFileDownloader().download("$base/app.apk", into) { progress += it })
        assertContentEquals(apk, into.readBytes())
        assertEquals(1f, progress.last())
        assertTrue(progress.zipWithNext().all { (a, b) -> b >= a })
    }

    @Test fun `failed downloads leave no file`() = runBlocking {
        val into = File(dir, "b.apk.part")
        assertEquals("HTTP 404", UrlFileDownloader().download("$base/missing", into) {})
        assertFalse(into.exists())
        assertNotNull(UrlFileDownloader().download("$base/truncated.apk", into) {})
        assertFalse(into.exists())
    }
}
