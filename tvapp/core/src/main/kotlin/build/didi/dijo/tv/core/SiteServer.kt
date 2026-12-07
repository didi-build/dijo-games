package build.didi.dijo.tv.core

import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.http.content.LocalFileContent
import io.ktor.http.withCharset
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.plugins.partialcontent.PartialContent
import io.ktor.server.request.header
import io.ktor.server.request.path
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import java.io.File

/**
 * The TV's web server: Doot's static build (plus our launcher under /games/) from a
 * directory, with the SPA fallback and relay-URL rewrite from [SiteRules].
 *
 * On Android the app extracts the site from the APK's assets into its files dir first, so
 * this only ever serves real files: that gives cheap existence checks and HTTP Range support
 * (audio seeking) via [PartialContent] for free.
 *
 * @param extraRoutes the app's own routes (status, debug, update), added before the
 *        catch-all static route.
 * @param roomsApi placeholder for Doot's blob API (/api/rooms/<code>/blobs...), which the
 *        static build lacks. TODO(S4): implement the contract from the parent spike.
 */
class SiteServer(
    private val siteRoot: File,
    private val port: Int,
    private val host: String = "0.0.0.0",
    private val roomsApi: suspend (ApplicationCall) -> Unit = {
        it.respondText("""{"error":"blob API not implemented yet"}""", ContentType.Application.Json, HttpStatusCode.NotImplemented)
    },
    private val extraRoutes: Route.() -> Unit = {},
) {
    private var server: EmbeddedServer<*, *>? = null

    fun start() {
        server = embeddedServer(CIO, port = port, host = host) {
            install(PartialContent)
            routing {
                // Doot's layout calls this on every page; the static build has no auth server.
                // `null` = "not signed in", which is what we want on the TV.
                get("/api/auth/get-session") { call.respondText("null", ContentType.Application.Json) }
                route("/api/rooms/{rest...}") { handle { roomsApi(call) } }
                extraRoutes()
                get("{rest...}") { serveStatic(call) }
            }
        }.start(wait = false)
    }

    fun stop() {
        server?.stop(gracePeriodMillis = 200, timeoutMillis = 1000)
        server = null
    }

    private suspend fun serveStatic(call: ApplicationCall) {
        val path = SiteRules.normalize(call.request.path())
            ?: return call.respondText("bad path", status = HttpStatusCode.BadRequest)
        val res = SiteRules.resolve(path, isFile = { File(siteRoot, it).isFile })
        if (res !is SiteRules.Resolution.File) return call.respondText("not found", status = HttpStatusCode.NotFound)

        val file = File(siteRoot, res.path)
        val type = SiteRules.contentTypeOf(res.path)
        call.response.header(HttpHeaders.CacheControl, SiteRules.cacheControlFor(res.path, res.fallback))
        if (type.startsWith("text/html")) {
            // The body depends on the Host header (phone vs TV), so tell caches.
            call.response.header(HttpHeaders.Vary, "Host")
            val html = SiteRules.rewriteHtml(file.readText(Charsets.UTF_8), call.request.header(HttpHeaders.Host))
            call.respondText(html, ContentType.Text.Html.withCharset(Charsets.UTF_8))
        } else {
            call.respond(LocalFileContent(file, ContentType.parse(type)))
        }
    }
}
