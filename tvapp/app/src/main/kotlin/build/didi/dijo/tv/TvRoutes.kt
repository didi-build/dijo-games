package build.didi.dijo.tv

import android.content.Context
import build.didi.dijo.tv.core.SiteRules
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.plugins.origin
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.concurrent.thread

/**
 * The app's own pages under /__tv/ (debug + update), next to Doot's. Read-only status is open
 * to the LAN (handy from a laptop on Tuesday); anything that changes the TV only answers the
 * TV itself (its WebView), so a phone on the Wi-Fi can't trigger installs.
 */
fun tvRoutes(context: Context): Route.() -> Unit = {
    get("/__tv/status") {
        val json = buildJsonObject {
            put("version", BuildConfig.VERSION_NAME); put("versionCode", BuildConfig.VERSION_CODE)
            put("lanIp", HostState.lanIp); put("httpPort", BuildConfig.HTTP_PORT)
            put("serverRunning", HostState.serverRunning); put("siteDir", HostState.siteDir)
            put("relayRunning", HostState.relayRunning); put("relayHealthy", HostState.relayHealthy)
            put("relayRestarts", HostState.relayRestarts); put("relayLastExit", HostState.relayLastExit)
            put("abi", android.os.Build.SUPPORTED_ABIS.joinToString(","))
            put("android", android.os.Build.VERSION.RELEASE); put("sdk", android.os.Build.VERSION.SDK_INT)
            put("model", "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}")
            put("updateStatus", HostState.updateStatus); put("error", HostState.error)
        }
        call.respondText(json.toString(), ContentType.Application.Json)
    }
    // Test switches: open to the whole LAN on purpose (they only change looks), so they can be
    // flipped from a phone while the TV shows a game. Doot pages follow within ~2 s (live.js).
    get("/__tv/look") { call.respondText(lookJson(), ContentType.Application.Json) }
    get("/__tv/look/set") {
        when (call.request.queryParameters["look"]) {
            "full" -> HostState.look = SiteRules.Look.FULL
            "noblur" -> HostState.look = SiteRules.Look.NO_BLUR
            "off" -> HostState.look = SiteRules.Look.OFF
        }
        call.request.queryParameters["fps"]?.let { HostState.fps = it == "1" }
        call.respondText(lookJson(), ContentType.Application.Json)
    }
    get("/__tv/relay-log") { call.respondText(HostState.relayLog().joinToString("\n")) }
    get("/__tv/") {
        val html = context.assets.open("tvdebug/index.html").bufferedReader().readText()
        call.respondText(html, ContentType.Text.Html)
    }
    post("/__tv/update/check") {
        if (!call.fromThisTv()) return@post call.forbidden()
        val text = try {
            Updater.checkGhcr()?.let { "latest: versionCode ${it.versionCode} (${it.versionName}), installed: ${BuildConfig.VERSION_CODE}" }
                ?: "no APK in ${BuildConfig.UPDATE_REPO}"
        } catch (e: Exception) { "check failed: $e" }
        call.respondText(Updater.status(text))
    }
    post("/__tv/update/install") {
        if (!call.fromThisTv()) return@post call.forbidden()
        val url = call.request.queryParameters["url"]
        // Long-running: download + install on a plain thread; the page polls /__tv/status.
        thread(name = "update") {
            try {
                if (url.isNullOrBlank()) Updater.installLatestFromGhcr(context) else Updater.installFromUrl(context, url)
            } catch (e: Exception) { Updater.status("update failed: $e") }
        }
        call.respondText("started")
    }
}

private fun lookJson() = buildJsonObject {
    put("look", when (HostState.look) { SiteRules.Look.FULL -> "full"; SiteRules.Look.NO_BLUR -> "noblur"; SiteRules.Look.OFF -> "off" })
    put("fps", HostState.fps)
}.toString()

/** True if the request came from this TV (loopback, or the TV's own LAN address). */
private fun ApplicationCall.fromThisTv(): Boolean {
    val remote = request.origin.remoteAddress
    return remote == "127.0.0.1" || remote == "::1" || remote == "0:0:0:0:0:0:0:1" || remote == HostState.lanIp
}

private suspend fun ApplicationCall.forbidden() =
    respondText("only from the TV itself", status = HttpStatusCode.Forbidden)
