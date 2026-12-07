package build.didi.dijo.tv.core

import java.io.File
import java.net.ServerSocket
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Runs the real Ktor server on the stand-in site (and on Doot's build if DOOT_SITE is set). */
class SiteServerTest {
    private val port = ServerSocket(0).use { it.localPort }
    private val site = File(System.getProperty("standinSite"))
    private lateinit var server: SiteServer
    private val blobDir = kotlin.io.path.createTempDirectory("blobs").toFile()
    private val blobs = BlobStore(blobDir)
    private val http = HttpClient.newBuilder().proxy(HttpClient.Builder.NO_PROXY).build()

    @BeforeTest fun start() { server = SiteServer(site, port, host = "127.0.0.1", blobs = blobs); server.start() }
    @AfterTest fun stop() = server.stop()

    /** Sends a request with an explicit Host header, as a phone would ("192.168.1.20:8090"). */
    private fun get(path: String, host: String? = null, range: String? = null): HttpResponse<String> {
        val b = HttpRequest.newBuilder(URI("http://127.0.0.1:$port$path"))
        // java.net.http forbids setting Host directly; X-Forwarded-Host is not what we read,
        // so tests that need another Host use the raw-socket helper below.
        range?.let { b.header("Range", it) }
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString())
    }

    private fun rawGet(path: String, host: String): Pair<String, String> {
        java.net.Socket("127.0.0.1", port).use { s ->
            s.getOutputStream().write("GET $path HTTP/1.1\r\nHost: $host\r\nConnection: close\r\n\r\n".toByteArray())
            val resp = s.getInputStream().readBytes().toString(Charsets.UTF_8)
            return resp.substringBefore("\r\n\r\n") to resp.substringAfter("\r\n\r\n")
        }
    }

    @Test fun `html gets the relay url of the Host the client used`() {
        val (_, phone) = rawGet("/games/", "192.168.1.20:8090")
        assertTrue(phone.contains("""window.__RELAY__ = "ws://192.168.1.20:7330""""), phone)
        assertFalse(phone.contains(SiteRules.RELAY_PLACEHOLDER))
        val tv = get("/games/").body()
        assertTrue(tv.contains("ws://127.0.0.1:7330"))
    }

    @Test fun `js is served byte-identical with the right type`() {
        val r = get("/games/app.js")
        assertEquals(200, r.statusCode())
        assertEquals("text/javascript; charset=utf-8", r.headers().firstValue("content-type").get())
        assertTrue(r.body().contains(SiteRules.RELAY_PLACEHOLDER))
        assertEquals(File(site, "games/app.js").readText(), r.body())
    }

    @Test fun `spa fallback and 404s`() {
        val (head, body) = rawGet("/play/ABCD", "10.1.2.3:8090")
        assertTrue(head.startsWith("HTTP/1.1 200"), head)
        assertTrue(head.lowercase().contains("cache-control: no-cache"), head)
        assertTrue(body.contains("SPA fallback: 200.html") && body.contains("ws://10.1.2.3:7330"))
        assertTrue(get("/games/some/deep/route").body().contains("dijo TV host: test page"))
        assertEquals(404, get("/games/missing.js").statusCode())
        assertTrue(get("/..%2f..%2fetc/passwd").statusCode() in setOf(400, 404))
    }

    private fun post(path: String, type: String?, body: ByteArray): HttpResponse<String> {
        val b = HttpRequest.newBuilder(URI("http://127.0.0.1:$port$path")).POST(HttpRequest.BodyPublishers.ofByteArray(body))
        type?.let { b.header("Content-Type", it) }
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString())
    }

    @Test fun `doot session stub and unknown api paths`() {
        val s = get("/api/auth/get-session")
        assertEquals(200, s.statusCode()); assertEquals("null", s.body())
        assertTrue(s.headers().firstValue("content-type").get().startsWith("application/json"))
        assertEquals(404, get("/api/whatever").statusCode())
        assertEquals(404, get("/api/rooms/ABCD/blobs/1").statusCode())
        assertEquals(404, post("/api/rooms/TOOLONG/blobs", "image/png", byteArrayOf(1)).statusCode())
    }

    @Test fun `blob upload and download round trip`() {
        val png = ByteArray(300_000) { (it % 251).toByte() }
        val r = post("/api/rooms/AB12/blobs", "image/png", png)
        assertEquals(200, r.statusCode(), r.body())
        val url = Regex("\"url\":\"([^\"]+)\"").find(r.body())!!.groupValues[1]
        assertTrue(Regex("^/api/rooms/AB12/blobs/[0-9a-f-]{36}\\.png$").matches(url), url)
        val g = http.send(HttpRequest.newBuilder(URI("http://127.0.0.1:$port$url")).build(), HttpResponse.BodyHandlers.ofByteArray())
        assertEquals(200, g.statusCode())
        assertEquals("image/png", g.headers().firstValue("content-type").get())
        assertEquals("private, max-age=300", g.headers().firstValue("cache-control").get())
        assertTrue(png.contentEquals(g.body()))
        val j = post("/api/rooms/AB12/blobs", "application/json; charset=utf-8", "{\"a\":1}".toByteArray())
        assertTrue(j.body().contains(".json\""))
        assertEquals(404, get("/api/rooms/AB12/blobs/00000000-0000-0000-0000-000000000000.png").statusCode())
    }

    @Test fun `blob upload rejections`() {
        assertEquals(400, post("/api/rooms/AB12/blobs", "text/plain", byteArrayOf(1)).statusCode())
        assertEquals(400, post("/api/rooms/AB12/blobs", null, byteArrayOf(1)).statusCode())
        assertEquals(400, post("/api/rooms/AB12/blobs", "image/webp", ByteArray(0)).statusCode())
        assertEquals(413, post("/api/rooms/AB12/blobs", "image/jpeg", ByteArray(5 * 1024 * 1024 + 1)).statusCode())
        assertEquals(200, post("/api/rooms/AB12/blobs", "image/jpeg", ByteArray(5 * 1024 * 1024)).statusCode())
        // Nothing half-written is left behind.
        assertTrue(blobDir.walk().none { it.name.endsWith(".part") })
    }

    @Test fun `range requests work for media seeking`() {
        val r = get("/games/app.css", range = "bytes=0-3")
        assertEquals(206, r.statusCode())
        assertEquals(4, r.body().length)
    }

    @Test fun `real doot build when available`() {
        val doot = System.getenv("DOOT_SITE")?.let(::File)?.takeIf { it.isDirectory } ?: return println("DOOT_SITE not set, skipped")
        server.stop(); server = SiteServer(doot, port, host = "127.0.0.1", blobs = blobs); server.start()
        val (h1, root) = rawGet("/", "192.168.1.20:8090")
        assertTrue(h1.startsWith("HTTP/1.1 200")); assertTrue(root.contains("ws://192.168.1.20:7330"))
        assertFalse(root.contains(SiteRules.RELAY_PLACEHOLDER))
        val (h2, play) = rawGet("/play/ZZZZ", "192.168.1.20:8090")
        assertTrue(h2.startsWith("HTTP/1.1 200")); assertTrue(play.contains("ws://192.168.1.20:7330"))
        val js = File(doot, "_nuxt").listFiles()!!.first { it.name.endsWith(".js") }
        val r = get("/_nuxt/${js.name}")
        assertEquals(200, r.statusCode()); assertTrue(r.headers().firstValue("content-type").get().startsWith("text/javascript"))
        assertEquals(404, get("/_nuxt/does-not-exist.js").statusCode())
    }
}
