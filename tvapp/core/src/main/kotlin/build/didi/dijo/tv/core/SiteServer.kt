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
import io.ktor.server.routing.routing
import java.io.File

/**
 * The TV's web server: Doot's static build (plus the launcher's catalog and our theme) from a
 * directory, with the SPA fallback and relay-URL rewrite from [SiteRules].
 *
 * On Android the app extracts the site from the APK's assets into its files dir first, so
 * this only ever serves real files: that gives cheap existence checks and HTTP Range support
 * (audio seeking) via [PartialContent] for free.
 *
 * @param extraRoutes the app's own routes (status, debug, update), added before the
 *        catch-all static route.
 * @param blobs storage for Doot's blob API ([dootApi]), which the static build lacks.
 */
class SiteServer(
    private val siteRoot: File,
    private val port: Int,
    private val host: String = "0.0.0.0",
    private val relayPort: Int = SiteRules.RELAY_PORT,   // only changed for host-side tests
    private val blobs: BlobStore,
    private val extraRoutes: Route.() -> Unit = {},
    /** Current look and FPS-meter setting for Doot pages (the app lets a phone switch them). */
    private val look: () -> Pair<SiteRules.Look, Boolean> = { SiteRules.Look.FULL to false },
) {
    private var server: EmbeddedServer<*, *>? = null
    /** Theme is applied only when the site ships one (the stand-in site does not). */
    private val themed = File(siteRoot, SiteRules.THEME_FILE).isFile

    fun start() {
        blobs.cleanup()
        server = embeddedServer(CIO, port = port, host = host) {
            install(PartialContent)
            routing {
                dootApi(blobs)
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
            var html = SiteRules.rewriteHtml(file.readText(Charsets.UTF_8), call.request.header(HttpHeaders.Host), relayPort)
            if (themed) look().let { (l, fps) -> html = SiteRules.injectTheme(html, path, l, fps) }
            call.respondText(html, ContentType.Text.Html.withCharset(Charsets.UTF_8))
        } else {
            call.respond(LocalFileContent(file, ContentType.parse(type)))
        }
    }
}
