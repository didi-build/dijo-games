package build.didi.dijo.tv.core

/**
 * Pure rules for serving Doot's static build (spike S1) from the TV. No I/O here, so the
 * same code runs in JVM unit tests and on the TV.
 */
object SiteRules {
    /** Baked into the static Doot build by S1 (Nuxt runtime config, HTML only). */
    const val RELAY_PLACEHOLDER = "ws://dijo-relay-placeholder.invalid:7330"
    const val RELAY_PORT = 7330

    /**
     * The relay URL a client should use, derived from the Host header it sent: a phone that
     * opened http://192.168.1.20:8090/ gets ws://192.168.1.20:7330, the TV's WebView gets
     * whatever host it loaded. Anything that is not a plain hostname / IPv4 / [IPv6] (a
     * hostile or garbled header) falls back to 127.0.0.1 rather than being echoed into HTML.
     */
    fun relayUrlFor(hostHeader: String?, relayPort: Int = RELAY_PORT): String = "ws://${hostnameOf(hostHeader)}:$relayPort"

    internal fun hostnameOf(hostHeader: String?): String {
        val h = hostHeader?.trim().orEmpty()
        // "[fe80::1]:8090" keeps its brackets (needed in a URL); "host:8090" drops the port.
        val name = if (h.startsWith("[")) h.substringBefore("]", "").let { if (it.isEmpty()) "" else "$it]" }
        else h.substringBefore(":")
        val ok = name.length in 1..253 &&
            (Regex("^[A-Za-z0-9.-]+$").matches(name) || Regex("^\\[[0-9A-Fa-f:.]+]$").matches(name))
        return if (ok) name else "127.0.0.1"
    }

    /** Replace the placeholder in an HTML body. Only text/html is rewritten (S1: the
     *  placeholder only appears in HTML), which keeps JS/CSS byte-identical and cacheable. */
    fun rewriteHtml(body: String, hostHeader: String?, relayPort: Int = RELAY_PORT): String =
        body.replace(RELAY_PLACEHOLDER, relayUrlFor(hostHeader, relayPort))

    /** Our Doot theme (repo `theme/`, copied into the site as `dijo/`): colours, glass and fonts
     *  only, applied by linking stylesheets. Doot itself stays unmodified. */
    const val THEME_FILE = "dijo/theme.css"

    /** Which look Doot pages get (switchable live from a phone, for testing on the TV). */
    enum class Look { FULL, NO_BLUR, OFF }

    /**
     * Link the theme into a Doot page (the site-relative [path] it is served for). Our launcher
     * under games/ has its own styles: it only gets live.js, for the FPS meter. Tags go last in <head> so they win over
     * Doot's own stylesheets at equal specificity. Both stylesheets are always present and
     * switched with `media` ("not all" = off), so `dijo/live.js` can flip the look (and the
     * FPS meter) without a reload, mid-game.
     */
    fun injectTheme(html: String, path: String, look: Look = Look.FULL, fps: Boolean = false): String {
        val at = html.indexOf("</head>")
        if (at < 0) return html
        val script = "<script src=\"/dijo/live.js\" data-fps=\"$fps\" defer></script>"
        if (path == "games" || path.startsWith("games/")) return html.substring(0, at) + script + html.substring(at)
        fun media(on: Boolean) = if (on) "all" else "not all"
        val tags = "<link rel=\"stylesheet\" id=\"dijo-theme\" href=\"/$THEME_FILE\" media=\"${media(look != Look.OFF)}\">" +
            "<link rel=\"stylesheet\" id=\"dijo-noblur\" href=\"/dijo/no-blur.css\" media=\"${media(look == Look.NO_BLUR)}\">" +
            script
        return html.substring(0, at) + tags + html.substring(at)
    }

    /**
     * Normalise a request path to a site-relative path ("" = site root), or null if it tries
     * to escape the site (`..`) or is malformed. Query strings must already be stripped.
     */
    fun normalize(rawPath: String): String? {
        val decoded = try { java.net.URLDecoder.decode(rawPath.replace("+", "%2B"), "UTF-8") } catch (e: IllegalArgumentException) { return null }
        if (decoded.contains('\u0000') || decoded.contains('\\')) return null
        val parts = decoded.split('/').filter { it.isNotEmpty() && it != "." }
        if (parts.any { it == ".." }) return null
        return parts.joinToString("/")
    }

    sealed interface Resolution {
        /** Serve this site-relative file. [fallback] = it is the SPA shell for an unknown route. */
        data class File(val path: String, val fallback: Boolean) : Resolution
        data object NotFound : Resolution
    }

    /**
     * Same order as S1's reference server (tv-server.mjs), which passed a full game:
     * the file itself, then dir/index.html, then path.html; a missing path *with an
     * extension* is a real 404 (never serve HTML as JS); anything else gets the SPA
     * fallback. Fallbacks are tried by prefix so our own launcher under /games/ can have its
     * own shell; Doot's is 200.html at the root.
     */
    fun resolve(
        path: String,
        isFile: (String) -> Boolean,
        fallbacks: List<Pair<String, String>> = DEFAULT_FALLBACKS,
    ): Resolution {
        val candidates = if (path.isEmpty()) listOf("index.html")
        else listOf(path, "$path/index.html", "$path.html")
        candidates.firstOrNull(isFile)?.let { return Resolution.File(it, fallback = false) }
        val last = path.substringAfterLast('/')
        if (last.contains('.')) return Resolution.NotFound
        for ((prefix, shell) in fallbacks) {
            if (("/$path/").startsWith(prefix) && isFile(shell)) return Resolution.File(shell, fallback = true)
        }
        return Resolution.NotFound
    }

    val DEFAULT_FALLBACKS = listOf("/games/" to "games/index.html", "/" to "200.html")

    private val TYPES = mapOf(
        "html" to "text/html; charset=utf-8", "htm" to "text/html; charset=utf-8",
        "js" to "text/javascript; charset=utf-8", "mjs" to "text/javascript; charset=utf-8",
        "css" to "text/css; charset=utf-8", "json" to "application/json",
        "map" to "application/json", "webmanifest" to "application/manifest+json",
        "txt" to "text/plain; charset=utf-8", "xml" to "application/xml",
        "svg" to "image/svg+xml", "png" to "image/png", "jpg" to "image/jpeg", "jpeg" to "image/jpeg",
        "gif" to "image/gif", "webp" to "image/webp", "avif" to "image/avif", "ico" to "image/x-icon",
        "woff" to "font/woff", "woff2" to "font/woff2", "ttf" to "font/ttf", "otf" to "font/otf",
        "mp3" to "audio/mpeg", "ogg" to "audio/ogg", "oga" to "audio/ogg", "wav" to "audio/wav",
        "m4a" to "audio/mp4", "aac" to "audio/aac", "flac" to "audio/flac",
        "mp4" to "video/mp4", "webm" to "video/webm", "wasm" to "application/wasm",
    )

    fun contentTypeOf(path: String): String =
        TYPES[path.substringAfterLast('/').substringAfterLast('.', "").lowercase()] ?: "application/octet-stream"

    /** Nuxt's /_nuxt/ files are content-hashed, so they can be cached for long. HTML and the
     *  SPA shell must not be cached: they carry the per-Host relay URL. */
    fun cacheControlFor(path: String, fallback: Boolean): String = when {
        fallback || contentTypeOf(path).startsWith("text/html") -> "no-cache"
        path.startsWith("_nuxt/") -> "public, max-age=31536000, immutable"
        else -> "public, max-age=300"
    }
}
