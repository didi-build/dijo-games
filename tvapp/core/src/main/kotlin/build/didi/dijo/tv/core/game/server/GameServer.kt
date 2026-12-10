package build.didi.dijo.tv.core.game.server

import build.didi.dijo.tv.core.game.wire.GameHub
import build.didi.dijo.tv.core.game.wire.gameSocket
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.http.content.LocalFileContent
import io.ktor.server.request.path
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.pingPeriod
import io.ktor.server.websocket.timeout
import java.io.File
import kotlin.time.Duration.Companion.seconds

/**
 * The TV's web server for phones: the controller pages from [phoneRoot] (`/` is the page
 * phones open from the QR code), the game WebSocket, and the app's own [extraRoutes].
 * Phones learn nothing about the TV's address from here: they connect back to whatever host
 * they loaded the page from.
 */
class GameServer(
    private val phoneRoot: File,
    private val port: Int,
    private val hub: GameHub,
    private val host: String = "0.0.0.0",
    private val extraRoutes: Route.() -> Unit = {},
) {
    private var server: EmbeddedServer<*, *>? = null

    fun start() {
        server = embeddedServer(CIO, port = port, host = host) {
            install(WebSockets) {
                // Phones sleep and Wi-Fi blinks: pings notice a dead socket so the member shows as away.
                pingPeriod = 10.seconds
                timeout = 25.seconds
            }
            routing {
                gameSocket(hub)
                extraRoutes()
                get("{rest...}") {
                    val path = StaticPaths.normalize(call.request.path())
                        ?: return@get call.respondText("bad path", status = HttpStatusCode.BadRequest)
                    val file = File(phoneRoot, path.ifEmpty { "index.html" })
                    if (!file.isFile) return@get call.respondText("not found", status = HttpStatusCode.NotFound)
                    // Pages change with each app update; they're small, so never cache them stale.
                    call.response.header(HttpHeaders.CacheControl, "no-cache")
                    call.respond(LocalFileContent(file, ContentType.parse(StaticPaths.contentTypeOf(file.name))))
                }
            }
        }.start(wait = false)
    }

    fun stop() {
        server?.stop(gracePeriodMillis = 200, timeoutMillis = 1000)
        server = null
    }
}

/** Safe request paths and content types for the static files. */
object StaticPaths {
    /** Decoded path relative to the root, or null if it could escape it. `""` is the root. */
    fun normalize(rawPath: String): String? {
        val decoded = try { java.net.URLDecoder.decode(rawPath.replace("+", "%2B"), "UTF-8") } catch (e: IllegalArgumentException) { return null }
        if (decoded.contains('\u0000') || decoded.contains('\\')) return null
        val parts = decoded.split('/').filter { it.isNotEmpty() && it != "." }
        if (parts.any { it == ".." }) return null
        return parts.joinToString("/")
    }

    private val TYPES = mapOf(
        "html" to "text/html; charset=utf-8",
        "js" to "text/javascript; charset=utf-8",
        "mjs" to "text/javascript; charset=utf-8",
        "css" to "text/css; charset=utf-8",
        "json" to "application/json",
        "svg" to "image/svg+xml",
        "png" to "image/png",
        "webp" to "image/webp",
        "woff2" to "font/woff2",
        "ico" to "image/x-icon",
    )

    fun contentTypeOf(name: String): String = TYPES[name.substringAfterLast('.', "").lowercase()] ?: "application/octet-stream"
}
