package build.didi.dijo.tv

import build.didi.dijo.tv.update.AppUpdates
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

/**
 * The app's own routes under /__tv/, next to the phone pages. Read-only status is open to the
 * LAN (handy from a laptop); anything that changes the TV only answers the TV itself, so a
 * phone on the Wi-Fi can't trigger installs.
 */
fun tvRoutes(): Route.() -> Unit = {
    get("/__tv/status") {
        val night = DijoHost.hub.act { n -> n.everyone.size to n.session?.game?.id }
        val json = buildJsonObject {
            put("version", BuildConfig.VERSION_NAME); put("versionCode", BuildConfig.VERSION_CODE)
            put("lanIp", HostState.lanIp); put("httpPort", BuildConfig.HTTP_PORT)
            put("serverRunning", HostState.serverRunning)
            put("games", DijoHost.library.value.playable.size)
            put("here", night.first); put("playing", night.second)
            put("android", android.os.Build.VERSION.RELEASE); put("sdk", android.os.Build.VERSION.SDK_INT)
            put("model", "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}")
            put("updateStatus", HostState.updateStatus); put("error", HostState.error)
        }
        call.respondText(json.toString(), ContentType.Application.Json)
    }
    // Updates: check and install go through the one engine (verified APKs only), from the TV itself.
    post("/__tv/update/check") {
        if (!call.fromThisTv()) return@post call.forbidden()
        AppUpdates.checkNow()
        call.respondText("checking; status: ${HostState.updateStatus}")
    }
    post("/__tv/update/install") {
        if (!call.fromThisTv()) return@post call.forbidden()
        AppUpdates.install()
        call.respondText("install requested; status: ${HostState.updateStatus}")
    }
}

/** True if the request came from this TV (loopback, or the TV's own LAN address). */
private fun ApplicationCall.fromThisTv(): Boolean {
    val remote = request.origin.remoteAddress
    return remote == "127.0.0.1" || remote == "::1" || remote == "0:0:0:0:0:0:0:1" || remote == HostState.lanIp
}

private suspend fun ApplicationCall.forbidden() =
    respondText("only from the TV itself", status = HttpStatusCode.Forbidden)
